package com.oneqms.licensing;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Cryptographically signed tenant entitlement payload controlled solely by PLATFORM_ADMIN (DEC-02).
 */
public record LicensePayload(
    UUID tenantPublicId,
    int maxSites,
    int maxActiveServicePoints,
    Set<String> enabledFeatures,
    Instant validUntil,
    int graceDays
) {
    public String canonicalSigningString() {
        String sortedFeatures = enabledFeatures.stream().sorted().reduce((a, b) -> a + "," + b).orElse("");
        return tenantPublicId + "|" + maxSites + "|" + maxActiveServicePoints + "|"
            + sortedFeatures + "|" + validUntil.toEpochMilli() + "|" + graceDays;
    }
}
