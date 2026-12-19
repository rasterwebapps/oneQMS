package com.oneqms.tokenengine.domain;

/**
 * Stage-level lifecycle states for an individual queue work item (SRS Section 5.2).
 */
public enum StageStatus {
    CREATED,
    WAITING,
    CALLED,
    SERVING,
    ON_HOLD,
    SKIPPED,
    TRANSFERRED,
    FORWARDED,
    COMPLETED,
    NO_SHOW,
    CANCELLED,
    EXPIRED
}
