package com.oneqms.securityregistry;

import java.util.Set;

/**
 * Application Registry lifecycle status and four-eyes high-risk scope definitions (FR-SEC-001, FR-SEC-002, GAP-02).
 */
public final class RegistryPolicy {

    private RegistryPolicy() {}

    public enum ClientStatus {
        PENDING,
        AWAITING_SECOND_APPROVAL,
        ACTIVE,
        SUSPENDED,
        REVOKED
    }

    public static final Set<String> HIGH_RISK_SCOPES = Set.of(
        "config:admin",
        "report:export",
        "pii:read",
        "token:issue:global",
        "queue:operate:proxy"
    );

    public static boolean requiresFourEyes(Set<String> requestedScopes) {
        return requestedScopes != null && requestedScopes.stream().anyMatch(HIGH_RISK_SCOPES::contains);
    }
}
