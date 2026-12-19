package com.oneqms.securityregistry.internal;

import com.oneqms.securityregistry.ApplicationRegistryService;
import com.oneqms.securityregistry.ClientRateLimiterService;
import com.oneqms.shared.QmsException;
import com.oneqms.shared.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Extracts verified tenant_id EXCLUSIVELY from the authenticated JWT claim (AC-10),
 * enforces fast client revocation (AC-13), proxy-scope checks on X-Acted-By-User (GAP-02),
 * and sliding-window API rate limiting (AC-24).
 * Registered exclusively inside SecurityFilterChain (not as a standalone servlet filter).
 */
public class TenantRlsContextFilter extends OncePerRequestFilter {

    private static final int DEFAULT_CLIENT_LIMIT_PER_MIN = 600;

    private final ApplicationRegistryService registryService;
    private final ClientRateLimiterService rateLimiterService;

    public TenantRlsContextFilter() {
        this(null, null);
    }

    public TenantRlsContextFilter(
        ApplicationRegistryService registryService,
        ClientRateLimiterService rateLimiterService
    ) {
        this.registryService = registryService;
        this.rateLimiterService = rateLimiterService;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            String traceId = request.getHeader("X-Request-Id");
            if (traceId == null || traceId.isBlank()) {
                traceId = UUID.randomUUID().toString();
            }
            response.setHeader("X-Request-Id", traceId);

            if (auth instanceof JwtAuthenticationToken jwtAuth) {
                Jwt jwt = jwtAuth.getToken();
                Long tenantId = parseTenantId(jwt.getClaim("tenant_id"));
                String actorId = jwt.getSubject();
                String clientId = jwt.getClaimAsString("azp");
                String effectiveClient = (clientId != null && !clientId.isBlank()) ? clientId : actorId;

                if (tenantId != null && registryService != null
                    && effectiveClient != null && registryService.isClientRevoked(tenantId, effectiveClient)) {
                    writeProblem(response, 401, "CLIENT_REVOKED", "API client or device has been revoked", traceId);
                    return;
                }

                if (tenantId != null && rateLimiterService != null && effectiveClient != null) {
                    try {
                        rateLimiterService.enforce(
                            tenantId, effectiveClient, DEFAULT_CLIENT_LIMIT_PER_MIN, 60, java.time.Instant.now()
                        );
                    } catch (QmsException rateEx) {
                        writeProblem(response, rateEx.getStatus().value(), rateEx.getErrorCode(), rateEx.getMessage(), traceId);
                        return;
                    }
                }

                // GAP-02: Only honor X-Acted-By-User header when caller holds SCOPE_queue:operate:proxy or ROLE_API_CLIENT
                String actedBy = null;
                String rawActedBy = request.getHeader("X-Acted-By-User");
                if (rawActedBy != null && !rawActedBy.isBlank() && hasProxyAuthority(jwtAuth)) {
                    actedBy = rawActedBy.trim();
                }

                TenantContext.set(new TenantContext.Context(tenantId, actorId, clientId, actedBy, traceId));
            }
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private static boolean hasProxyAuthority(Authentication auth) {
        for (GrantedAuthority authority : auth.getAuthorities()) {
            String a = authority.getAuthority();
            if ("SCOPE_queue:operate:proxy".equals(a) || "ROLE_API_CLIENT".equals(a)) {
                return true;
            }
        }
        return false;
    }

    private static void writeProblem(
        HttpServletResponse response, int status, String errorCode, String detail, String traceId
    ) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write(
            "{\"type\":\"https://oneqms.io/problems/" + errorCode.toLowerCase().replace('_', '-')
                + "\",\"title\":\"" + (status == 429 ? "Too Many Requests" : "Unauthorized")
                + "\",\"status\":" + status
                + ",\"detail\":\"" + detail.replace("\"", "'")
                + "\",\"errorCode\":\"" + errorCode
                + "\",\"traceId\":\"" + traceId + "\"}"
        );
    }

    private Long parseTenantId(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(raw.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
