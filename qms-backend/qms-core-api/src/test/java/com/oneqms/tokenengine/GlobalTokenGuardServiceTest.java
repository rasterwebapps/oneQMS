package com.oneqms.tokenengine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.shared.QmsException;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.GuardRequest;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.ToggleDecision;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.ToggleExecutionMode;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GlobalTokenGuardServiceTest {

    private final GlobalTokenGuardService guard = new GlobalTokenGuardService();
    private final Instant now = Instant.parse("2026-12-18T10:30:00Z");
    private final Instant nextRollover = Instant.parse("2026-12-19T00:00:00Z");

    @Test
    void blocksImmediateMidDayToggleAndAutoSchedulesForNextRollover() {
        GuardRequest immediateReq = new GuardRequest(
            true, "SITE_MANAGER", true, 12,
            ToggleExecutionMode.IMMEDIATE_ONLY, false, "Switch to global", nextRollover
        );
        assertThatThrownBy(() -> guard.evaluateToggle(immediateReq, now))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> {
                assertThat(((QmsException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(((QmsException) ex).getErrorCode()).isEqualTo("ACTIVE_TOKENS_PRESENT");
            });

        GuardRequest autoScheduleReq = new GuardRequest(
            true, "SITE_MANAGER", true, 12,
            ToggleExecutionMode.AUTO_SCHEDULE_IF_ACTIVE, false, "Switch at rollover", nextRollover
        );
        var result = guard.evaluateToggle(autoScheduleReq, now);
        assertThat(result.decision()).isEqualTo(ToggleDecision.SCHEDULED_FOR_NEXT_ROLLOVER);
        assertThat(result.effectiveAtUtc()).isEqualTo(nextRollover);
    }

    @Test
    void breakGlassAllowedForTenantAdminButForbiddenForSiteManager() {
        GuardRequest managerBreakGlass = new GuardRequest(
            true, "SITE_MANAGER", true, 5,
            ToggleExecutionMode.IMMEDIATE_ONLY, true, "Emergency", nextRollover
        );
        assertThatThrownBy(() -> guard.evaluateToggle(managerBreakGlass, now))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("BREAK_GLASS_FORBIDDEN"));

        GuardRequest adminBreakGlass = new GuardRequest(
            true, "TENANT_ADMIN", true, 5,
            ToggleExecutionMode.IMMEDIATE_ONLY, true, "Emergency campus switch", nextRollover
        );
        var result = guard.evaluateToggle(adminBreakGlass, now);
        assertThat(result.decision()).isEqualTo(ToggleDecision.APPLIED_BREAK_GLASS);
        assertThat(result.allowMixedModeForInFlight()).isTrue();
    }

    @Test
    void appliesImmediatelyWhenZeroActiveTokensExist() {
        GuardRequest req = new GuardRequest(
            true, "SITE_MANAGER", true, 0,
            ToggleExecutionMode.IMMEDIATE_ONLY, false, "Pre-opening toggle", nextRollover
        );
        var result = guard.evaluateToggle(req, now);
        assertThat(result.decision()).isEqualTo(ToggleDecision.APPLIED_IMMEDIATELY);
    }
}
