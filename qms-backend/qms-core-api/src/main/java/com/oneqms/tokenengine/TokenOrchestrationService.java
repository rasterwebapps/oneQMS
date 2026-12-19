package com.oneqms.tokenengine;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.routingpolicy.domain.PriorityScoringEngine;
import com.oneqms.routingpolicy.domain.PriorityScoringEngine.ScoringWeights;
import com.oneqms.routingpolicy.domain.PriorityScoringEngine.StageFactors;
import com.oneqms.shared.BusinessDateResolver;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.ConfigModels.ServicePointStatus;
import com.oneqms.tenantconfig.ConfigModels.ServicePointView;
import com.oneqms.tenantconfig.ConfigModels.ServiceView;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.tokenengine.TokenModels.FloorCounterStatusView;
import com.oneqms.tokenengine.TokenModels.GlobalLookupSummary;
import com.oneqms.tokenengine.TokenModels.GlobalTokenPolicy;
import com.oneqms.tokenengine.TokenModels.NumberScope;
import com.oneqms.tokenengine.TokenModels.OutboxEventRecord;
import com.oneqms.tokenengine.TokenModels.PrintPayload;
import com.oneqms.tokenengine.TokenModels.TokenJourneyView;
import com.oneqms.tokenengine.TokenModels.TokenRemarkView;
import com.oneqms.tokenengine.TokenModels.TokenStageView;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.GuardRequest;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.GuardResult;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.ToggleDecision;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.ToggleExecutionMode;
import com.oneqms.tokenengine.domain.JourneyStatus;
import com.oneqms.tokenengine.domain.StageStatus;
import com.oneqms.tokenengine.domain.TokenStateMachine;
import com.oneqms.tokenengine.internal.PostgresQueueSqlRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Core Queue & Token Orchestration Engine (Phase 1B):
 * Atomic numbering, Idempotency-Key deduplication, Two-Level Journey/Stage FSM,
 * Atomic Call-Next with Cross-Area Concurrency Guard, Forward-Back with origin-closed fallback,
 * Global Token Mid-Day Change Guard, Headless Host proxy calling, and Transactional Outbox emission.
 */
@Service
public class TokenOrchestrationService {

    private static final int FORWARD_BACK_PRIORITY_BOOST = 400;

    private final TenantConfigService configService;
    private final AuditLedgerService auditLedger;
    private final PostgresQueueSqlRepository postgresRepository;
    private final PriorityScoringEngine scoringEngine = new PriorityScoringEngine();
    private final GlobalTokenGuardService globalTokenGuard = new GlobalTokenGuardService();

    private final AtomicLong idSeq = new AtomicLong(1);
    private final ReentrantLock queueLock = new ReentrantLock(true);

    private final Map<String, AtomicLong> atomicCounters = new ConcurrentHashMap<>();
    private final Map<String, UUID> idempotencyIndex = new ConcurrentHashMap<>();
    private final Map<UUID, MutableJourney> journeysByPublicId = new ConcurrentHashMap<>();
    private final Map<Long, MutableJourney> journeysById = new ConcurrentHashMap<>();
    private final Map<UUID, MutableStage> stagesByPublicId = new ConcurrentHashMap<>();
    private final Map<String, GlobalTokenPolicy> globalPolicies = new ConcurrentHashMap<>();
    private final List<OutboxEventRecord> outboxEvents = new CopyOnWriteArrayList<>();

    public TokenOrchestrationService(TenantConfigService configService, AuditLedgerService auditLedger) {
        this(configService, auditLedger, null);
    }

    @Autowired
    public TokenOrchestrationService(
        TenantConfigService configService,
        AuditLedgerService auditLedger,
        @Autowired(required = false) PostgresQueueSqlRepository postgresRepository
    ) {
        this.configService = configService;
        this.auditLedger = auditLedger;
        this.postgresRepository = postgresRepository;
    }

    public record IssueTokenCommand(
        long tenantId,
        UUID sitePublicId,
        List<UUID> servicePublicIds,
        int categoryWeight,
        boolean checkedInAppointment,
        boolean emergency,
        String preferredLanguage,
        String sourceChannel,
        String externalRef,
        NumberScope requestedNumberScope,
        boolean requestedRoaming,
        String idempotencyKey,
        boolean includeRenderedHtml,
        String actorId,
        String clientId,
        String traceId
    ) {}

    @Transactional
    public TokenJourneyView issueToken(IssueTokenCommand cmd) {
        if (cmd.idempotencyKey() != null && !cmd.idempotencyKey().isBlank()) {
            String idemKey = cmd.tenantId() + ":" + cmd.idempotencyKey();
            UUID existingPublicId = idempotencyIndex.get(idemKey);
            if (existingPublicId != null) {
                return toView(journeysByPublicId.get(existingPublicId), cmd.includeRenderedHtml());
            }
        }

        SiteView site = configService.requireSite(cmd.tenantId(), cmd.sitePublicId());
        if (cmd.servicePublicIds() == null || cmd.servicePublicIds().isEmpty()) {
            throw QmsException.badRequest("SERVICES_REQUIRED", "At least one service must be selected");
        }
        List<ServiceView> resolvedServices = cmd.servicePublicIds().stream()
            .map(svcId -> configService.requireActiveService(cmd.tenantId(), site.id(), svcId))
            .toList();

        GlobalTokenPolicy globalPolicy = getGlobalTokenPolicy(cmd.tenantId(), site.id());
        boolean useGlobal = cmd.requestedNumberScope() == NumberScope.GLOBAL || (cmd.requestedNumberScope() == null && globalPolicy.enabled());
        if (cmd.requestedNumberScope() == NumberScope.GLOBAL && !globalPolicy.enabled()) {
            throw QmsException.conflict("GLOBAL_TOKEN_DISABLED", "Global Token Mode is currently disabled for this site (AC-19)");
        }
        boolean roaming = useGlobal || cmd.requestedRoaming();
        NumberScope effectiveScope = useGlobal ? NumberScope.GLOBAL : NumberScope.SITE;

        Instant now = Instant.now();
        LocalDate businessDate = BusinessDateResolver.resolveBusinessDate(
            now, ZoneId.of(site.ianaTimezone()), site.businessDayRolloverTime()
        );

        queueLock.lock();
        try {
            // Double-check idempotency inside lock to guarantee zero duplicates under concurrent retries (AC-02)
            if (cmd.idempotencyKey() != null && !cmd.idempotencyKey().isBlank()) {
                String idemKey = cmd.tenantId() + ":" + cmd.idempotencyKey();
                UUID existingPublicId = idempotencyIndex.get(idemKey);
                if (existingPublicId != null) {
                    return toView(journeysByPublicId.get(existingPublicId), cmd.includeRenderedHtml());
                }
            }

            ServiceView firstService = resolvedServices.getFirst();
            String scopeRef = effectiveScope == NumberScope.GLOBAL
                ? (globalPolicy.uniquenessScope() == NumberScope.SITE ? "SITE:" + site.id() : "TENANT:" + cmd.tenantId())
                : "SITE:" + site.id() + ":SVC:" + firstService.id();
            String counterKey = cmd.tenantId() + "|" + effectiveScope + "|" + scopeRef + "|" + businessDate;
            long nextVal = postgresRepository != null
                ? postgresRepository.nextAtomicSequence(cmd.tenantId(), effectiveScope.name(), scopeRef, businessDate.toString())
                : atomicCounters.computeIfAbsent(counterKey, k -> new AtomicLong(0)).incrementAndGet();

            String prefix = effectiveScope == NumberScope.GLOBAL ? globalPolicy.tokenPrefix() : firstService.tokenPrefix();
            String tokenNumber = effectiveScope == NumberScope.GLOBAL
                ? String.format("%s-%04d", prefix, nextVal)
                : String.format("%s-%03d", prefix, nextVal);

            String lang = (cmd.preferredLanguage() == null || cmd.preferredLanguage().isBlank()) ? "en" : cmd.preferredLanguage();
            int initialPriority = scoringEngine.calculateEffectiveScore(
                new StageFactors(cmd.categoryWeight(), 0, cmd.emergency(), cmd.checkedInAppointment(), 0),
                ScoringWeights.balancedDefaults()
            );

            UUID journeyPublicId = UUID.randomUUID();
            long journeyId = postgresRepository != null
                ? postgresRepository.insertJourney(
                    cmd.tenantId(), journeyPublicId, site.id(), businessDate, tokenNumber,
                    effectiveScope.name(), roaming, cmd.sourceChannel(), cmd.externalRef(), lang,
                    JourneyStatus.OPEN.name(), now
                )
                : idSeq.getAndIncrement();
            MutableJourney journey = new MutableJourney(
                journeyId, journeyPublicId, cmd.tenantId(), site.id(), site.id(),
                businessDate, tokenNumber, effectiveScope, roaming, cmd.externalRef(), lang, now
            );

            for (int i = 0; i < resolvedServices.size(); i++) {
                ServiceView svc = resolvedServices.get(i);
                StageStatus initialStatus = (i == 0) ? StageStatus.WAITING : StageStatus.CREATED;
                UUID stagePublicId = UUID.randomUUID();
                long stageId = postgresRepository != null
                    ? postgresRepository.insertStage(
                        cmd.tenantId(), stagePublicId, journeyId, now, i + 1,
                        site.id(), svc.id(), "INITIAL_ISSUE", initialPriority, initialStatus.name(), now
                    )
                    : idSeq.getAndIncrement();
                MutableStage stage = new MutableStage(
                    stageId, stagePublicId, journeyId, i + 1,
                    site.id(), null, svc.id(), svc.code(), "INITIAL_ISSUE",
                    null, null, initialPriority, initialStatus, now
                );
                journey.stages.add(stage);
                stagesByPublicId.put(stage.publicId, stage);
            }
            if (postgresRepository != null) {
                postgresRepository.insertTokenEvent(
                    cmd.tenantId(), journeyId, journey.stages.getFirst().id, "TOKEN_ISSUED",
                    null, StageStatus.WAITING.name(), cmd.actorId(), cmd.clientId(), null, null, cmd.traceId()
                );
            }

            journey.journeyStatus = TokenStateMachine.deriveJourneyStatus(
                journey.stages.stream().map(s -> s.status).toList(), journey.roaming, false
            );

            journeysByPublicId.put(journeyPublicId, journey);
            journeysById.put(journeyId, journey);

            if (cmd.idempotencyKey() != null && !cmd.idempotencyKey().isBlank()) {
                idempotencyIndex.put(cmd.tenantId() + ":" + cmd.idempotencyKey(), journeyPublicId);
            }

            emitOutbox(cmd.tenantId(), "TOKEN_JOURNEY", journeyId, "TOKEN_ISSUED",
                "tenant:" + cmd.tenantId() + ":site:" + site.id() + ":queues",
                Map.of("tokenNumber", tokenNumber, "numberScope", effectiveScope.name(), "roaming", roaming)
            );
            return toView(journey, cmd.includeRenderedHtml());
        } finally {
            queueLock.unlock();
        }
    }

    /**
     * Atomic Call-Next reservation (AC-04) with optional single-click Complete & Call Next (FR-OPR-002),
     * Paused/Offline counter exclusion (AC-08), Cross-Area Concurrency Guard (FR-GLB-006),
     * Headless Host Proxy attribution (GAP-02), and Synced Single-Call Language Override (GAP-01).
     */
    @Transactional
    public Optional<TokenStageView> callNext(
        long tenantId,
        UUID servicePointPublicId,
        boolean completeCurrent,
        String overrideLanguage,
        String actorId,
        String actedByExternalUser,
        String traceId
    ) {
        ServicePointView sp = configService.requireServicePoint(tenantId, servicePointPublicId);
        if (sp.status() == ServicePointStatus.PAUSED || sp.status() == ServicePointStatus.OFFLINE) {
            throw QmsException.conflict(
                "SERVICE_POINT_UNAVAILABLE",
                "Paused or offline service point cannot claim tokens (AC-08)"
            );
        }

        queueLock.lock();
        try {
            if (completeCurrent) {
                stagesByPublicId.values().stream()
                    .filter(s -> s.assignedServicePointId != null
                        && s.assignedServicePointId == sp.id()
                        && (s.status == StageStatus.SERVING || s.status == StageStatus.CALLED))
                    .findFirst()
                    .ifPresent(active -> {
                        if (active.status == StageStatus.CALLED) {
                            active.status = StageStatus.SERVING;
                            active.servingStartedAt = Instant.now();
                        }
                        completeStageInternal(tenantId, active, actorId, actedByExternalUser, traceId);
                    });
            }

            Optional<MutableStage> candidate = Optional.empty();
            if (postgresRepository != null && !sp.mappedServiceIds().isEmpty()) {
                // AC-04: Atomic multi-node reservation via PostgreSQL FOR UPDATE SKIP LOCKED
                Optional<Long> lockedStageId = postgresRepository.claimNextEligibleStageId(
                    tenantId, sp.siteId(), List.copyOf(sp.mappedServiceIds())
                );
                if (lockedStageId.isPresent()) {
                    long targetId = lockedStageId.get();
                    candidate = stagesByPublicId.values().stream()
                        .filter(s -> s.id == targetId)
                        .findFirst();
                    if (candidate.isEmpty()) {
                        Optional<Long> journeyId = postgresRepository.findJourneyIdByStageId(tenantId, targetId);
                        if (journeyId.isPresent()) {
                            Optional<PostgresQueueSqlRepository.JourneyRow> row =
                                postgresRepository.findJourneyById(tenantId, journeyId.get());
                            if (row.isPresent()) {
                                MutableJourney hydrated = hydrateJourneyFromDb(tenantId, row.get());
                                candidate = hydrated.stages.stream()
                                    .filter(s -> s.id == targetId)
                                    .findFirst();
                            }
                        }
                    }
                }
            }
            if (candidate.isEmpty()) {
                candidate = stagesByPublicId.values().stream()
                    .filter(s -> {
                        MutableJourney j = journeysById.get(s.journeyId);
                        if (j == null || j.tenantId != tenantId) {
                            return false;
                        }
                        if (s.siteId != sp.siteId() || s.status != StageStatus.WAITING) {
                            return false;
                        }
                        if (!sp.mappedServiceIds().contains(s.serviceId)) {
                            return false;
                        }
                        if (s.assignedServicePointId != null && s.assignedServicePointId != sp.id()) {
                            return false;
                        }
                        // Cross-Area Concurrency Guard (FR-GLB-006): defer if journey is CALLED/SERVING elsewhere
                        boolean busyElsewhere = j.stages.stream().anyMatch(other ->
                            other.id != s.id && (other.status == StageStatus.CALLED || other.status == StageStatus.SERVING)
                        );
                        return !busyElsewhere;
                    })
                    .sorted(Comparator.comparingInt((MutableStage s) -> s.priorityScore).reversed()
                        .thenComparing(s -> s.enqueuedAt))
                    .findFirst();
            }

            if (candidate.isEmpty()) {
                return Optional.empty();
            }

            MutableStage claimed = candidate.get();
            TokenStateMachine.assertValidStageTransition(claimed.status, StageStatus.CALLED);
            claimed.status = StageStatus.CALLED;
            claimed.assignedServicePointId = sp.id();
            claimed.calledAt = Instant.now();

            MutableJourney journey = journeysById.get(claimed.journeyId);
            reconcileJourney(journey);
            if (postgresRepository != null) {
                postgresRepository.updateStageStatus(tenantId, claimed.id, StageStatus.CALLED.name(), sp.id());
                postgresRepository.updateJourneyStatus(tenantId, journey.id, journey.journeyStatus.name(), journey.currentSiteId);
                postgresRepository.insertTokenEvent(
                    tenantId, journey.id, claimed.id, "TOKEN_CALLED",
                    StageStatus.WAITING.name(), StageStatus.CALLED.name(),
                    actorId, null, actedByExternalUser, sp.id(), traceId
                );
            }

            emitOutbox(tenantId, "TOKEN_STAGE", claimed.id, "TOKEN_CALLED",
                "tenant:" + tenantId + ":site:" + sp.siteId() + ":display",
                Map.of(
                    "tokenNumber", journey.tokenNumber,
                    "servicePointCode", sp.code(),
                    "overrideLanguage", overrideLanguage != null ? overrideLanguage : "",
                    "actedBy", actedByExternalUser != null ? actedByExternalUser : actorId
                )
            );
            return Optional.of(toStageView(claimed));
        } finally {
            queueLock.unlock();
        }
    }

    @Transactional
    public TokenStageView startServing(long tenantId, UUID stagePublicId) {
        queueLock.lock();
        try {
            MutableStage stage = requireStage(tenantId, stagePublicId);
            StageStatus prev = stage.status;
            TokenStateMachine.assertValidStageTransition(stage.status, StageStatus.SERVING);
            stage.status = StageStatus.SERVING;
            stage.servingStartedAt = Instant.now();
            MutableJourney journey = journeysById.get(stage.journeyId);
            reconcileJourney(journey);
            if (postgresRepository != null) {
                postgresRepository.updateStageStatus(tenantId, stage.id, StageStatus.SERVING.name(), stage.assignedServicePointId);
                postgresRepository.updateJourneyStatus(tenantId, journey.id, journey.journeyStatus.name(), journey.currentSiteId);
                postgresRepository.insertTokenEvent(
                    tenantId, journey.id, stage.id, "STAGE_SERVING", prev.name(), StageStatus.SERVING.name(),
                    "operator", null, null, stage.assignedServicePointId, "start"
                );
            }
            return toStageView(stage);
        } finally {
            queueLock.unlock();
        }
    }

    @Transactional
    public TokenStageView recallStage(long tenantId, UUID stagePublicId, String overrideLanguage, String actorId, String actedBy, String traceId) {
        queueLock.lock();
        try {
            MutableStage stage = requireStage(tenantId, stagePublicId);
            if (stage.status != StageStatus.CALLED) {
                throw QmsException.conflict("INVALID_STATE_TRANSITION", "Only CALLED stages can be recalled");
            }
            stage.recallCount++;
            stage.calledAt = Instant.now();
            MutableJourney journey = journeysById.get(stage.journeyId);
            if (postgresRepository != null) {
                postgresRepository.updateStageStatus(tenantId, stage.id, StageStatus.CALLED.name(), stage.assignedServicePointId);
                postgresRepository.insertTokenEvent(
                    tenantId, journey.id, stage.id, "TOKEN_RECALLED", StageStatus.CALLED.name(), StageStatus.CALLED.name(),
                    actorId, null, actedBy, stage.assignedServicePointId, traceId
                );
            }
            emitOutbox(tenantId, "TOKEN_STAGE", stage.id, "TOKEN_CALLED",
                "tenant:" + tenantId + ":site:" + stage.siteId + ":display",
                Map.of(
                    "tokenNumber", journey.tokenNumber,
                    "servicePointCode", stage.serviceCode,
                    "overrideLanguage", overrideLanguage != null ? overrideLanguage : "",
                    "recallCount", stage.recallCount,
                    "actedBy", actedBy != null ? actedBy : actorId
                )
            );
            return toStageView(stage);
        } finally {
            queueLock.unlock();
        }
    }

    @Transactional
    public TokenStageView holdStage(long tenantId, UUID stagePublicId, String actorId, String traceId) {
        queueLock.lock();
        try {
            MutableStage stage = requireStage(tenantId, stagePublicId);
            StageStatus prev = stage.status;
            TokenStateMachine.assertValidStageTransition(stage.status, StageStatus.ON_HOLD);
            stage.status = StageStatus.ON_HOLD;
            MutableJourney journey = journeysById.get(stage.journeyId);
            reconcileJourney(journey);
            if (postgresRepository != null) {
                postgresRepository.updateStageStatus(tenantId, stage.id, StageStatus.ON_HOLD.name(), stage.assignedServicePointId);
                postgresRepository.updateJourneyStatus(tenantId, journey.id, journey.journeyStatus.name(), journey.currentSiteId);
                postgresRepository.insertTokenEvent(
                    tenantId, journey.id, stage.id, "STAGE_HELD", prev.name(), StageStatus.ON_HOLD.name(),
                    actorId, null, null, stage.assignedServicePointId, traceId
                );
            }
            return toStageView(stage);
        } finally {
            queueLock.unlock();
        }
    }

    @Transactional
    public TokenStageView markNoShowStage(long tenantId, UUID stagePublicId, String actorId, String traceId) {
        queueLock.lock();
        try {
            MutableStage stage = requireStage(tenantId, stagePublicId);
            StageStatus prev = stage.status;
            if (stage.status == StageStatus.CALLED) {
                TokenStateMachine.assertValidStageTransition(stage.status, StageStatus.SKIPPED);
                stage.status = StageStatus.SKIPPED;
            }
            TokenStateMachine.assertValidStageTransition(stage.status, StageStatus.NO_SHOW);
            stage.status = StageStatus.NO_SHOW;
            stage.completedAt = Instant.now();
            MutableJourney journey = journeysById.get(stage.journeyId);
            reconcileJourney(journey);
            if (postgresRepository != null) {
                postgresRepository.updateStageStatus(tenantId, stage.id, StageStatus.NO_SHOW.name(), stage.assignedServicePointId);
                postgresRepository.updateJourneyStatus(tenantId, journey.id, journey.journeyStatus.name(), journey.currentSiteId);
                postgresRepository.insertTokenEvent(
                    tenantId, journey.id, stage.id, "STAGE_NO_SHOW", prev.name(), StageStatus.NO_SHOW.name(),
                    actorId, null, null, stage.assignedServicePointId, traceId
                );
            }
            emitOutbox(tenantId, "TOKEN_STAGE", stage.id, "TOKEN_UPDATED",
                "tenant:" + tenantId + ":site:" + stage.siteId + ":display",
                Map.of("tokenNumber", journey.tokenNumber, "stageStatus", StageStatus.NO_SHOW.name())
            );
            return toStageView(stage);
        } finally {
            queueLock.unlock();
        }
    }

    public TokenJourneyView completeStage(
        long tenantId, UUID stagePublicId, String actorId, String actedByExternalUser, String traceId
    ) {
        queueLock.lock();
        try {
            MutableStage stage = requireStage(tenantId, stagePublicId);
            return completeStageInternal(tenantId, stage, actorId, actedByExternalUser, traceId);
        } finally {
            queueLock.unlock();
        }
    }

    private TokenJourneyView completeStageInternal(
        long tenantId, MutableStage stage, String actorId, String actedByExternalUser, String traceId
    ) {
        TokenStateMachine.assertValidStageTransition(stage.status, StageStatus.COMPLETED);
        stage.status = StageStatus.COMPLETED;
        stage.completedAt = Instant.now();

        MutableJourney journey = journeysById.get(stage.journeyId);

        // 1. Forward-Back priority return (FR-QE-005, DEC-08, AC-07)
        if (stage.returnToServicePointId != null) {
            Long originSpId = stage.returnToServicePointId;
            MutableStage previousOriginStage = journey.stages.stream()
                .filter(s -> s.status == StageStatus.FORWARDED)
                .reduce((first, second) -> second)
                .orElse(null);

            long returnServiceId = previousOriginStage != null ? previousOriginStage.serviceId : stage.serviceId;
            ServiceView returnSvc = configService.findServiceById(tenantId, returnServiceId);
            List<ServicePointView> activeServiceCounters =
                configService.listActiveServicePointsForService(tenantId, stage.siteId, returnServiceId);

            boolean originIsActive = activeServiceCounters.stream().anyMatch(sp -> sp.id() == originSpId);
            Long targetSpId = originIsActive ? originSpId : null; // null = pooled fallback to any active counter of same service (DEC-08)

            if (!originIsActive && activeServiceCounters.isEmpty()) {
                emitOutbox(tenantId, "TOKEN_JOURNEY", journey.id, "MANAGER_ALERT_FORWARD_BACK_NO_ACTIVE_COUNTER",
                    "tenant:" + tenantId + ":site:" + stage.siteId + ":manager",
                    Map.of("tokenNumber", journey.tokenNumber, "returnServiceCode", returnSvc.code())
                );
            }

            MutableStage returnStage = new MutableStage(
                idSeq.getAndIncrement(), UUID.randomUUID(), journey.id, journey.stages.size() + 1,
                stage.siteId, stage.zoneId, returnSvc.id(), returnSvc.code(), "FORWARD_BACK_RETURN",
                targetSpId, null, stage.priorityScore + FORWARD_BACK_PRIORITY_BOOST, StageStatus.WAITING, Instant.now()
            );
            journey.stages.add(returnStage);
            stagesByPublicId.put(returnStage.publicId, returnStage);
        } else {
            // 2. Multi-Service sequential auto-advance (AC-06)
            journey.stages.stream()
                .filter(s -> s.status == StageStatus.CREATED)
                .min(Comparator.comparingInt(s -> s.sequenceOrder))
                .ifPresent(next -> {
                    TokenStateMachine.assertValidStageTransition(next.status, StageStatus.WAITING);
                    next.status = StageStatus.WAITING;
                    next.enqueuedAt = Instant.now();
                });
        }

        reconcileJourney(journey);
        if (postgresRepository != null) {
            postgresRepository.updateStageStatus(tenantId, stage.id, StageStatus.COMPLETED.name(), stage.assignedServicePointId);
            postgresRepository.updateJourneyStatus(tenantId, journey.id, journey.journeyStatus.name(), journey.currentSiteId);
            postgresRepository.insertTokenEvent(
                tenantId, journey.id, stage.id, "STAGE_COMPLETED", StageStatus.SERVING.name(), StageStatus.COMPLETED.name(),
                actorId, null, actedByExternalUser, stage.assignedServicePointId, traceId
            );
        }
        emitOutbox(tenantId, "TOKEN_STAGE", stage.id, "STAGE_COMPLETED",
            "tenant:" + tenantId + ":site:" + stage.siteId + ":queues",
            Map.of(
                "tokenNumber", journey.tokenNumber,
                "journeyStatus", journey.journeyStatus.name(),
                "actedBy", actedByExternalUser != null ? actedByExternalUser : actorId
            )
        );
        return toView(journey, false);
    }

    @Transactional
    public TokenStageView skipStage(long tenantId, UUID stagePublicId) {
        queueLock.lock();
        try {
            MutableStage stage = requireStage(tenantId, stagePublicId);
            StageStatus prev = stage.status;
            TokenStateMachine.assertValidStageTransition(stage.status, StageStatus.SKIPPED);
            stage.status = StageStatus.SKIPPED;
            MutableJourney journey = journeysById.get(stage.journeyId);
            reconcileJourney(journey);
            if (postgresRepository != null) {
                postgresRepository.updateStageStatus(tenantId, stage.id, StageStatus.SKIPPED.name(), stage.assignedServicePointId);
                postgresRepository.updateJourneyStatus(tenantId, journey.id, journey.journeyStatus.name(), journey.currentSiteId);
                postgresRepository.insertTokenEvent(
                    tenantId, journey.id, stage.id, "STAGE_SKIPPED", prev.name(), StageStatus.SKIPPED.name(),
                    "operator", null, null, stage.assignedServicePointId, "skip"
                );
            }
            return toStageView(stage);
        } finally {
            queueLock.unlock();
        }
    }

    @Transactional
    public TokenStageView reinstateSkippedStage(long tenantId, UUID stagePublicId) {
        queueLock.lock();
        try {
            MutableStage stage = requireStage(tenantId, stagePublicId);
            StageStatus prev = stage.status;
            TokenStateMachine.assertValidStageTransition(stage.status, StageStatus.WAITING);
            stage.status = StageStatus.WAITING;
            stage.assignedServicePointId = null;
            stage.enqueuedAt = Instant.now();
            MutableJourney journey = journeysById.get(stage.journeyId);
            reconcileJourney(journey);
            if (postgresRepository != null) {
                postgresRepository.updateStageStatus(tenantId, stage.id, StageStatus.WAITING.name(), null);
                postgresRepository.updateJourneyStatus(tenantId, journey.id, journey.journeyStatus.name(), journey.currentSiteId);
                postgresRepository.insertTokenEvent(
                    tenantId, journey.id, stage.id, "STAGE_REINSTATED", prev.name(), StageStatus.WAITING.name(),
                    "operator", null, null, null, "reinstate"
                );
            }
            return toStageView(stage);
        } finally {
            queueLock.unlock();
        }
    }

    public TokenStageView forwardBackStage(long tenantId, UUID stagePublicId, UUID targetServicePublicId) {
        queueLock.lock();
        try {
            MutableStage current = requireStage(tenantId, stagePublicId);
            Long originSpId = current.assignedServicePointId;
            TokenStateMachine.assertValidStageTransition(current.status, StageStatus.FORWARDED);
            current.status = StageStatus.FORWARDED;
            current.completedAt = Instant.now();

            MutableJourney journey = journeysById.get(current.journeyId);
            ServiceView targetSvc = configService.requireActiveService(tenantId, current.siteId, targetServicePublicId);

            MutableStage forwarded = new MutableStage(
                idSeq.getAndIncrement(), UUID.randomUUID(), journey.id, journey.stages.size() + 1,
                current.siteId, current.zoneId, targetSvc.id(), targetSvc.code(), "FORWARD_BACK",
                null, originSpId, current.priorityScore, StageStatus.WAITING, Instant.now()
            );
            journey.stages.add(forwarded);
            stagesByPublicId.put(forwarded.publicId, forwarded);
            reconcileJourney(journey);
            return toStageView(forwarded);
        } finally {
            queueLock.unlock();
        }
    }

    /**
     * Cross-Area Global Token check-in / enqueue into a new area/service without creating a new token number (FR-GLB-005, AC-17).
     */
    public TokenJourneyView enqueueGlobalTokenInArea(
        long tenantId, UUID tokenPublicId, UUID targetSitePublicId, UUID targetServicePublicId, String enqueueSource
    ) {
        queueLock.lock();
        try {
            MutableJourney journey = requireJourney(tenantId, tokenPublicId);
            if (!journey.roaming) {
                throw QmsException.conflict("TOKEN_NOT_ROAMING", "Only roaming/global tokens can be reused across areas");
            }
            if (journey.journeyStatus == JourneyStatus.COMPLETED
                || journey.journeyStatus == JourneyStatus.CANCELLED
                || journey.journeyStatus == JourneyStatus.EXPIRED) {
                throw QmsException.conflict("JOURNEY_TERMINAL", "Closed or expired token cannot be re-enqueued");
            }

            SiteView targetSite = configService.requireSite(tenantId, targetSitePublicId);
            ServiceView targetSvc = configService.requireActiveService(tenantId, targetSite.id(), targetServicePublicId);
            GlobalTokenPolicy policy = getGlobalTokenPolicy(tenantId, targetSite.id());

            boolean hasActiveWaitingOrServing = journey.stages.stream().anyMatch(s ->
                s.status == StageStatus.WAITING || s.status == StageStatus.CALLED || s.status == StageStatus.SERVING
            );
            if (!policy.allowParallelQueues() && hasActiveWaitingOrServing) {
                throw QmsException.conflict(
                    "PARALLEL_QUEUE_DISALLOWED",
                    "Global token already has an active stage and allowParallelQueues=false (FR-GLB-006)"
                );
            }

            MutableStage newStage = new MutableStage(
                idSeq.getAndIncrement(), UUID.randomUUID(), journey.id, journey.stages.size() + 1,
                targetSite.id(), null, targetSvc.id(), targetSvc.code(),
                enqueueSource != null ? enqueueSource : "CROSS_AREA_CHECKIN",
                null, null, 10, StageStatus.WAITING, Instant.now()
            );
            journey.stages.add(newStage);
            journey.currentSiteId = targetSite.id();
            stagesByPublicId.put(newStage.publicId, newStage);
            reconcileJourney(journey);
            return toView(journey, false);
        } finally {
            queueLock.unlock();
        }
    }

    public TokenJourneyView closeGlobalToken(long tenantId, UUID tokenPublicId) {
        queueLock.lock();
        try {
            MutableJourney journey = requireJourney(tenantId, tokenPublicId);
            journey.explicitlyClosed = true;
            reconcileJourney(journey);
            return toView(journey, false);
        } finally {
            queueLock.unlock();
        }
    }

    public TokenRemarkView addRemark(long tenantId, UUID tokenPublicId, UUID servicePointPublicId, String operatorId, String text) {
        queueLock.lock();
        try {
            MutableJourney journey = requireJourney(tenantId, tokenPublicId);
            ServicePointView sp = configService.requireServicePoint(tenantId, servicePointPublicId);
            TokenRemarkView remark = new TokenRemarkView(
                idSeq.getAndIncrement(), sp.id(), operatorId, text, Instant.now()
            );
            journey.remarks.add(remark);
            if (postgresRepository != null) {
                postgresRepository.insertRemark(tenantId, journey.id, sp.id(), operatorId, text);
            }
            return remark;
        } finally {
            queueLock.unlock();
        }
    }

    @Transactional
    public GuardResult updateGlobalTokenPolicy(
        long tenantId,
        UUID sitePublicId,
        boolean tenantEntitled,
        String actorRole,
        boolean mfaStepUpVerified,
        GlobalTokenPolicy newPolicy,
        ToggleExecutionMode executionMode,
        boolean forceBreakGlass,
        String reason,
        String actorId,
        String traceId
    ) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        Instant now = Instant.now();
        Instant nextRollover = BusinessDateResolver.nextRolloverUtc(
            now, ZoneId.of(site.ianaTimezone()), site.businessDayRolloverTime()
        );
        long activeCount = journeysById.values().stream()
            .filter(j -> j.tenantId == tenantId
                && j.currentSiteId == site.id()
                && j.journeyStatus != JourneyStatus.COMPLETED
                && j.journeyStatus != JourneyStatus.CANCELLED
                && j.journeyStatus != JourneyStatus.EXPIRED)
            .count();
        if (postgresRepository != null) {
            activeCount = Math.max(activeCount, postgresRepository.countActiveJourneysForSite(tenantId, site.id()));
        }

        GuardResult decision = globalTokenGuard.evaluateToggle(
            new GuardRequest(tenantEntitled, actorRole, mfaStepUpVerified, activeCount,
                executionMode, forceBreakGlass, reason, nextRollover),
            now
        );

        if (decision.decision() == ToggleDecision.APPLIED_IMMEDIATELY
            || decision.decision() == ToggleDecision.APPLIED_BREAK_GLASS) {
            globalPolicies.put(tenantId + ":" + site.id(), newPolicy);
            if (postgresRepository != null) {
                postgresRepository.upsertGlobalTokenPolicy(
                    tenantId, site.id(), newPolicy.enabled(), newPolicy.uniquenessScope().name(),
                    newPolicy.tokenPrefix(), newPolicy.allowParallelQueues(), newPolicy.allowMixedMode(), actorId
                );
            }
            emitOutbox(tenantId, "SITE_POLICY", site.id(), "GLOBAL_TOKEN_POLICY_CHANGED",
                "tenant:" + tenantId + ":site:" + site.id() + ":config",
                Map.of("enabled", newPolicy.enabled(), "scope", newPolicy.uniquenessScope().name())
            );
        } else if (decision.decision() == ToggleDecision.SCHEDULED_FOR_NEXT_ROLLOVER && postgresRepository != null) {
            postgresRepository.insertScheduledPolicyChange(
                tenantId, site.id(),
                serializePayloadMap(Map.of(
                    "enabled", newPolicy.enabled(),
                    "uniquenessScope", newPolicy.uniquenessScope().name(),
                    "tokenPrefix", newPolicy.tokenPrefix(),
                    "allowParallelQueues", newPolicy.allowParallelQueues(),
                    "allowMixedMode", newPolicy.allowMixedMode()
                )),
                nextRollover, actorId, reason
            );
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, null, "internal", "GLOBAL_TOKEN_POLICY_" + decision.decision(),
            "SITE", sitePublicId.toString(), "ALLOW", reason, traceId, now
        ));
        return decision;
    }

    public GlobalTokenPolicy getGlobalTokenPolicy(long tenantId, long siteId) {
        String key = tenantId + ":" + siteId;
        GlobalTokenPolicy cached = globalPolicies.get(key);
        if (cached != null) {
            return cached;
        }
        if (postgresRepository != null) {
            Optional<PostgresQueueSqlRepository.GlobalPolicyRow> row =
                postgresRepository.findGlobalTokenPolicy(tenantId, siteId);
            if (row.isPresent()) {
                PostgresQueueSqlRepository.GlobalPolicyRow p = row.get();
                NumberScope scope = parseNumberScope(p.uniquenessScope());
                GlobalTokenPolicy hydrated = new GlobalTokenPolicy(
                    p.enabled(), scope, p.tokenPrefix(), p.allowParallelQueues(), p.allowMixedMode()
                );
                globalPolicies.put(key, hydrated);
                return hydrated;
            }
        }
        return GlobalTokenPolicy.defaultOff();
    }

    public TokenJourneyView getToken(long tenantId, UUID tokenPublicId) {
        return toView(requireJourney(tenantId, tokenPublicId), false);
    }

    public GlobalLookupSummary lookupGlobalMinimal(long tenantId, String tokenNumber) {
        MutableJourney journey = journeysById.values().stream()
            .filter(j -> j.tenantId == tenantId && j.tokenNumber.equalsIgnoreCase(tokenNumber))
            .findFirst()
            .orElseGet(() -> {
                if (postgresRepository == null) {
                    return null;
                }
                return postgresRepository.findJourneyByTokenNumber(tenantId, tokenNumber)
                    .map(row -> hydrateJourneyFromDb(tenantId, row))
                    .orElse(null);
            });
        if (journey == null) {
            throw QmsException.notFound("TOKEN_NOT_FOUND", "Token not found");
        }
        return new GlobalLookupSummary(
            journey.publicId, journey.tokenNumber, journey.journeyStatus, journey.currentSiteId, journey.roaming
        );
    }

    public List<OutboxEventRecord> outboxEvents() {
        return List.copyOf(outboxEvents);
    }

    /**
     * Live real-time Manager Floor View snapshot for a site (FR-MGR-001).
     */
    public List<FloorCounterStatusView> getSiteFloorStatus(long tenantId, UUID sitePublicId) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        List<ServicePointView> servicePoints = configService.listServicePoints(tenantId, sitePublicId);
        List<ServiceView> services = configService.listServices(tenantId, sitePublicId);
        Map<Long, Integer> slaByServiceId = services.stream()
            .collect(Collectors.toMap(ServiceView::id, ServiceView::slaWaitSec, (a, b) -> Math.min(a, b)));
        Instant now = Instant.now();

        List<FloorCounterStatusView> tiles = new ArrayList<>();
        for (ServicePointView sp : servicePoints) {
            String currentToken = stagesByPublicId.values().stream()
                .filter(s -> s.siteId == site.id()
                    && s.assignedServicePointId != null
                    && s.assignedServicePointId == sp.id()
                    && (s.status == StageStatus.CALLED || s.status == StageStatus.SERVING))
                .map(s -> {
                    MutableJourney j = journeysById.get(s.journeyId);
                    return j != null ? j.tokenNumber : null;
                })
                .filter(t -> t != null && !t.isBlank())
                .findFirst()
                .orElse(null);

            List<MutableStage> eligibleWaiting = stagesByPublicId.values().stream()
                .filter(s -> {
                    MutableJourney j = journeysById.get(s.journeyId);
                    return j != null && j.tenantId == tenantId
                        && s.siteId == site.id()
                        && s.status == StageStatus.WAITING
                        && (sp.mappedServiceIds().isEmpty() || sp.mappedServiceIds().contains(s.serviceId));
                })
                .toList();

            long maxWaitSec = eligibleWaiting.stream()
                .mapToLong(s -> Math.max(0L, java.time.Duration.between(s.enqueuedAt, now).getSeconds()))
                .max()
                .orElse(0L);

            int slaTarget = sp.mappedServiceIds().stream()
                .map(slaByServiceId::get)
                .filter(v -> v != null && v > 0)
                .min(Integer::compareTo)
                .orElse(600);

            String label = sp.displayNameI18n().getOrDefault("en", sp.code());
            tiles.add(new FloorCounterStatusView(
                sp.publicId(),
                sp.code(),
                label,
                sp.status().name(),
                currentToken,
                eligibleWaiting.size(),
                maxWaitSec,
                slaTarget,
                maxWaitSec > slaTarget
            ));
        }
        return tiles;
    }

    private void reconcileJourney(MutableJourney journey) {
        journey.journeyStatus = TokenStateMachine.deriveJourneyStatus(
            journey.stages.stream().map(s -> s.status).toList(),
            journey.roaming,
            journey.explicitlyClosed
        );
    }

    private MutableJourney requireJourney(long tenantId, UUID tokenPublicId) {
        MutableJourney j = journeysByPublicId.get(tokenPublicId);
        if (j == null && postgresRepository != null) {
            j = postgresRepository.findJourneyByPublicId(tenantId, tokenPublicId)
                .map(row -> hydrateJourneyFromDb(tenantId, row))
                .orElse(null);
        }
        if (j == null || j.tenantId != tenantId) {
            throw QmsException.notFound("TOKEN_NOT_FOUND", "Token not found");
        }
        return j;
    }

    private MutableStage requireStage(long tenantId, UUID stagePublicId) {
        MutableStage s = stagesByPublicId.get(stagePublicId);
        if (s == null && postgresRepository != null) {
            Optional<Long> journeyId = postgresRepository.findJourneyIdByStagePublicId(tenantId, stagePublicId);
            if (journeyId.isPresent()) {
                postgresRepository.findJourneyById(tenantId, journeyId.get())
                    .ifPresent(row -> hydrateJourneyFromDb(tenantId, row));
                s = stagesByPublicId.get(stagePublicId);
            }
        }
        if (s == null) {
            throw QmsException.notFound("STAGE_NOT_FOUND", "Token stage not found");
        }
        MutableJourney j = journeysById.get(s.journeyId);
        if (j == null || j.tenantId != tenantId) {
            throw QmsException.notFound("STAGE_NOT_FOUND", "Token stage not found");
        }
        return s;
    }

    private MutableJourney hydrateJourneyFromDb(long tenantId, PostgresQueueSqlRepository.JourneyRow row) {
        NumberScope scope = parseNumberScope(row.numberScope());
        MutableJourney journey = new MutableJourney(
            row.id(), row.publicId(), row.tenantId(), row.originSiteId(), row.currentSiteId(),
            row.businessDate(), row.tokenNumber(), scope, row.roaming(),
            row.externalRef(), row.preferredLanguage(), row.issuedAt()
        );
        try {
            journey.journeyStatus = JourneyStatus.valueOf(row.journeyStatus());
        } catch (IllegalArgumentException ignored) {
            journey.journeyStatus = JourneyStatus.OPEN;
        }
        List<PostgresQueueSqlRepository.StageRow> dbStages = postgresRepository.findStagesByJourneyId(tenantId, row.id());
        for (PostgresQueueSqlRepository.StageRow sr : dbStages) {
            StageStatus stageStatus;
            try {
                stageStatus = StageStatus.valueOf(sr.stageStatus());
            } catch (IllegalArgumentException ignored) {
                stageStatus = StageStatus.WAITING;
            }
            MutableStage stage = new MutableStage(
                sr.id(), sr.publicId(), sr.journeyId(), sr.sequenceOrder(), sr.siteId(), sr.zoneId(),
                sr.serviceId(), sr.serviceCode(), sr.enqueueSource(), sr.assignedServicePointId(),
                sr.returnToServicePointId(), sr.priorityScore(), stageStatus, sr.enqueuedAt()
            );
            stage.recallCount = sr.recallCount();
            stage.calledAt = sr.calledAt();
            stage.servingStartedAt = sr.servingStartedAt();
            stage.completedAt = sr.completedAt();
            journey.stages.add(stage);
            stagesByPublicId.put(stage.publicId, stage);
        }
        for (PostgresQueueSqlRepository.RemarkRow rr : postgresRepository.findRemarksByJourneyId(tenantId, row.id())) {
            journey.remarks.add(new TokenRemarkView(
                rr.id(), rr.servicePointId(), rr.operatorId(), rr.text(), rr.createdAt()
            ));
        }
        journeysById.put(journey.id, journey);
        journeysByPublicId.put(journey.publicId, journey);
        return journey;
    }

    private static NumberScope parseNumberScope(String raw) {
        if (raw == null || raw.isBlank()) {
            return NumberScope.SITE;
        }
        if ("GLOBAL".equalsIgnoreCase(raw) || "TENANT".equalsIgnoreCase(raw)) {
            return NumberScope.GLOBAL;
        }
        if ("SERVICE".equalsIgnoreCase(raw)) {
            return NumberScope.SERVICE;
        }
        return NumberScope.SITE;
    }

    private void emitOutbox(
        long tenantId, String aggregateType, long aggregateId, String eventType, String channel, Map<String, Object> payload
    ) {
        outboxEvents.add(new OutboxEventRecord(
            UUID.randomUUID(), tenantId, aggregateType, aggregateId, eventType, channel, payload, Instant.now()
        ));
        while (outboxEvents.size() > 1000) {
            outboxEvents.remove(0);
        }
        if (postgresRepository != null) {
            postgresRepository.insertOutboxEvent(
                tenantId, aggregateType, aggregateId, eventType, channel, serializePayloadMap(payload)
            );
        }
    }

    private static String serializePayloadMap(Map<String, Object> payload) {
        if (payload == null || payload.isEmpty()) {
            return "{}";
        }
        return payload.entrySet().stream()
            .map(e -> "\"" + escapeJson(e.getKey()) + "\":\"" + escapeJson(String.valueOf(e.getValue())) + "\"")
            .collect(Collectors.joining(",", "{", "}"));
    }

    private static String escapeJson(String val) {
        return val == null ? "" : val.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String escapeHtml(String val) {
        if (val == null) {
            return "";
        }
        return val.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }

    private TokenJourneyView toView(MutableJourney j, boolean includeRenderedHtml) {
        MutableStage activeStage = j.stages.stream()
            .filter(s -> s.status == StageStatus.WAITING || s.status == StageStatus.CALLED || s.status == StageStatus.SERVING)
            .findFirst()
            .orElse(j.stages.getFirst());

        ServiceView svc = configService.findServiceById(j.tenantId, activeStage.serviceId);
        // Zero-error English fallback (DEC-04)
        String serviceLabel = svc.namesI18n().getOrDefault(
            j.preferredLanguage, svc.namesI18n().getOrDefault("en", svc.code())
        );

        int waitingAhead = (int) stagesByPublicId.values().stream()
            .filter(s -> s.siteId == activeStage.siteId
                && s.serviceId == activeStage.serviceId
                && s.status == StageStatus.WAITING
                && s.enqueuedAt.isBefore(activeStage.enqueuedAt))
            .count();

        PrintPayload printPayload = new PrintPayload(
            j.tokenNumber,
            j.preferredLanguage,
            serviceLabel,
            waitingAhead,
            Math.max(60, waitingAhead * 180),
            "oneqms://token/" + j.publicId,
            "Please wait for your turn"
        );

        String html = includeRenderedHtml
            ? "<div class='qms-ticket'><h1>" + escapeHtml(j.tokenNumber) + "</h1><p>" + escapeHtml(serviceLabel) + "</p></div>"
            : null;

        return new TokenJourneyView(
            j.id, j.publicId, j.tenantId, j.originSiteId, j.currentSiteId,
            j.businessDate, j.tokenNumber, j.numberScope, j.roaming, j.externalRef,
            j.preferredLanguage, j.journeyStatus,
            j.stages.stream().map(this::toStageView).toList(),
            List.copyOf(j.remarks),
            printPayload, html, j.issuedAt
        );
    }

    private TokenStageView toStageView(MutableStage s) {
        MutableJourney j = journeysById.get(s.journeyId);
        String tokenNo = j != null ? j.tokenNumber : "";
        return new TokenStageView(
            s.id, s.publicId, s.journeyId, tokenNo, s.sequenceOrder, s.siteId, s.zoneId,
            s.serviceId, s.serviceCode, s.enqueueSource, s.assignedServicePointId,
            s.returnToServicePointId, s.priorityScore, s.status, s.recallCount,
            s.enqueuedAt, s.calledAt, s.servingStartedAt, s.completedAt
        );
    }

    private static final class MutableJourney {
        final long id;
        final UUID publicId;
        final long tenantId;
        final long originSiteId;
        long currentSiteId;
        final LocalDate businessDate;
        final String tokenNumber;
        final NumberScope numberScope;
        final boolean roaming;
        final String externalRef;
        final String preferredLanguage;
        final Instant issuedAt;
        JourneyStatus journeyStatus = JourneyStatus.OPEN;
        boolean explicitlyClosed = false;
        final List<MutableStage> stages = new ArrayList<>();
        final List<TokenRemarkView> remarks = new ArrayList<>();

        MutableJourney(
            long id, UUID publicId, long tenantId, long originSiteId, long currentSiteId,
            LocalDate businessDate, String tokenNumber, NumberScope numberScope,
            boolean roaming, String externalRef, String preferredLanguage, Instant issuedAt
        ) {
            this.id = id;
            this.publicId = publicId;
            this.tenantId = tenantId;
            this.originSiteId = originSiteId;
            this.currentSiteId = currentSiteId;
            this.businessDate = businessDate;
            this.tokenNumber = tokenNumber;
            this.numberScope = numberScope;
            this.roaming = roaming;
            this.externalRef = externalRef;
            this.preferredLanguage = preferredLanguage;
            this.issuedAt = issuedAt;
        }
    }

    private static final class MutableStage {
        final long id;
        final UUID publicId;
        final long journeyId;
        final int sequenceOrder;
        final long siteId;
        final Long zoneId;
        final long serviceId;
        final String serviceCode;
        final String enqueueSource;
        Long assignedServicePointId;
        final Long returnToServicePointId;
        final int priorityScore;
        StageStatus status;
        int recallCount = 0;
        Instant enqueuedAt;
        Instant calledAt;
        Instant servingStartedAt;
        Instant completedAt;

        MutableStage(
            long id, UUID publicId, long journeyId, int sequenceOrder, long siteId, Long zoneId,
            long serviceId, String serviceCode, String enqueueSource, Long assignedServicePointId,
            Long returnToServicePointId, int priorityScore, StageStatus status, Instant enqueuedAt
        ) {
            this.id = id;
            this.publicId = publicId;
            this.journeyId = journeyId;
            this.sequenceOrder = sequenceOrder;
            this.siteId = siteId;
            this.zoneId = zoneId;
            this.serviceId = serviceId;
            this.serviceCode = serviceCode;
            this.enqueueSource = enqueueSource;
            this.assignedServicePointId = assignedServicePointId;
            this.returnToServicePointId = returnToServicePointId;
            this.priorityScore = priorityScore;
            this.status = status;
            this.enqueuedAt = enqueuedAt;
        }
    }
}
