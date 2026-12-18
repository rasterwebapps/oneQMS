package com.oneqms.realtime.protocol;

import java.time.Instant;
import java.util.Map;

/**
 * Standard qms.v1 WebSocket event envelope (INT-WS-004).
 */
public record WsEnvelope(
    int v,
    String eventId,
    String type,
    String channel,
    long seq,
    Instant ts,
    String traceId,
    Map<String, Object> payload
) {}
