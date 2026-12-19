package com.oneqms.tokenengine.domain;

import com.oneqms.shared.QmsException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Closed Two-Level State Machine separating Stage transitions from derived Journey status (SRS Section 5.2).
 */
public final class TokenStateMachine {

    private static final Map<StageStatus, Set<StageStatus>> ALLOWED_STAGE_TRANSITIONS = new EnumMap<>(StageStatus.class);

    static {
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.CREATED, EnumSet.of(
            StageStatus.WAITING, StageStatus.CANCELLED, StageStatus.EXPIRED
        ));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.WAITING, EnumSet.of(
            StageStatus.CALLED, StageStatus.CANCELLED, StageStatus.EXPIRED
        ));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.CALLED, EnumSet.of(
            StageStatus.SERVING, StageStatus.WAITING, StageStatus.SKIPPED, StageStatus.ON_HOLD, StageStatus.CANCELLED
        ));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.SERVING, EnumSet.of(
            StageStatus.COMPLETED, StageStatus.ON_HOLD, StageStatus.TRANSFERRED, StageStatus.FORWARDED, StageStatus.CANCELLED
        ));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.ON_HOLD, EnumSet.of(
            StageStatus.WAITING, StageStatus.CANCELLED, StageStatus.EXPIRED
        ));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.SKIPPED, EnumSet.of(
            StageStatus.WAITING, StageStatus.NO_SHOW, StageStatus.EXPIRED
        ));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.TRANSFERRED, EnumSet.noneOf(StageStatus.class));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.FORWARDED, EnumSet.noneOf(StageStatus.class));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.COMPLETED, EnumSet.noneOf(StageStatus.class));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.NO_SHOW, EnumSet.noneOf(StageStatus.class));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.CANCELLED, EnumSet.noneOf(StageStatus.class));
        ALLOWED_STAGE_TRANSITIONS.put(StageStatus.EXPIRED, EnumSet.noneOf(StageStatus.class));
    }

    private TokenStateMachine() {}

    public static void assertValidStageTransition(StageStatus from, StageStatus to) {
        if (from == null || to == null) {
            throw QmsException.badRequest("NULL_STAGE_STATUS", "Stage status cannot be null");
        }
        Set<StageStatus> allowed = ALLOWED_STAGE_TRANSITIONS.getOrDefault(from, Set.of());
        if (!allowed.contains(to)) {
            throw QmsException.conflict(
                "INVALID_STATE_TRANSITION",
                "Transition from " + from + " to " + to + " is not permitted"
            );
        }
    }

    /**
     * Derives Journey status from all stages in the journey and roaming flag (FR-GLB-007).
     */
    public static JourneyStatus deriveJourneyStatus(
        List<StageStatus> stageStatuses,
        boolean isRoamingGlobal,
        boolean explicitlyClosed
    ) {
        if (explicitlyClosed) {
            return JourneyStatus.COMPLETED;
        }
        if (stageStatuses == null || stageStatuses.isEmpty()) {
            return isRoamingGlobal ? JourneyStatus.ACTIVE_IDLE : JourneyStatus.OPEN;
        }

        boolean anyActive = stageStatuses.stream().anyMatch(s ->
            s == StageStatus.CALLED || s == StageStatus.SERVING || s == StageStatus.ON_HOLD
        );
        boolean anyWaitingOrCreated = stageStatuses.stream().anyMatch(s ->
            s == StageStatus.WAITING || s == StageStatus.CREATED || s == StageStatus.SKIPPED
        );
        boolean anyCompleted = stageStatuses.stream().anyMatch(s ->
            s == StageStatus.COMPLETED || s == StageStatus.TRANSFERRED || s == StageStatus.FORWARDED
        );
        boolean allCompleted = stageStatuses.stream().allMatch(s ->
            s == StageStatus.COMPLETED || s == StageStatus.TRANSFERRED || s == StageStatus.FORWARDED
        );
        boolean allCancelled = stageStatuses.stream().allMatch(s -> s == StageStatus.CANCELLED);
        boolean allExpired = stageStatuses.stream().allMatch(s ->
            s == StageStatus.EXPIRED || s == StageStatus.NO_SHOW
        );

        if (anyActive) {
            return JourneyStatus.IN_PROGRESS;
        }
        if (anyWaitingOrCreated) {
            return anyCompleted ? JourneyStatus.IN_PROGRESS : JourneyStatus.OPEN;
        }
        if (allCompleted) {
            return isRoamingGlobal ? JourneyStatus.ACTIVE_IDLE : JourneyStatus.COMPLETED;
        }
        if (allCancelled) {
            return JourneyStatus.CANCELLED;
        }
        if (allExpired) {
            return JourneyStatus.EXPIRED;
        }
        return JourneyStatus.PARTIALLY_COMPLETED;
    }
}
