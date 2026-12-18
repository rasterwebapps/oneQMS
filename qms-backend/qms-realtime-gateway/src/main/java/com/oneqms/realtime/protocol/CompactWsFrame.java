package com.oneqms.realtime.protocol;

/**
 * Lightweight qms.v1.compact WebSocket frame (< 512 bytes) for custom embedded SoC LED displays (GAP-04).
 */
public record CompactWsFrame(
    int v,
    String t,
    String c,
    String s,
    String l,
    long seq
) {}
