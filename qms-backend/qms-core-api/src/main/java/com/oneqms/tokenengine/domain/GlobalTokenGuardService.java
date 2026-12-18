package com.oneqms.tokenengine.domain;

import com.oneqms.shared.QmsException;
import java.time.Instant;
import java.util.Set;

/**
 * Enforces the On-Demand Global Token Mid-Day Change Guard and 24x7 rollover activation rules (DEC-05, GAP-08).
 */
public final class GlobalTokenGuardService {

    private static final Set<String> CONFIG_ROLES = Set.of("PLATFORM_ADMIN", "TENANT_ADMIN", "SITE_MANAGER");
    private static final Set<String> BREAK_GLASS_ROLES = Set.of("PLATFORM_ADMIN", "TENANT_ADMIN");

    public enum ToggleExecutionMode {
        AUTO_SCHEDULE_IF_ACTIVE,
        IMMEDIATE_ONLY
    }

    public enum ToggleDecision {
        APPLIED_IMMEDIATELY,
        APPLIED_BREAK_GLASS,
        SCHEDULED_FOR_NEXT_ROLLOVER
    }

    public record GuardRequest(
        boolean tenantEntitled,
        String actorRole,
        boolean mfaStepUpVerified,
        long activeTokenCount,
        ToggleExecutionMode requestedMode,
        boolean forceBreakGlass,
        String reason,
        Instant nextRolloverUtc
    ) {}

    public record GuardResult(
        ToggleDecision decision,
        Instant effectiveAtUtc,
        boolean allowMixedModeForInFlight
    ) {}

    public GuardResult evaluateToggle(GuardRequest req, Instant nowUtc) {
        if (!req.tenantEntitled()) {
            throw QmsException.forbidden("GLOBAL_TOKEN_NOT_ENTITLED", "Tenant is not entitled to Global Token Mode");
        }
        if (req.actorRole() == null || !CONFIG_ROLES.contains(req.actorRole())) {
            throw QmsException.forbidden("ROLE_NOT_AUTHORIZED", "Role cannot modify Global Token policy");
        }
        if (!req.mfaStepUpVerified()) {
            throw QmsException.forbidden("MFA_STEP_UP_REQUIRED", "Recent MFA re-authentication is required");
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw QmsException.badRequest("REASON_REQUIRED", "A recorded reason is mandatory for Global Token changes");
        }

        if (req.activeTokenCount() == 0) {
            return new GuardResult(ToggleDecision.APPLIED_IMMEDIATELY, nowUtc, true);
        }

        if (req.forceBreakGlass()) {
            if (!BREAK_GLASS_ROLES.contains(req.actorRole())) {
                throw QmsException.forbidden(
                    "BREAK_GLASS_FORBIDDEN",
                    "Immediate mid-day break-glass override is restricted to PLATFORM_ADMIN and TENANT_ADMIN"
                );
            }
            return new GuardResult(ToggleDecision.APPLIED_BREAK_GLASS, nowUtc, true);
        }

        if (req.requestedMode() == ToggleExecutionMode.IMMEDIATE_ONLY) {
            throw QmsException.conflict(
                "ACTIVE_TOKENS_PRESENT",
                "Cannot switch Global Token Mode mid-day while " + req.activeTokenCount()
                    + " active token(s) exist; schedule for next business-day rollover"
            );
        }

        return new GuardResult(ToggleDecision.SCHEDULED_FOR_NEXT_ROLLOVER, req.nextRolloverUtc(), true);
    }

    /**
     * At scheduled rollover (GAP-08), policy activates unconditionally for the new business_date
     * even on 24x7 sites with carried-over overnight tokens (which finish cleanly under mixed mode).
     */
    public boolean canActivateScheduledRollover(Instant scheduledForUtc, Instant nowUtc) {
        return !nowUtc.isBefore(scheduledForUtc);
    }
}
