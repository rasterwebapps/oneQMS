package com.oneqms.securityregistry.internal;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Enforces DEC-12 transport security policy at startup.
 * Never silently downgrades HTTPS_STRICT to plain HTTP.
 */
@Component
public class TransportPolicyValidator {

    private static final Logger log = LoggerFactory.getLogger(TransportPolicyValidator.class);

    private final String mode;

    public TransportPolicyValidator(@Value("${qms.transport.mode:HTTPS_STRICT}") String mode) {
        this.mode = mode;
    }

    @PostConstruct
    public void validate() {
        switch (mode) {
            case "HTTPS_STRICT" -> log.info("Transport policy: HTTPS_STRICT (TLS 1.3 + HSTS enforced)");
            case "INTERNAL_HTTP_APPROVED" -> log.warn(
                "COMPLIANCE WARNING: Transport policy set to INTERNAL_HTTP_APPROVED. "
                    + "Permitted ONLY on isolated, air-gapped closed-LAN DM-B networks or local dev/test (DEC-12)."
            );
            default -> throw new IllegalStateException(
                "Invalid qms.transport.mode='" + mode + "'. Must be HTTPS_STRICT or INTERNAL_HTTP_APPROVED."
            );
        }
    }
}
