package com.oneqms.securityregistry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.shared.QmsException;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class WsTicketServiceTest {

    private final WsTicketService service = new WsTicketService();

    @Test
    void ticketIsSingleUseAndExpiresAfter30Seconds() {
        Instant now = Instant.parse("2026-12-18T10:00:00Z");
        var issued = service.issueTicket(1L, "disp-1", "disp-client", Set.of("tenant:1:"), now);

        // Consuming within 30s succeeds once
        var consumed = service.consumeTicket(issued.ticket(), now.plusSeconds(10));
        assertThat(consumed.tenantId()).isEqualTo(1L);

        // Replay is rejected with 401
        assertThatThrownBy(() -> service.consumeTicket(issued.ticket(), now.plusSeconds(11)))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        // Expired ticket (>30s) is rejected with 401
        var expiring = service.issueTicket(1L, "disp-2", "disp-client-2", Set.of("tenant:1:"), now);
        assertThatThrownBy(() -> service.consumeTicket(expiring.ticket(), now.plusSeconds(31)))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("WS_TICKET_EXPIRED"));
    }

    @Test
    void revokingClientInvalidatesPendingTickets() {
        Instant now = Instant.parse("2026-12-18T10:00:00Z");
        var issued = service.issueTicket(1L, "disp-1", "rogue-device", Set.of("tenant:1:"), now);
        service.revokeAllForClient(1L, "rogue-device");

        assertThatThrownBy(() -> service.consumeTicket(issued.ticket(), now.plusSeconds(2)))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("WS_TICKET_INVALID"));
    }
}
