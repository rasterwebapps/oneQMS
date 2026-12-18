package com.oneqms.shared.web;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Minimal unauthenticated liveness probe (FR-SEC-012).
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    @GetMapping("/live")
    public Map<String, String> live() {
        return Map.of("status", "UP");
    }
}
