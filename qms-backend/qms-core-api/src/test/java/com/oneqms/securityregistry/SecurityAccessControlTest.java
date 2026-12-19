package com.oneqms.securityregistry;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.securityregistry.internal.SecurityConfig;
import com.oneqms.securityregistry.web.ApplicationRegistryController;
import com.oneqms.shared.web.GlobalProblemExceptionHandler;
import com.oneqms.shared.web.HealthController;
import java.util.List;
import java.util.Map;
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
 * Verifies P0 Zero-Trust Security Controls: AC-11 (401), AC-12 (403), FR-SEC-012 (health probe),
 * FR-SEC-018 (reject unknown JSON fields), and INT-API-003 (RFC 9457 ProblemDetail).
 */
@WebMvcTest(controllers = {HealthController.class, ApplicationRegistryController.class})
@Import({
    SecurityConfig.class,
    ApplicationRegistryService.class,
    AuditLedgerService.class,
    GlobalProblemExceptionHandler.class
})
class SecurityAccessControlTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void healthLiveIsAccessibleWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/v1/health/live"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void unauthenticatedCallToClientsReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/clients"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void operatorRoleIsForbiddenFromRegisteringClient() throws Exception {
        mockMvc.perform(post("/api/v1/clients")
                .with(jwt()
                    .jwt(j -> j.subject("op-1").claim("tenant_id", 1L).claim("realm_access", Map.of("roles", List.of("OPERATOR"))))
                    .authorities(new SimpleGrantedAuthority("ROLE_OPERATOR")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"RogueApp","ownerContact":"a@b.com","environment":"PROD","requestedScopes":["token:issue"]}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    @Test
    void unknownJsonFieldIsRejectedWithRfc9457ProblemDetail() throws Exception {
        mockMvc.perform(post("/api/v1/clients")
                .with(jwt()
                    .jwt(j -> j.subject("admin-1").claim("tenant_id", 1L))
                    .authorities(new SimpleGrantedAuthority("ROLE_TENANT_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"HMIS","ownerContact":"it@hosp.org","environment":"PROD","requestedScopes":["token:issue"],"injectedField":"evil"}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("MALFORMED_OR_UNKNOWN_FIELD"))
            .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void tenantAdminCanRegisterPendingClient() throws Exception {
        mockMvc.perform(post("/api/v1/clients")
                .with(jwt()
                    .jwt(j -> j.subject("admin-1").claim("tenant_id", 42L))
                    .authorities(new SimpleGrantedAuthority("ROLE_TENANT_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"HMIS-Prod","ownerContact":"it@hosp.org","environment":"PRODUCTION","requestedScopes":["token:issue","queue:operate:proxy"]}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.tenantId").value(42))
            .andExpect(jsonPath("$.status").value("PENDING"));
    }
}
