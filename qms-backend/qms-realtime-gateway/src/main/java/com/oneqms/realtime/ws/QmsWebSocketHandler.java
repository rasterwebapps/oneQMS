package com.oneqms.realtime.ws;

import com.oneqms.realtime.protocol.ChannelSequencer;
import com.oneqms.realtime.protocol.CompactWsFrame;
import com.oneqms.realtime.protocol.WsEnvelope;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.SubProtocolCapable;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.json.JsonMapper;

/**
 * Live RFC 6455 WebSocket Handler for /ws/v1 supporting qms.v1 and qms.v1.compact (<512B SoC, GAP-04).
 * Enforces single-use 30s Valkey tickets (INT-WS-002), allowed channel prefixes, RESYNC(lastSeq)
 * self-healing (AC-05), PING/PONG heartbeat, and immediate <=10s session termination on revocation (AC-13).
 */
@Component
public class QmsWebSocketHandler extends TextWebSocketHandler implements SubProtocolCapable {

    private static final Logger log = LoggerFactory.getLogger(QmsWebSocketHandler.class);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final String VALKEY_TICKET_PREFIX = "qms:ws:ticket:";
    private static final Pattern LAST_SEQ_PATTERN = Pattern.compile("\"lastSeq\"\\s*:\\s*(\\d+)");

    public record SessionMeta(
        long tenantId,
        String clientId,
        String channel,
        boolean compactMode
    ) {}

    private final ChannelSequencer sequencer;
    private final StringRedisTemplate valkeyTemplate;

    private final Map<String, SessionMeta> sessionMeta = new ConcurrentHashMap<>();
    private final Map<String, Set<WebSocketSession>> channelSessions = new ConcurrentHashMap<>();
    private final Map<String, WebSocketSession> sessionsById = new ConcurrentHashMap<>();

    public QmsWebSocketHandler(ChannelSequencer sequencer) {
        this(sequencer, null);
    }

    @Autowired
    public QmsWebSocketHandler(
        ChannelSequencer sequencer,
        @Autowired(required = false) StringRedisTemplate valkeyTemplate
    ) {
        this.sequencer = sequencer;
        this.valkeyTemplate = valkeyTemplate;
    }

    @Override
    public List<String> getSubProtocols() {
        return List.of("qms.v1", "qms.v1.compact");
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        URI uri = session.getUri();
        String query = uri != null ? uri.getRawQuery() : null;
        if (query != null && (query.contains("access_token=") || query.contains("jwt="))) {
            // INT-WS-002: Strictly reject bearer JWTs in URLs
            session.close(CloseStatus.POLICY_VIOLATION.withReason("JWT_IN_URL_FORBIDDEN"));
            return;
        }

        String ticket = extractQueryParam(query, "ticket");
        String channel = extractQueryParam(query, "channel");
        SessionMeta meta = authenticateTicket(ticket, channel, session.getAcceptedProtocol());
        if (meta == null) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("INVALID_OR_EXPIRED_WS_TICKET"));
            return;
        }

        sessionsById.put(session.getId(), session);
        sessionMeta.put(session.getId(), meta);
        channelSessions.computeIfAbsent(meta.channel(), k -> new CopyOnWriteArraySet<>()).add(session);
        log.info("WS connected sessionId={} tenantId={} channel={} compact={}",
            session.getId(), meta.tenantId(), meta.channel(), meta.compactMode());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        SessionMeta meta = sessionMeta.get(session.getId());
        if (meta == null) {
            return;
        }
        String payload = message.getPayload();
        if (payload == null) {
            return;
        }
        if (payload.contains("\"PING\"")) {
            safeSend(session, "{\"v\":1,\"type\":\"PONG\",\"ts\":\"" + Instant.now() + "\"}");
            return;
        }
        if (payload.contains("RESYNC")) {
            long lastSeq = extractLastSeq(payload);
            ChannelSequencer.ResyncResult resync = sequencer.resync(meta.channel(), lastSeq);
            if (resync.snapshotRequired()) {
                safeSend(session, "{\"v\":1,\"type\":\"STATE_SNAPSHOT\",\"channel\":\"" + escape(meta.channel())
                    + "\",\"seq\":" + resync.currentSeq() + ",\"snapshotRequired\":true}");
            } else {
                for (WsEnvelope missed : resync.missedEvents()) {
                    safeSend(session, serializeEnvelope(missed, meta.compactMode()));
                }
            }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        SessionMeta meta = sessionMeta.remove(session.getId());
        sessionsById.remove(session.getId());
        if (meta != null) {
            Set<WebSocketSession> set = channelSessions.get(meta.channel());
            if (set != null) {
                set.remove(session);
            }
        }
    }

    public int broadcastToChannel(String channel, String eventType, Map<String, Object> payload) {
        WsEnvelope envelope = sequencer.recordEvent(
            UUID.randomUUID().toString(), eventType, channel, "relay", payload
        );
        Set<WebSocketSession> targets = channelSessions.getOrDefault(channel, Set.of());
        int sent = 0;
        for (WebSocketSession session : targets) {
            if (!session.isOpen()) {
                continue;
            }
            SessionMeta meta = sessionMeta.get(session.getId());
            boolean compact = meta != null && meta.compactMode();
            if (safeSend(session, serializeEnvelope(envelope, compact))) {
                sent++;
            }
        }
        return sent;
    }

    /**
     * Immediately disconnects all open WebSocket sessions belonging to a revoked client or device (AC-13).
     */
    public int revokeClientSessions(long tenantId, String clientId) {
        int closed = 0;
        for (Map.Entry<String, SessionMeta> entry : sessionMeta.entrySet()) {
            SessionMeta meta = entry.getValue();
            if (meta.tenantId() == tenantId && clientId.equals(meta.clientId())) {
                WebSocketSession ws = sessionsById.get(entry.getKey());
                if (ws != null && ws.isOpen()) {
                    try {
                        ws.close(CloseStatus.POLICY_VIOLATION.withReason("CLIENT_REVOKED"));
                        closed++;
                    } catch (IOException ignored) {
                        // Session already closing
                    }
                }
            }
        }
        log.warn("AC-13 Revocation disconnected {} active WS sessions for tenantId={} clientId={}",
            closed, tenantId, clientId);
        return closed;
    }

    /**
     * Registers a pre-authenticated session in unit tests where Valkey is mocked/absent.
     */
    public void registerAuthenticatedSessionForTest(WebSocketSession session, SessionMeta meta) {
        sessionsById.put(session.getId(), session);
        sessionMeta.put(session.getId(), meta);
        channelSessions.computeIfAbsent(meta.channel(), k -> new CopyOnWriteArraySet<>()).add(session);
    }

    private SessionMeta authenticateTicket(String ticket, String requestedChannel, String acceptedProtocol) {
        if (ticket == null || ticket.isBlank() || valkeyTemplate == null) {
            return null;
        }
        String raw = valkeyTemplate.opsForValue().getAndDelete(VALKEY_TICKET_PREFIX + ticket);
        if (raw == null) {
            return null;
        }
        String[] parts = raw.split("\\|", 5);
        if (parts.length < 5) {
            return null;
        }
        long tenantId = Long.parseLong(parts[0]);
        String clientId = parts[2].isEmpty() ? parts[1] : parts[2];
        String allowedPrefixesRaw = parts[3];
        long expiresAtMs = Long.parseLong(parts[4]);
        if (Instant.now().toEpochMilli() > expiresAtMs) {
            return null;
        }
        String tenantPrefix = "tenant:" + tenantId + ":";
        List<String> allowedPrefixes = allowedPrefixesRaw.isBlank()
            ? List.of(tenantPrefix)
            : Arrays.stream(allowedPrefixesRaw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();

        String channel;
        if (requestedChannel != null && !requestedChannel.isBlank()) {
            boolean permitted = requestedChannel.startsWith(tenantPrefix)
                && allowedPrefixes.stream().anyMatch(requestedChannel::startsWith);
            if (!permitted) {
                log.warn("Rejected unauthorized WS channel request channel={} tenantId={} allowed={}",
                    requestedChannel, tenantId, allowedPrefixes);
                return null;
            }
            channel = requestedChannel;
        } else {
            channel = tenantPrefix + "display";
        }
        boolean compact = "qms.v1.compact".equalsIgnoreCase(acceptedProtocol);
        return new SessionMeta(tenantId, clientId, channel, compact);
    }

    private String serializeEnvelope(WsEnvelope env, boolean compactMode) {
        if (compactMode) {
            Map<String, Object> p = env.payload();
            Object spCode = p.getOrDefault("servicePointCode", p.getOrDefault("counterCode", ""));
            Object lang = p.getOrDefault("overrideLanguage", p.getOrDefault("language", "en"));
            CompactWsFrame frame = new CompactWsFrame(
                1,
                String.valueOf(p.getOrDefault("tokenNumber", "")),
                String.valueOf(spCode),
                env.type(),
                String.valueOf(lang),
                env.seq()
            );
            return sequencer.encodeCompactFrame(frame);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("v", 1);
        out.put("eventId", env.eventId());
        out.put("type", env.type());
        out.put("channel", env.channel());
        out.put("seq", env.seq());
        out.put("ts", env.ts().toString());
        out.put("payload", env.payload() != null ? env.payload() : Map.of());
        try {
            return MAPPER.writeValueAsString(out);
        } catch (Exception e) {
            return "{\"v\":1,\"type\":\"" + escape(env.type()) + "\",\"seq\":" + env.seq() + "}";
        }
    }

    private boolean safeSend(WebSocketSession session, String json) {
        try {
            synchronized (session) {
                session.sendMessage(new TextMessage(json));
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String extractQueryParam(String query, String key) {
        if (query == null || query.isBlank()) {
            return null;
        }
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0 && pair.substring(0, idx).equals(key)) {
                return URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static long extractLastSeq(String json) {
        Matcher m = LAST_SEQ_PATTERN.matcher(json);
        return m.find() ? Long.parseLong(m.group(1)) : 0L;
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
