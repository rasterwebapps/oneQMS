package com.oneqms.realtime.protocol;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/**
 * Per-channel monotonic sequence generator, bounded replay ring buffer for RESYNC(lastSeq) (INT-WS-005),
 * and strict < 512-byte qms.v1.compact serializer for custom embedded SoC LED displays (GAP-04).
 */
@Component
public class ChannelSequencer {

    public static final int MAX_COMPACT_FRAME_BYTES = 512;
    private static final int DEFAULT_REPLAY_WINDOW = 200;

    private final int replayWindow;
    private final Map<String, AtomicLong> sequences = new ConcurrentHashMap<>();
    private final Map<String, Deque<WsEnvelope>> history = new ConcurrentHashMap<>();

    public ChannelSequencer() {
        this(DEFAULT_REPLAY_WINDOW);
    }

    public ChannelSequencer(int replayWindow) {
        this.replayWindow = replayWindow;
    }

    public WsEnvelope recordEvent(
        String eventId, String type, String channel, String traceId, Map<String, Object> payload
    ) {
        long nextSeq = sequences.computeIfAbsent(channel, k -> new AtomicLong(0)).incrementAndGet();
        WsEnvelope envelope = new WsEnvelope(1, eventId, type, channel, nextSeq, java.time.Instant.now(), traceId, payload);

        Deque<WsEnvelope> deque = history.computeIfAbsent(channel, k -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(envelope);
            while (deque.size() > replayWindow) {
                deque.removeFirst();
            }
        }
        return envelope;
    }

    public record ResyncResult(boolean snapshotRequired, List<WsEnvelope> missedEvents, long currentSeq) {}

    public ResyncResult resync(String channel, long lastSeenSeq) {
        long currentSeq = sequences.getOrDefault(channel, new AtomicLong(0)).get();
        if (lastSeenSeq >= currentSeq) {
            return new ResyncResult(false, List.of(), currentSeq);
        }
        Deque<WsEnvelope> deque = history.get(channel);
        if (deque == null) {
            return new ResyncResult(true, List.of(), currentSeq);
        }
        synchronized (deque) {
            if (deque.isEmpty() || lastSeenSeq < deque.peekFirst().seq() - 1) {
                // Gap exceeds replay window -> client MUST hydrate via STATE_SNAPSHOT (AC-05)
                return new ResyncResult(true, List.of(), currentSeq);
            }
            List<WsEnvelope> missed = new ArrayList<>();
            for (WsEnvelope env : deque) {
                if (env.seq() > lastSeenSeq) {
                    missed.add(env);
                }
            }
            return new ResyncResult(false, missed, currentSeq);
        }
    }

    /**
     * Serializes a CompactWsFrame to minimal UTF-8 JSON guaranteed strictly under 512 bytes (GAP-04).
     */
    public String encodeCompactFrame(CompactWsFrame frame) {
        String json = "{\"v\":" + frame.v()
            + ",\"t\":\"" + escape(frame.t())
            + "\",\"c\":\"" + escape(frame.c())
            + "\",\"s\":\"" + escape(frame.s())
            + "\",\"l\":\"" + escape(frame.l())
            + "\",\"seq\":" + frame.seq() + "}";
        if (json.getBytes(StandardCharsets.UTF_8).length >= MAX_COMPACT_FRAME_BYTES) {
            throw new IllegalArgumentException("Compact SoC WebSocket frame exceeded 512-byte limit");
        }
        return json;
    }

    private String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
