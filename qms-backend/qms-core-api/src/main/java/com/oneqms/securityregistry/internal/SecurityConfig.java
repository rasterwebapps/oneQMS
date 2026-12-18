package com.oneqms.securityregistry.internal;

import com.oneqms.securityregistry.ApplicationRegistryService;
import com.oneqms.securityregistry.ClientRateLimiterService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Zero-Trust, Deny-by-Default Security Configuration (FR-SEC-005..007, FR-SEC-012, AC-11, AC-14, DEC-12).
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final String transportMode;
    private final List<String> allowedOrigins;
    private final ApplicationRegistryService registryService;
    private final ClientRateLimiterService rateLimiterService;

    public SecurityConfig() {
        this("HTTPS_STRICT", "http://localhost:4200,http://localhost:8080,https://localhost:8443", null, null);
    }

    @Autowired
    public SecurityConfig(
        @Value("${qms.transport.mode:HTTPS_STRICT}") String transportMode,
        @Value("${qms.cors.allowed-origins:http://localhost:4200,http://localhost:8080,https://localhost:8443}") String allowedOriginsCsv,
        @Autowired(required = false) ApplicationRegistryService registryService,
        @Autowired(required = false) ClientRateLimiterService rateLimiterService
    ) {
        this.transportMode = transportMode;
        this.allowedOrigins = Arrays.stream(allowedOriginsCsv.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
        this.registryService = registryService;
        this.rateLimiterService = rateLimiterService;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .cors(Customizer.withDefaults())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(headers -> {
                if ("HTTPS_STRICT".equalsIgnoreCase(transportMode)) {
                    headers.httpStrictTransportSecurity(hsts -> hsts
                        .includeSubDomains(true)
                        .maxAgeInSeconds(31536000)
                    );
                }
            })
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/v1/health/live",
                    "/actuator/health/**",
                    "/actuator/prometheus",
                    "/api/v1/public/visitor/status",
                    "/api/v1/public/visitor/feedback",
                    "/api/v1/public/visitor/stream",
                    "/api/v1/public/visitor/delay",
                    "/api/v1/public/visitor/leave"
                ).permitAll()
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(keycloakJwtAuthenticationConverter()))
            )
            .addFilterAfter(
                new TenantRlsContextFilter(registryService, rateLimiterService),
                BearerTokenAuthenticationFilter.class
            );
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOrigins(allowedOrigins);
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of(
            "Authorization", "Content-Type", "Idempotency-Key", "If-Match", "X-Request-Id", "X-Acted-By-User"
        ));
        cfg.setExposedHeaders(List.of("ETag", "X-Request-Id"));
        cfg.setAllowCredentials(true);
        cfg.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cfg);
        return source;
    }

    @Bean
    public JwtAuthenticationConverter keycloakJwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::extractKeycloakAuthorities);
        return converter;
    }

    @SuppressWarnings("unchecked")
    private static Collection<GrantedAuthority> extractKeycloakAuthorities(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();

        // Keycloak realm_access.roles -> ROLE_*
        Object realmAccess = jwt.getClaim("realm_access");
        if (realmAccess instanceof Map<?, ?> map && map.get("roles") instanceof Collection<?> roles) {
            for (Object role : roles) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
        }

        // Standard OAuth2 space-delimited scope claim -> SCOPE_*
        String scope = jwt.getClaimAsString("scope");
        if (scope != null && !scope.isBlank()) {
            for (String s : scope.split("\\s+")) {
                if (!s.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + s));
                }
            }
        }
        return authorities;
    }
}
