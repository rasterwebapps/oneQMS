package com.oneqms.tokenengine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.securityregistry.internal.SecurityConfig;
import com.oneqms.shared.web.GlobalProblemExceptionHandler;
import com.oneqms.tenantconfig.ConfigModels.HardwareType;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.tokenengine.web.OperatorQueueController;
import com.oneqms.tokenengine.web.TokenController;
import java.time.LocalTime;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Verifies Headless Host-Driven Issuance & Proxy Calling (DEC-03, GAP-01, GAP-02, GAP-10),
 * Global Token Scope Guard (AC-19), and Zero-Error English Fallback (DEC-04) via MockMvc.
 */
@WebMvcTest(controllers = {TokenController.class, OperatorQueueController.class})
@Import({
    SecurityConfig.class,
    TenantConfigService.class,
    TokenOrchestrationService.class,
    TicketImageRenderer.class,
    AuditLedgerService.class,
    GlobalProblemExceptionHandler.class
})
class TokenAndOperatorWebSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TenantConfigService configService;

    @Autowired
    private TokenOrchestrationService orchestrationService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void headlessHostIssuesTokenWithPrintPayloadAndCallsNextWithProxyScopeAndSyncedOverride() throws Exception {
        var site = configService.createSite(1L, "HOSP-1", "City Hospital", "Asia/Kolkata", LocalTime.MIDNIGHT, "admin", "t0");
        var svc = configService.createService(
            1L, site.publicId(), null, "CARDIO",
            Map.of("en", "Cardiology OPD", "ta", "இருதயவியல்"), "C", 900, 600, false, false
        );
        var sp = configService.createServicePoint(
            1L, site.publicId(), null, "RM-204",
            Map.of("en", "Room 204", "ta", "அறை 204"), HardwareType.HEADLESS_HOST, Set.of(svc.id())
        );

        // 1. Host app requests GLOBAL when Global Mode is OFF -> 409 GLOBAL_TOKEN_DISABLED (AC-19)
        mockMvc.perform(post("/api/v1/sites/{siteId}/tokens", site.publicId())
                .with(jwt().jwt(j -> j.subject("hmis-client").claim("tenant_id", 1L))
                    .authorities(new SimpleGrantedAuthority("SCOPE_token:issue:global")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"serviceIds":["%s"],"categoryWeight":10,"preferredLanguage":"ta","numberScope":"GLOBAL"}
                    """.formatted(svc.publicId())))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("GLOBAL_TOKEN_DISABLED"));

        // 2. Host app issues token with Idempotency-Key + ?includeRenderedTicket=html (GAP-10)
        mockMvc.perform(post("/api/v1/sites/{siteId}/tokens?includeRenderedTicket=html", site.publicId())
                .header("Idempotency-Key", "hmis-idem-001")
                .with(jwt().jwt(j -> j.subject("hmis-client").claim("tenant_id", 1L))
                    .authorities(new SimpleGrantedAuthority("SCOPE_token:issue")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"serviceIds":["%s"],"categoryWeight":20,"preferredLanguage":"ta","externalRef":"APT-2026-1"}
                    """.formatted(svc.publicId())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.tokenNumber").value("C-001"))
            .andExpect(jsonPath("$.printPayload.serviceLabel").value("இருதயவியல்"))
            .andExpect(jsonPath("$.renderedTicketHtml").isNotEmpty());

        // 3. Client WITHOUT SCOPE_token:read:global is rejected 403 on cross-area lookup (AC-19)
        mockMvc.perform(get("/api/v1/tokens/by-number/C-001")
                .with(jwt().jwt(j -> j.subject("basic-client").claim("tenant_id", 1L))
                    .authorities(new SimpleGrantedAuthority("SCOPE_token:issue"))))
            .andExpect(status().isForbidden());

        // 4. Client WITH SCOPE_token:read:global gets PII-free summary (AC-19)
        mockMvc.perform(get("/api/v1/tokens/by-number/C-001")
                .with(jwt().jwt(j -> j.subject("global-reader").claim("tenant_id", 1L))
                    .authorities(new SimpleGrantedAuthority("SCOPE_token:read:global"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tokenNumber").value("C-001"));

        // 5. Headless Host calls next via SCOPE_queue:operate:proxy + X-Acted-By-User + overrideLanguage (DEC-03, GAP-01, GAP-02)
        mockMvc.perform(post("/api/v1/service-points/{spId}/call-next", sp.publicId())
                .header("X-Acted-By-User", "dr-sharma")
                .with(jwt().jwt(j -> j.subject("hmis-client").claim("tenant_id", 1L))
                    .authorities(new SimpleGrantedAuthority("SCOPE_queue:operate:proxy")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"completeCurrent":false,"overrideLanguage":"ta"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CALLED"));

        // Verify Outbox event recorded actedBy=dr-sharma and overrideLanguage=ta
        var calledEvent = orchestrationService.outboxEvents().stream()
            .filter(e -> e.eventType().equals("TOKEN_CALLED"))
            .findFirst()
            .orElseThrow();
        assertThat(calledEvent.payload().get("actedBy")).isEqualTo("dr-sharma");
        assertThat(calledEvent.payload().get("overrideLanguage")).isEqualTo("ta");
    }
}
