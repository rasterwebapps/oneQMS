package com.oneqms.licensing;

import com.oneqms.shared.QmsException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Enforces signed licensing caps, soft expiry grace period, and monotonic clock-rollback detection (DEC-02, GAP-05).
 * Live queue issuance and calling NEVER halt on expiry (patient/customer safety first).
 */
@Service
public class LicenseEnforcementService {

    private static final Duration CLOCK_SKEW_TOLERANCE = Duration.ofMinutes(5);

    private final Map<Long, LicensePayload> tenantLicenses = new ConcurrentHashMap<>();
    private final Map<Long, Instant> lastSeenWatermarks = new ConcurrentHashMap<>();

    public enum LicenseState {
        ACTIVE,
        GRACE_PERIOD_WARNING,
        EXPIRED_EXPANSION_BLOCKED,
        CLOCK_ANOMALY_WARNING
    }

    public record LicenseStatusView(
        long tenantId,
        LicenseState state,
        boolean enforced,
        int maxSites,
        int maxActiveServicePoints,
        Set<String> enabledFeatures,
        Instant validUntil,
        int graceDays,
        Instant lastSeenUtc
    ) {}

    public LicenseStatusView registerTenantLicense(long tenantId, LicensePayload payload) {
        Instant now = Instant.now();
        tenantLicenses.put(tenantId, payload);
        lastSeenWatermarks.merge(tenantId, now, (prev, cur) -> cur.isAfter(prev) ? cur : prev);
        return getLicenseStatus(tenantId);
    }

    public LicenseStatusView getLicenseStatus(long tenantId) {
        LicensePayload license = tenantLicenses.get(tenantId);
        Instant now = Instant.now();
        Instant lastSeen = lastSeenWatermarks.get(tenantId);
        if (license == null) {
            return new LicenseStatusView(
                tenantId, LicenseState.ACTIVE, false, Integer.MAX_VALUE, Integer.MAX_VALUE,
                Set.of("GLOBAL_TOKEN", "NEURAL_TTS", "SIGNAGE_CMS", "MIS_EXPORT"),
                null, 0, lastSeen
            );
        }
        LicenseState state = evaluateStatus(license, now, lastSeen);
        if (state != LicenseState.CLOCK_ANOMALY_WARNING) {
            lastSeenWatermarks.merge(tenantId, now, (prev, cur) -> cur.isAfter(prev) ? cur : prev);
        }
        return new LicenseStatusView(
            tenantId, state, true, license.maxSites(), license.maxActiveServicePoints(),
            license.enabledFeatures() != null ? Set.copyOf(license.enabledFeatures()) : Set.of(),
            license.validUntil(), license.graceDays(), lastSeenWatermarks.get(tenantId)
        );
    }

    public void assertCanProvisionSiteForTenant(long tenantId, int currentActiveSites) {
        LicensePayload license = tenantLicenses.get(tenantId);
        if (license == null) {
            return;
        }
        Instant now = Instant.now();
        Instant lastSeen = lastSeenWatermarks.get(tenantId);
        assertCanProvisionSite(license, currentActiveSites, now, lastSeen);
        lastSeenWatermarks.merge(tenantId, now, (prev, cur) -> cur.isAfter(prev) ? cur : prev);
    }

    public void assertCanActivateServicePointForTenant(long tenantId, int currentActiveServicePoints) {
        LicensePayload license = tenantLicenses.get(tenantId);
        if (license == null) {
            return;
        }
        Instant now = Instant.now();
        Instant lastSeen = lastSeenWatermarks.get(tenantId);
        assertCanActivateServicePoint(license, currentActiveServicePoints, now, lastSeen);
        lastSeenWatermarks.merge(tenantId, now, (prev, cur) -> cur.isAfter(prev) ? cur : prev);
    }

    public LicenseState evaluateStatus(LicensePayload license, Instant nowUtc, Instant lastSeenUtc) {
        if (lastSeenUtc != null && nowUtc.isBefore(lastSeenUtc.minus(CLOCK_SKEW_TOLERANCE))) {
            return LicenseState.CLOCK_ANOMALY_WARNING;
        }
        if (!nowUtc.isAfter(license.validUntil())) {
            return LicenseState.ACTIVE;
        }
        Instant graceEnd = license.validUntil().plus(Duration.ofDays(Math.max(0, license.graceDays())));
        if (!nowUtc.isAfter(graceEnd)) {
            return LicenseState.GRACE_PERIOD_WARNING;
        }
        return LicenseState.EXPIRED_EXPANSION_BLOCKED;
    }

    public void assertCanProvisionSite(LicensePayload license, int currentActiveSites, Instant nowUtc, Instant lastSeenUtc) {
        LicenseState state = evaluateStatus(license, nowUtc, lastSeenUtc);
        if (state == LicenseState.EXPIRED_EXPANSION_BLOCKED) {
            throw QmsException.forbidden("LICENSE_EXPIRED", "License expired; renew to provision new sites");
        }
        if (currentActiveSites >= license.maxSites()) {
            throw QmsException.forbidden(
                "LICENSE_LIMIT_EXCEEDED",
                "Licensed site cap (" + license.maxSites() + ") reached"
            );
        }
    }

    public void assertCanActivateServicePoint(
        LicensePayload license,
        int currentActiveServicePoints,
        Instant nowUtc,
        Instant lastSeenUtc
    ) {
        LicenseState state = evaluateStatus(license, nowUtc, lastSeenUtc);
        if (state == LicenseState.EXPIRED_EXPANSION_BLOCKED) {
            throw QmsException.forbidden("LICENSE_EXPIRED", "License expired; renew to activate new service points");
        }
        if (currentActiveServicePoints >= license.maxActiveServicePoints()) {
            throw QmsException.forbidden(
                "LICENSE_LIMIT_EXCEEDED",
                "Licensed active service-point cap (" + license.maxActiveServicePoints() + ") reached"
            );
        }
    }

    public boolean isFeatureEntitled(LicensePayload license, String featureCode) {
        return license.enabledFeatures() != null && license.enabledFeatures().contains(featureCode);
    }
}
