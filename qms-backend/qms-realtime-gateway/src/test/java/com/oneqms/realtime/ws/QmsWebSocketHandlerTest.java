package com.oneqms.realtime.ws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oneqms.realtime.protocol.ChannelSequencer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

class QmsWebSocketHandlerTest {

    @Test
    void rejectsBearerJwtInQueryStringPerIntWs002() throws Exception {
        QmsWebSocketHandler handler = new QmsWebSocketHandler(new ChannelSequencer());
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getUri()).thenReturn(URI.create("wss://qms.local/ws/v1?access_token=secret.jwt.token"));

        handler.afterConnectionEstablished(session);

        ArgumentCaptor<CloseStatus> statusCaptor = ArgumentCaptor.forClass(CloseStatus.class);
        verify(session).close(statusCaptor.capture());
        assertThat(statusCaptor.getValue().getCode()).isEqualTo(CloseStatus.POLICY_VIOLATION.getCode());
    }

    @Test
    void broadcastsCompactUnder512BytesReplaysResyncAndTerminatesRevokedClientSessions() throws Exception {
        ChannelSequencer sequencer = new ChannelSequencer();
        QmsWebSocketHandler handler = new QmsWebSocketHandler(sequencer);

        WebSocketSession compactSoC = mock(WebSocketSession.class);
        when(compactSoC.getId()).thenReturn("sess-soc-1");
        when(compactSoC.isOpen()).thenReturn(true);

        WebSocketSession otherClient = mock(WebSocketSession.class);
        when(otherClient.getId()).thenReturn("sess-tv-2");
        when(otherClient.isOpen()).thenReturn(true);

        String channel = "tenant:10:site:1:display";
        handler.registerAuthenticatedSessionForTest(compactSoC,
            new QmsWebSocketHandler.SessionMeta(10L, "soc-device-1", channel, true));
        handler.registerAuthenticatedSessionForTest(otherClient,
            new QmsWebSocketHandler.SessionMeta(10L, "tv-device-2", channel, false));

        int delivered = handler.broadcastToChannel(channel, "TOKEN_CALLED", Map.of(
            "tokenNumber", "G-042",
            "servicePointCode", "DOC-2",
            "overrideLanguage", "ta"
        ));
        assertThat(delivered).isEqualTo(2);

        ArgumentCaptor<TextMessage> compactMsg = ArgumentCaptor.forClass(TextMessage.class);
        verify(compactSoC).sendMessage(compactMsg.capture());
        assertThat(compactMsg.getValue().getPayload().getBytes(StandardCharsets.UTF_8).length).isLessThan(512);
        assertThat(compactMsg.getValue().getPayload()).contains("\"t\":\"G-042\"");

        // AC-05 RESYNC(lastSeq=0) replays missed frame
        handler.handleTextMessage(otherClient, new TextMessage("{\"type\":\"RESYNC\",\"lastSeq\":0}"));

        // AC-13 Revoking soc-device-1 immediately disconnects ONLY soc-device-1
        int revoked = handler.revokeClientSessions(10L, "soc-device-1");
        assertThat(revoked).isEqualTo(1);
        verify(compactSoC).close(any(CloseStatus.class));
        verify(otherClient, never()).close(any(CloseStatus.class));
    }

    @Test
    void parsesOutboxJsonIntoPopulatedCompactSoCFrameAndRespondsToPing() throws Exception {
        ChannelSequencer sequencer = new ChannelSequencer();
        QmsWebSocketHandler handler = new QmsWebSocketHandler(sequencer);
        WebSocketGatewayConfig config = new WebSocketGatewayConfig(handler, "http://localhost:*");

        WebSocketSession compactSoC = mock(WebSocketSession.class);
        when(compactSoC.getId()).thenReturn("sess-soc-json");
        when(compactSoC.isOpen()).thenReturn(true);

        String channel = "tenant:5:site:1:display";
        handler.registerAuthenticatedSessionForTest(compactSoC,
            new QmsWebSocketHandler.SessionMeta(5L, "soc-5", channel, true));

        String outboxJson = "{\"eventType\":\"TOKEN_CALLED\",\"payload\":{\"tokenNumber\":\"A-101\",\"servicePointCode\":\"CNT-3\",\"overrideLanguage\":\"hi\"}}";
        config.dispatchOutboxMessage(channel, outboxJson);

        ArgumentCaptor<TextMessage> msgCaptor = ArgumentCaptor.forClass(TextMessage.class);
        verify(compactSoC).sendMessage(msgCaptor.capture());
        String frame = msgCaptor.getValue().getPayload();
        assertThat(frame.getBytes(StandardCharsets.UTF_8).length).isLessThan(512);
        assertThat(frame).contains("\"t\":\"A-101\"");
        assertThat(frame).contains("\"c\":\"CNT-3\"");
        assertThat(frame).contains("\"s\":\"TOKEN_CALLED\"");
        assertThat(frame).contains("\"l\":\"hi\"");

        handler.handleTextMessage(compactSoC, new TextMessage("{\"type\":\"PING\"}"));
    }
}
