package com.oneqms.licensing;

import com.oneqms.shared.QmsException;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * Enforces signed licensing caps, soft expiry grace period, and monotonic clock-rollback detection (DEC-02, GAP-05).
 * Live queue issuance and calling NEVER halt on expiry (patient/customer safety first).
 */
@Service
public class LicenseEnforcementService {

    private static final Duration CLOCK_SKEW_TOLERANCE = Duration.ofMinutes(5);

    public enum LicenseState {
        ACTIVE,
        GRACE_PERIOD_WARNING,
        EXPIRED_EXPANSION_BLOCKED,
        CLOCK_ANOMALY_WARNING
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
