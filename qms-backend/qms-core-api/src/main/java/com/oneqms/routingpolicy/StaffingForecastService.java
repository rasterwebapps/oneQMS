package com.oneqms.routingpolicy;

import org.springframework.stereotype.Service;

/**
 * Phase 4 Arrival & Workforce Staffing Forecaster (FR-ETA-002).
 * Recommends optimal active service points to stay within wait SLA target given arrival rate & service duration.
 */
@Service
public class StaffingForecastService {

    public record StaffingRecommendation(
        int expectedArrivalsPerHour,
        int avgServiceSeconds,
        double offeredTrafficErlangs,
        int recommendedActiveCounters,
        double projectedUtilization
    ) {}

    public StaffingRecommendation forecastRequiredCounters(
        int expectedArrivalsPerHour,
        int avgServiceSeconds,
        double maxTargetUtilization
    ) {
        int arrivals = Math.max(0, expectedArrivalsPerHour);
        int svcSec = Math.max(30, avgServiceSeconds);
        double targetUtil = Math.max(0.50, Math.min(0.92, maxTargetUtilization));

        double erlangs = (arrivals * (double) svcSec) / 3600.0;
        int minCounters = erlangs <= 0.0 ? 1 : Math.max(1, (int) Math.ceil(erlangs / targetUtil));
        // Add +1 buffer counter when traffic exceeds 3 Erlangs to absorb arrival bursts
        int recommended = erlangs > 3.0 ? minCounters + 1 : minCounters;
        double projectedUtil = Math.min(1.0, erlangs / recommended);

        return new StaffingRecommendation(arrivals, svcSec, erlangs, recommended, projectedUtil);
    }
}
