package com.oneqms.securityregistry;

import com.oneqms.shared.QmsException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Single-use, 30-second WebSocket Ticket issuer/consumer (INT-WS-002).
 * Uses Valkey (BSD-3-Clause) with atomic getAndDelete + 30s TTL in distributed deployments,
 * with clean in-memory fallback for standalone unit tests.
 */
@Service
public class WsTicketService {

    public static final Duration TICKET_TTL = Duration.ofSeconds(30);
    private static final String VALKEY_TICKET_PREFIX = "qms:ws:ticket:";

    private final SecureRandom secureRandom = new SecureRandom();
    private final StringRedisTemplate valkeyTemplate;
    private final Map<String, TicketRecord> activeTickets = new ConcurrentHashMap<>();

    public WsTicketService() {
        this(null);
    }

    @Autowired
    public WsTicketService(@Autowired(required = false) StringRedisTemplate valkeyTemplate) {
        this.valkeyTemplate = valkeyTemplate;
    }

    public record TicketRecord(
        String ticket,
        long tenantId,
        String actorId,
        String clientId,
        Set<String> allowedChannelPrefixes,
        Instant expiresAt
    ) {}

    public TicketRecord issueTicket(
        long tenantId, String actorId, String clientId, Set<String> allowedChannelPrefixes, Instant now
    ) {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String opaque = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        TicketRecord record = new TicketRecord(
            opaque, tenantId, actorId, clientId, Set.copyOf(allowedChannelPrefixes), now.plus(TICKET_TTL)
        );
        if (valkeyTemplate != null) {
            String payload = encodeRecord(record);
            valkeyTemplate.opsForValue().set(VALKEY_TICKET_PREFIX + opaque, payload, TICKET_TTL);
            String clientIdxKey = "tenant:" + tenantId + ":ws:client-tickets:" + (clientId == null ? actorId : clientId);
            valkeyTemplate.opsForSet().add(clientIdxKey, opaque);
            valkeyTemplate.expire(clientIdxKey, TICKET_TTL.plusSeconds(10));
        } else {
            activeTickets.put(opaque, record);
        }
        return record;
    }

    /**
     * Atomically consumes a ticket once; replays or expired tickets are rejected with 401.
     */
    public TicketRecord consumeTicket(String ticket, Instant now) {
        if (ticket == null || ticket.isBlank()) {
            throw QmsException.unauthorized("WS_TICKET_MISSING", "WebSocket ticket is required");
        }
        TicketRecord record;
        if (valkeyTemplate != null) {
            String raw = valkeyTemplate.opsForValue().getAndDelete(VALKEY_TICKET_PREFIX + ticket);
            record = raw == null ? null : decodeRecord(ticket, raw);
        } else {
            record = activeTickets.remove(ticket);
        }
        if (record == null) {
            throw QmsException.unauthorized("WS_TICKET_INVALID", "WebSocket ticket is invalid or already consumed");
        }
        if (now.isAfter(record.expiresAt())) {
            throw QmsException.unauthorized("WS_TICKET_EXPIRED", "WebSocket ticket has expired");
        }
        return record;
    }

    /**
     * Immediately invalidates any pending tickets belonging to a revoked client/device (AC-13).
     */
    public void revokeAllForClient(long tenantId, String clientId) {
        if (valkeyTemplate != null) {
            String clientIdxKey = "tenant:" + tenantId + ":ws:client-tickets:" + clientId;
            Set<String> tokens = valkeyTemplate.opsForSet().members(clientIdxKey);
            if (tokens != null) {
                for (String t : tokens) {
                    valkeyTemplate.delete(VALKEY_TICKET_PREFIX + t);
                }
            }
            valkeyTemplate.delete(clientIdxKey);
            valkeyTemplate.convertAndSend(ApplicationRegistryService.REVOCATION_CHANNEL,
                "CLIENT_REVOKED:" + tenantId + ":" + clientId);
        } else {
            activeTickets.entrySet().removeIf(e ->
                e.getValue().tenantId() == tenantId && clientId.equals(e.getValue().clientId())
            );
        }
    }

    private static String encodeRecord(TicketRecord r) {
        String prefixes = String.join(",", r.allowedChannelPrefixes());
        return r.tenantId() + "|" + safe(r.actorId()) + "|" + safe(r.clientId()) + "|"
            + prefixes + "|" + r.expiresAt().toEpochMilli();
    }

    private static TicketRecord decodeRecord(String opaque, String raw) {
        String[] parts = raw.split("\\|", 5);
        Set<String> prefixes = parts[3].isBlank() ? Set.of() : Set.of(parts[3].split(","));
        return new TicketRecord(
            opaque,
            Long.parseLong(parts[0]),
            parts[1],
            parts[2].isEmpty() ? null : parts[2],
            prefixes,
            Instant.ofEpochMilli(Long.parseLong(parts[4]))
        );
    }

    private static String safe(String s) {
        return s == null ? "" : s.replace("|", "_");
    }
}
