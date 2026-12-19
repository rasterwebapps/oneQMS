package com.oneqms.securityregistry.web;

import com.oneqms.securityregistry.WsTicketService;
import com.oneqms.shared.TenantContext;
import java.time.Instant;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exchanges an authenticated Bearer/Device JWT for a single-use 30s WebSocket ticket (INT-WS-002).
 */
@RestController
@RequestMapping("/api/v1/ws")
public class WsTicketController {

    private final WsTicketService wsTicketService;

    public WsTicketController(WsTicketService wsTicketService) {
        this.wsTicketService = wsTicketService;
    }

    public record WsTicketResponse(
        String ticket,
        long expiresInSeconds,
        String wsEndpoint,
        Set<String> supportedSubProtocols
    ) {}

    @PostMapping("/ticket")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE','API_CLIENT') or hasAuthority('SCOPE_display:subscribe')")
    public WsTicketResponse issueTicket() {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        long tenantId = TenantContext.requireTenantId();
        var record = wsTicketService.issueTicket(
            tenantId,
            ctx.actorId(),
            ctx.clientId() != null ? ctx.clientId() : ctx.actorId(),
            Set.of("tenant:" + tenantId + ":"),
            Instant.now()
        );
        return new WsTicketResponse(
            record.ticket(),
            WsTicketService.TICKET_TTL.toSeconds(),
            "/ws/v1",
            Set.of("qms.v1", "qms.v1.compact")
        );
    }
}
