package com.oneqms.tokenengine.domain;

/**
 * Journey-level lifecycle states (SRS Section 5.2).
 * Tracked independently from {@link StageStatus}.
 */
public enum JourneyStatus {
    OPEN,
    IN_PROGRESS,
    ACTIVE_IDLE,
    COMPLETED,
    PARTIALLY_COMPLETED,
    CANCELLED,
    EXPIRED
}
