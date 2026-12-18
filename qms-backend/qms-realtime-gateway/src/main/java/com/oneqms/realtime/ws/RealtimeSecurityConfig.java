package com.oneqms.realtime.ws;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Explicit Deny-by-Default SecurityFilterChain for qms-realtime-gateway (AC-14, INT-WS-002).
 * /ws/v1 performs single-use 30s Valkey ticket authentication inside QmsWebSocketHandler
 * (strictly forbidding JWTs in query strings). Actuator health/prometheus probes are permitted
 * for container healthchecks and internal Prometheus scraping.
 */
@Configuration
@EnableWebSecurity
public class RealtimeSecurityConfig {

    @Bean
    public SecurityFilterChain realtimeSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/ws/v1",
                    "/actuator/health/**",
                    "/actuator/prometheus"
                ).permitAll()
                .anyRequest().denyAll()
            )
            .build();
    }
}
