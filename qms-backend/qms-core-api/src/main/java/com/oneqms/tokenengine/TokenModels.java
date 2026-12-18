package com.oneqms.tokenengine;

import com.oneqms.tokenengine.domain.JourneyStatus;
import com.oneqms.tokenengine.domain.StageStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Exposed API/domain models for Token Journeys, Stages, Remarks, Print Payloads, and Outbox Events.
 */
public final class TokenModels {

    private TokenModels() {}

    public enum NumberScope {
        SERVICE,
        SITE,
        GLOBAL
    }

    public record PrintPayload(
        String tokenNumber,
        String language,
        String serviceLabel,
        int waitingAhead,
        int estimatedWaitSeconds,
        String qrPayload,
        String promotionalFooter
    ) {}

    public record TokenStageView(
        long id,
        UUID publicId,
        long journeyId,
        String tokenNumber,
        int sequenceOrder,
        long siteId,
        Long zoneId,
        long serviceId,
        String serviceCode,
        String enqueueSource,
        Long assignedServicePointId,
        Long returnToServicePointId,
        int priorityScore,
        StageStatus status,
        int recallCount,
        Instant enqueuedAt,
        Instant calledAt,
        Instant servingStartedAt,
        Instant completedAt
    ) {}

    public record TokenRemarkView(
        long id,
        long servicePointId,
        String operatorId,
        String text,
        Instant createdAt
    ) {}

    public record TokenJourneyView(
        long id,
        UUID publicId,
        long tenantId,
        long originSiteId,
        long currentSiteId,
        LocalDate businessDate,
        String tokenNumber,
        NumberScope numberScope,
        boolean roaming,
        String externalRef,
        String preferredLanguage,
        JourneyStatus journeyStatus,
        List<TokenStageView> stages,
        List<TokenRemarkView> remarks,
        PrintPayload printPayload,
        String renderedTicketHtml,
        Instant issuedAt
    ) {}

    public record GlobalLookupSummary(
        UUID tokenPublicId,
        String tokenNumber,
        JourneyStatus journeyStatus,
        long currentSiteId,
        boolean roaming
    ) {}

    public record GlobalTokenPolicy(
        boolean enabled,
        NumberScope uniquenessScope,
        String tokenPrefix,
        boolean allowParallelQueues,
        boolean allowMixedMode
    ) {
        public static GlobalTokenPolicy defaultOff() {
            return new GlobalTokenPolicy(false, NumberScope.SITE, "G", false, true);
        }
    }

    public record OutboxEventRecord(
        UUID eventId,
        long tenantId,
        String aggregateType,
        long aggregateId,
        String eventType,
        String channel,
        Map<String, Object> payload,
        Instant createdAt
    ) {}

    public record FloorCounterStatusView(
        UUID servicePointPublicId,
        String code,
        String displayName,
        String status,
        String currentTokenNumber,
        int waitingCount,
        long maxWaitSeconds,
        int slaWaitSeconds,
        boolean slaBreached
    ) {}
}
