package com.oneqms.routingpolicy;

import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Phase 4 Lightweight ML / EWMA Wait-Time ETA Predictor.
 * Combines Exponentially Weighted Moving Average of recent service durations,
 * active counter concurrency, and queue depth with cold-start safety bounds.
 */
@Service
public class EtaPredictionService {

    private static final double DEFAULT_ALPHA = 0.35;
    private static final int DEFAULT_COLD_START_SECONDS = 240;

    public record EtaEstimate(
        int queueAhead,
        int activeCounters,
        int estimatedWaitMinutes,
        int confidenceBandMinutes,
        int ewmaServiceSeconds
    ) {}

    public EtaEstimate predictWaitTime(
        int queueAhead,
        int activeCounters,
        List<Integer> recentServiceDurationsSeconds,
        double peakLoadMultiplier
    ) {
        int safeQueueAhead = Math.max(0, queueAhead);
        int safeCounters = Math.max(1, activeCounters);
        double safeMultiplier = Math.max(0.5, Math.min(2.5, peakLoadMultiplier));

        double ewmaSeconds = computeEwma(recentServiceDurationsSeconds);
        double rawWaitSeconds = ((safeQueueAhead + 1) * ewmaSeconds / safeCounters) * safeMultiplier;
        int waitMinutes = safeQueueAhead == 0 ? 0 : Math.max(1, (int) Math.round(rawWaitSeconds / 60.0));

        // Wider confidence band during cold-start or small sample size
        int sampleCount = recentServiceDurationsSeconds == null ? 0 : recentServiceDurationsSeconds.size();
        int bandMinutes = sampleCount < 5
            ? Math.max(2, (int) Math.ceil(waitMinutes * 0.30))
            : Math.max(1, (int) Math.ceil(waitMinutes * 0.15));

        return new EtaEstimate(
            safeQueueAhead,
            safeCounters,
            waitMinutes,
            bandMinutes,
            (int) Math.round(ewmaSeconds)
        );
    }

    private double computeEwma(List<Integer> durations) {
        if (durations == null || durations.isEmpty()) {
            return DEFAULT_COLD_START_SECONDS;
        }
        double ewma = Math.max(30, durations.get(0));
        for (int i = 1; i < durations.size(); i++) {
            int sample = Math.max(30, Math.min(7200, durations.get(i)));
            ewma = DEFAULT_ALPHA * sample + (1.0 - DEFAULT_ALPHA) * ewma;
        }
        return ewma;
    }
}
