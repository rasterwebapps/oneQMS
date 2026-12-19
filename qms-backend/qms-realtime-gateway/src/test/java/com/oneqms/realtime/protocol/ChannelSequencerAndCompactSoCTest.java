package com.oneqms.realtime.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Verifies qms.v1 RESYNC(lastSeq) + STATE_SNAPSHOT fallback (AC-05)
 * and qms.v1.compact strict < 512-byte Embedded SoC frame encoding (GAP-04).
 */
class ChannelSequencerAndCompactSoCTest {

    @Test
    void resyncReplaysMissedEventsAndSignalsSnapshotWhenGapExceedsBuffer() {
        ChannelSequencer sequencer = new ChannelSequencer(3);
        String ch = "tenant:1:site:1:display:10";

        sequencer.recordEvent("e1", "TOKEN_CALLED", ch, "tr1", Map.of("token", "G-001"));
        sequencer.recordEvent("e2", "TOKEN_CALLED", ch, "tr2", Map.of("token", "G-002"));
        sequencer.recordEvent("e3", "TOKEN_CALLED", ch, "tr3", Map.of("token", "G-003"));
        sequencer.recordEvent("e4", "TOKEN_CALLED", ch, "tr4", Map.of("token", "G-004"));

        // Reconnect from seq 2 -> exact missed replay [3, 4]
        var incremental = sequencer.resync(ch, 2);
        assertThat(incremental.snapshotRequired()).isFalse();
        assertThat(incremental.missedEvents()).extracting(WsEnvelope::seq).containsExactly(3L, 4L);

        // Stale reconnect from seq 0 (evicted from 3-item ring buffer) -> must hydrate via STATE_SNAPSHOT
        var stale = sequencer.resync(ch, 0);
        assertThat(stale.snapshotRequired()).isTrue();
        assertThat(stale.currentSeq()).isEqualTo(4L);
    }

    @Test
    void compactSoCFrameIsStrictlyUnder512Bytes() {
        ChannelSequencer sequencer = new ChannelSequencer();
        String json = sequencer.encodeCompactFrame(new CompactWsFrame(1, "G-0042", "DR-03", "CALLED", "ta", 18290));

        assertThat(json.getBytes(StandardCharsets.UTF_8).length).isLessThan(ChannelSequencer.MAX_COMPACT_FRAME_BYTES);
        assertThat(json).isEqualTo("{\"v\":1,\"t\":\"G-0042\",\"c\":\"DR-03\",\"s\":\"CALLED\",\"l\":\"ta\",\"seq\":18290}");
    }
}
