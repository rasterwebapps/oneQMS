package com.oneqms.tokenengine.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 SQL repository enforcing ACID atomic token sequencing,
 * FOR UPDATE SKIP LOCKED call-next reservation, Cross-Area Concurrency Guard,
 * Two-Level Journey/Stage persistence, append-only token_events, and Transactional Outbox (V004-V006).
 */
@Repository
public class PostgresQueueSqlRepository {

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public PostgresQueueSqlRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    /**
     * Atomic PostgreSQL counter allocation (SRS Section 5.3, DEC-06) — zero duplicates across nodes/kiosks.
     */
    @Transactional
    public long nextAtomicSequence(long tenantId, String scope, String scopeRef, String periodKey) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            INSERT INTO numbering_counter (tenant_id, scope, scope_ref, period_key, last_value, counter_mode, version)
            VALUES (:tenantId, :scope, :scopeRef, :periodKey, 1, 'STRICT', 1)
            ON CONFLICT (tenant_id, scope, scope_ref, period_key)
            DO UPDATE SET
                last_value = numbering_counter.last_value + 1,
                version = numbering_counter.version + 1
            RETURNING last_value
            """)
            .param("tenantId", tenantId)
            .param("scope", scope)
            .param("scopeRef", scopeRef)
            .param("periodKey", periodKey)
            .query(Long.class)
            .single();
    }

    @Transactional
    public long insertJourney(
        long tenantId,
        UUID publicId,
        long originSiteId,
        LocalDate businessDate,
        String tokenNumber,
        String numberScope,
        boolean roaming,
        String sourceChannel,
        String externalRef,
        String preferredLanguage,
        String journeyStatus,
        Instant issuedAt
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            INSERT INTO token_journeys (
                public_id, tenant_id, origin_site_id, current_site_id, business_date,
                token_number, base_number, number_scope, is_roaming, source_channel,
                external_ref, preferred_language, journey_status, issued_at
            ) VALUES (
                :publicId, :tenantId, :siteId, :siteId, :businessDate,
                :tokenNumber, :tokenNumber, :scope, :roaming, :sourceChannel,
                :externalRef, :lang, :status, :issuedAt
            ) RETURNING id
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", originSiteId)
            .param("businessDate", Date.valueOf(businessDate))
            .param("tokenNumber", tokenNumber)
            .param("scope", numberScope)
            .param("roaming", roaming)
            .param("sourceChannel", sourceChannel)
            .param("externalRef", externalRef)
            .param("lang", preferredLanguage)
            .param("status", journeyStatus)
            .param("issuedAt", Timestamp.from(issuedAt))
            .query(Long.class)
            .single();
    }

    @Transactional
    public long insertStage(
        long tenantId,
        UUID publicId,
        long journeyId,
        Instant journeyIssuedAt,
        int sequenceOrder,
        long siteId,
        long serviceId,
        String enqueueSource,
        int priorityScore,
        String stageStatus,
        Instant enqueuedAt
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            INSERT INTO token_stages (
                public_id, tenant_id, journey_id, journey_issued_at, sequence_order,
                site_id, service_id, enqueue_source, priority_score, stage_status, enqueued_at
            ) VALUES (
                :publicId, :tenantId, :journeyId, :journeyIssuedAt, :seqOrder,
                :siteId, :serviceId, :enqueueSource, :priorityScore, :status, :enqueuedAt
            ) RETURNING id
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("journeyId", journeyId)
            .param("journeyIssuedAt", Timestamp.from(journeyIssuedAt))
            .param("seqOrder", sequenceOrder)
            .param("siteId", siteId)
            .param("serviceId", serviceId)
            .param("enqueueSource", enqueueSource)
            .param("priorityScore", priorityScore)
            .param("status", stageStatus)
            .param("enqueuedAt", Timestamp.from(enqueuedAt))
            .query(Long.class)
            .single();
    }

    @Transactional
    public void updateStageStatus(long tenantId, long stageId, String newStatus, Long assignedServicePointId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            UPDATE token_stages
            SET stage_status = :status,
                assigned_service_point_id = COALESCE(:spId, assigned_service_point_id),
                called_at = CASE WHEN :status = 'CALLED' THEN now() ELSE called_at END,
                serving_started_at = CASE WHEN :status = 'SERVING' THEN now() ELSE serving_started_at END,
                completed_at = CASE WHEN :status IN ('COMPLETED','NO_SHOW','CANCELLED','EXPIRED') THEN now() ELSE completed_at END,
                version = version + 1
            WHERE id = :stageId AND tenant_id = :tenantId
            """)
            .param("status", newStatus)
            .param("spId", assignedServicePointId)
            .param("stageId", stageId)
            .param("tenantId", tenantId)
            .update();
    }

    /**
     * Atomic call-next reservation using SELECT ... FOR UPDATE SKIP LOCKED (AC-04)
     * plus Cross-Area Concurrency Guard (FR-GLB-006): never claims a stage whose journey
     * is currently CALLED or SERVING at another service point.
     */
    @Transactional
    public Optional<Long> claimNextEligibleStageId(long tenantId, long siteId, List<Long> mappedServiceIds) {
        if (mappedServiceIds == null || mappedServiceIds.isEmpty()) {
            return Optional.empty();
        }
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT s.id
            FROM token_stages s
            WHERE s.tenant_id = :tenantId
              AND s.site_id = :siteId
              AND s.service_id IN (:serviceIds)
              AND s.stage_status = 'WAITING'
              AND NOT EXISTS (
                  SELECT 1
                  FROM token_stages active_s
                  WHERE active_s.tenant_id = s.tenant_id
                    AND active_s.journey_id = s.journey_id
                    AND active_s.stage_status IN ('CALLED', 'SERVING')
              )
            ORDER BY s.priority_score DESC, s.enqueued_at ASC
            FOR UPDATE SKIP LOCKED
            LIMIT 1
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("serviceIds", mappedServiceIds)
            .query(Long.class)
            .optional();
    }

    @Transactional
    public void insertTokenEvent(
        long tenantId,
        long journeyId,
        Long stageId,
        String eventType,
        String fromStatus,
        String toStatus,
        String actorId,
        String clientId,
        String actedByExternalUser,
        Long servicePointId,
        String traceId
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO token_events (
                tenant_id, journey_id, stage_id, event_type, from_status, to_status,
                actor_id, client_id, acted_by_external_user, service_point_id, trace_id
            ) VALUES (
                :tenantId, :journeyId, :stageId, :eventType, :fromStatus, :toStatus,
                :actorId, :clientId, :actedBy, :spId, :traceId
            )
            """)
            .param("tenantId", tenantId)
            .param("journeyId", journeyId)
            .param("stageId", stageId)
            .param("eventType", eventType)
            .param("fromStatus", fromStatus)
            .param("toStatus", toStatus)
            .param("actorId", actorId == null ? "system" : actorId)
            .param("clientId", clientId)
            .param("actedBy", actedByExternalUser)
            .param("spId", servicePointId)
            .param("traceId", traceId == null ? "n/a" : traceId)
            .update();
    }

    /**
     * Writes a Transactional Outbox event inside the active PostgreSQL transaction (SRS Section 4.1).
     */
    @Transactional
    public void insertOutboxEvent(
        long tenantId,
        String aggregateType,
        long aggregateId,
        String eventType,
        String channel,
        String payloadJson
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO outbox_events (tenant_id, aggregate_type, aggregate_id, event_type, channel, payload, status)
            VALUES (:tenantId, :aggregateType, :aggregateId, :eventType, :channel, CAST(:payload AS jsonb), 'PENDING')
            """)
            .param("tenantId", tenantId)
            .param("aggregateType", aggregateType)
            .param("aggregateId", aggregateId)
            .param("eventType", eventType)
            .param("channel", channel)
            .param("payload", payloadJson)
            .update();
    }

    @Transactional
    public void updateJourneyStatus(long tenantId, long journeyId, String journeyStatus, long currentSiteId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            UPDATE token_journeys
            SET journey_status = :status,
                current_site_id = :siteId,
                closed_at = CASE WHEN :status IN ('COMPLETED','PARTIALLY_COMPLETED','CANCELLED','EXPIRED') THEN now() ELSE closed_at END,
                version = version + 1
            WHERE id = :journeyId AND tenant_id = :tenantId
            """)
            .param("status", journeyStatus)
            .param("siteId", currentSiteId)
            .param("journeyId", journeyId)
            .param("tenantId", tenantId)
            .update();
    }

    @Transactional
    public void insertRemark(long tenantId, long journeyId, long servicePointId, String operatorId, String text) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO token_remarks (tenant_id, journey_id, service_point_id, operator_id, remark_text)
            VALUES (:tenantId, :journeyId, :spId, :operatorId, :text)
            """)
            .param("tenantId", tenantId)
            .param("journeyId", journeyId)
            .param("spId", servicePointId)
            .param("operatorId", operatorId)
            .param("text", text)
            .update();
    }

    @Transactional
    public void upsertGlobalTokenPolicy(
        long tenantId, long siteId, boolean enabled, String uniquenessScope,
        String tokenPrefix, boolean allowParallelQueues, boolean allowMixedMode, String actorId
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO global_token_policies (
                tenant_id, site_id, enabled, uniqueness_scope, token_prefix,
                allow_parallel_queues, allow_mixed_mode, updated_by
            ) VALUES (
                :tenantId, :siteId, :enabled, :scope, :prefix, :parallel, :mixed, :actorId
            )
            ON CONFLICT (tenant_id, site_id) DO UPDATE SET
                enabled = EXCLUDED.enabled,
                uniqueness_scope = EXCLUDED.uniqueness_scope,
                token_prefix = EXCLUDED.token_prefix,
                allow_parallel_queues = EXCLUDED.allow_parallel_queues,
                allow_mixed_mode = EXCLUDED.allow_mixed_mode,
                updated_by = EXCLUDED.updated_by,
                updated_at = now(),
                version = global_token_policies.version + 1
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("enabled", enabled)
            .param("scope", uniquenessScope)
            .param("prefix", tokenPrefix)
            .param("parallel", allowParallelQueues)
            .param("mixed", allowMixedMode)
            .param("actorId", actorId == null ? "system" : actorId)
            .update();
    }

    @Transactional
    public void insertScheduledPolicyChange(
        long tenantId, long siteId, String targetPolicyJson, Instant effectiveAtUtc, String requestedBy, String reason
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO scheduled_policy_changes (
                tenant_id, site_id, policy_type, target_payload, effective_at, status, requested_by, reason
            ) VALUES (
                :tenantId, :siteId, 'GLOBAL_TOKEN_MODE', CAST(:payload AS jsonb), :effectiveAt, 'SCHEDULED', :requestedBy, :reason
            )
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("payload", targetPolicyJson)
            .param("effectiveAt", Timestamp.from(effectiveAtUtc))
            .param("requestedBy", requestedBy == null ? "system" : requestedBy)
            .param("reason", reason == null ? "" : reason)
            .update();
    }

    public record JourneyRow(
        long id,
        UUID publicId,
        long tenantId,
        long originSiteId,
        long currentSiteId,
        LocalDate businessDate,
        String tokenNumber,
        String numberScope,
        boolean roaming,
        String externalRef,
        String preferredLanguage,
        String journeyStatus,
        Instant issuedAt
    ) {}

    public record StageRow(
        long id,
        UUID publicId,
        long journeyId,
        int sequenceOrder,
        long siteId,
        Long zoneId,
        long serviceId,
        String serviceCode,
        String enqueueSource,
        Long assignedServicePointId,
        Long returnToServicePointId,
        int priorityScore,
        String stageStatus,
        int recallCount,
        Instant enqueuedAt,
        Instant calledAt,
        Instant servingStartedAt,
        Instant completedAt
    ) {}

    public record RemarkRow(
        long id,
        long servicePointId,
        String operatorId,
        String text,
        Instant createdAt
    ) {}

    public record GlobalPolicyRow(
        boolean enabled,
        String uniquenessScope,
        String tokenPrefix,
        boolean allowParallelQueues,
        boolean allowMixedMode
    ) {}

    @Transactional(readOnly = true)
    public Optional<JourneyRow> findJourneyByPublicId(long tenantId, UUID publicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, origin_site_id, current_site_id, business_date,
                   token_number, number_scope, is_roaming, external_ref, preferred_language,
                   journey_status, issued_at
            FROM token_journeys
            WHERE tenant_id = :tenantId AND public_id = :publicId
            ORDER BY issued_at DESC
            LIMIT 1
            """)
            .param("tenantId", tenantId)
            .param("publicId", publicId)
            .query((rs, n) -> mapJourneyRow(rs))
            .optional();
    }

    @Transactional(readOnly = true)
    public Optional<JourneyRow> findJourneyById(long tenantId, long journeyId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, origin_site_id, current_site_id, business_date,
                   token_number, number_scope, is_roaming, external_ref, preferred_language,
                   journey_status, issued_at
            FROM token_journeys
            WHERE tenant_id = :tenantId AND id = :id
            ORDER BY issued_at DESC
            LIMIT 1
            """)
            .param("tenantId", tenantId)
            .param("id", journeyId)
            .query((rs, n) -> mapJourneyRow(rs))
            .optional();
    }

    @Transactional(readOnly = true)
    public Optional<JourneyRow> findJourneyByTokenNumber(long tenantId, String tokenNumber) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, origin_site_id, current_site_id, business_date,
                   token_number, number_scope, is_roaming, external_ref, preferred_language,
                   journey_status, issued_at
            FROM token_journeys
            WHERE tenant_id = :tenantId AND LOWER(token_number) = LOWER(:tokenNumber)
            ORDER BY issued_at DESC
            LIMIT 1
            """)
            .param("tenantId", tenantId)
            .param("tokenNumber", tokenNumber)
            .query((rs, n) -> mapJourneyRow(rs))
            .optional();
    }

    @Transactional(readOnly = true)
    public List<StageRow> findStagesByJourneyId(long tenantId, long journeyId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT s.id, s.public_id, s.journey_id, s.sequence_order, s.site_id, s.zone_id,
                   s.service_id, COALESCE(svc.code, '') AS service_code, s.enqueue_source,
                   s.assigned_service_point_id, s.return_to_service_point_id, s.priority_score,
                   s.stage_status, s.recall_count, s.enqueued_at, s.called_at,
                   s.serving_started_at, s.completed_at
            FROM token_stages s
            LEFT JOIN services svc ON svc.id = s.service_id AND svc.tenant_id = s.tenant_id
            WHERE s.tenant_id = :tenantId AND s.journey_id = :journeyId
            ORDER BY s.sequence_order ASC
            """)
            .param("tenantId", tenantId)
            .param("journeyId", journeyId)
            .query((rs, n) -> mapStageRow(rs))
            .list();
    }

    @Transactional(readOnly = true)
    public Optional<Long> findJourneyIdByStagePublicId(long tenantId, UUID stagePublicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT journey_id FROM token_stages
            WHERE tenant_id = :tenantId AND public_id = :publicId
            ORDER BY enqueued_at DESC
            LIMIT 1
            """)
            .param("tenantId", tenantId)
            .param("publicId", stagePublicId)
            .query(Long.class)
            .optional();
    }

    @Transactional(readOnly = true)
    public Optional<Long> findJourneyIdByStageId(long tenantId, long stageId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT journey_id FROM token_stages
            WHERE tenant_id = :tenantId AND id = :id
            ORDER BY enqueued_at DESC
            LIMIT 1
            """)
            .param("tenantId", tenantId)
            .param("id", stageId)
            .query(Long.class)
            .optional();
    }

    @Transactional(readOnly = true)
    public List<RemarkRow> findRemarksByJourneyId(long tenantId, long journeyId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, service_point_id, operator_id, remark_text, created_at
            FROM token_remarks
            WHERE tenant_id = :tenantId AND journey_id = :journeyId
            ORDER BY id ASC
            """)
            .param("tenantId", tenantId)
            .param("journeyId", journeyId)
            .query((rs, n) -> new RemarkRow(
                rs.getLong("id"),
                rs.getLong("service_point_id"),
                rs.getString("operator_id"),
                rs.getString("remark_text"),
                rs.getTimestamp("created_at").toInstant()
            ))
            .list();
    }

    @Transactional(readOnly = true)
    public Optional<GlobalPolicyRow> findGlobalTokenPolicy(long tenantId, long siteId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT enabled, uniqueness_scope, token_prefix, allow_parallel_queues, allow_mixed_mode
            FROM global_token_policies
            WHERE tenant_id = :tenantId AND site_id = :siteId
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .query((rs, n) -> new GlobalPolicyRow(
                rs.getBoolean("enabled"),
                rs.getString("uniqueness_scope"),
                rs.getString("token_prefix"),
                rs.getBoolean("allow_parallel_queues"),
                rs.getBoolean("allow_mixed_mode")
            ))
            .optional();
    }

    @Transactional(readOnly = true)
    public long countActiveJourneysForSite(long tenantId, long siteId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        Long cnt = jdbcClient.sql("""
            SELECT COUNT(*) FROM token_journeys
            WHERE tenant_id = :tenantId
              AND current_site_id = :siteId
              AND journey_status NOT IN ('COMPLETED', 'CANCELLED', 'EXPIRED')
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .query(Long.class)
            .single();
        return cnt != null ? cnt : 0L;
    }

    private static JourneyRow mapJourneyRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new JourneyRow(
            rs.getLong("id"),
            rs.getObject("public_id", UUID.class),
            rs.getLong("tenant_id"),
            rs.getLong("origin_site_id"),
            rs.getLong("current_site_id"),
            rs.getDate("business_date").toLocalDate(),
            rs.getString("token_number"),
            rs.getString("number_scope"),
            rs.getBoolean("is_roaming"),
            rs.getString("external_ref"),
            rs.getString("preferred_language"),
            rs.getString("journey_status"),
            rs.getTimestamp("issued_at").toInstant()
        );
    }

    private static StageRow mapStageRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp called = rs.getTimestamp("called_at");
        Timestamp serving = rs.getTimestamp("serving_started_at");
        Timestamp completed = rs.getTimestamp("completed_at");
        return new StageRow(
            rs.getLong("id"),
            rs.getObject("public_id", UUID.class),
            rs.getLong("journey_id"),
            rs.getInt("sequence_order"),
            rs.getLong("site_id"),
            rs.getObject("zone_id", Long.class),
            rs.getLong("service_id"),
            rs.getString("service_code"),
            rs.getString("enqueue_source"),
            rs.getObject("assigned_service_point_id", Long.class),
            rs.getObject("return_to_service_point_id", Long.class),
            rs.getInt("priority_score"),
            rs.getString("stage_status"),
            rs.getInt("recall_count"),
            rs.getTimestamp("enqueued_at").toInstant(),
            called != null ? called.toInstant() : null,
            serving != null ? serving.toInstant() : null,
            completed != null ? completed.toInstant() : null
        );
    }
}
