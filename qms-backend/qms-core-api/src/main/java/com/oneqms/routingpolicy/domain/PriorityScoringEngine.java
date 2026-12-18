package com.oneqms.routingpolicy.domain;

import com.oneqms.routingpolicy.spi.RoutingStrategyPort;

/**
 * Deterministic Priority + Appointment + Starvation-Aging Scoring Engine (SRS Section 5.4, DEC-07).
 * Zero hardcoded business constants — all weights are configurable per Site/Service with advisable Balanced Defaults.
 */
public class PriorityScoringEngine implements RoutingStrategyPort {

    public record ScoringWeights(
        int categoryMultiplier,
        int managerBoostWeight,
        int emergencyWeight,
        int appointmentBonusWeight,
        int agingIntervalSeconds,
        int agingStepWeight
    ) {
        public static ScoringWeights balancedDefaults() {
            return new ScoringWeights(1, 50, 500, 30, 300, 5);
        }
    }

    public record StageFactors(
        int categoryWeight,
        int managerBoostLevel,
        boolean emergency,
        boolean checkedInAppointmentWithinGrace,
        long waitedSeconds
    ) {}

    public int calculateEffectiveScore(StageFactors factors, ScoringWeights weights) {
        long agingSteps = weights.agingIntervalSeconds() > 0
            ? Math.max(0, factors.waitedSeconds()) / weights.agingIntervalSeconds()
            : 0;

        long score = (long) weights.categoryMultiplier() * factors.categoryWeight()
            + (long) weights.managerBoostWeight() * Math.max(0, factors.managerBoostLevel())
            + (factors.emergency() ? weights.emergencyWeight() : 0L)
            + (factors.checkedInAppointmentWithinGrace() ? weights.appointmentBonusWeight() : 0L)
            + agingSteps * weights.agingStepWeight();

        return (int) Math.min(Integer.MAX_VALUE, Math.max(Integer.MIN_VALUE, score));
    }

    @Override
    public String strategyCode() {
        return "PRIORITY_FIFO_AGING_V1";
    }
}
