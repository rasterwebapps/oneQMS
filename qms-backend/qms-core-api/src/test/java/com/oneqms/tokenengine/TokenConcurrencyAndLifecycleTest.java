package com.oneqms.tokenengine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.ConfigModels.HardwareType;
import com.oneqms.tenantconfig.ConfigModels.ServicePointStatus;
import com.oneqms.tenantconfig.ConfigModels.ServicePointView;
import com.oneqms.tenantconfig.ConfigModels.ServiceView;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.tokenengine.TokenModels.GlobalTokenPolicy;
import com.oneqms.tokenengine.TokenModels.NumberScope;
import com.oneqms.tokenengine.TokenModels.TokenJourneyView;
import com.oneqms.tokenengine.TokenModels.TokenStageView;
import com.oneqms.tokenengine.TokenOrchestrationService.IssueTokenCommand;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.ToggleExecutionMode;
import com.oneqms.tokenengine.domain.JourneyStatus;
import com.oneqms.tokenengine.domain.StageStatus;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Verifies AC-01, AC-02, AC-04 (200-thread call-next race), AC-06 (multi-stage auto-advance),
 * AC-07 (skip/reinstate + forward-back with DEC-08 fallback), AC-08 (paused counter exclusion),
 * AC-16 & AC-17 (Global Token roaming + ACTIVE_IDLE + Cross-Area Concurrency Guard).
 */
class TokenConcurrencyAndLifecycleTest {

    private TenantConfigService configService;
    private TokenOrchestrationService engine;
    private SiteView site;
    private ServiceView regSvc;
    private ServiceView vitalsSvc;
    private ServiceView opdSvc;
    private ServiceView labSvc;
    private ServiceView pharmSvc;

    @BeforeEach
    void setUp() {
        AuditLedgerService audit = new AuditLedgerService();
        configService = new TenantConfigService(audit);
        engine = new TokenOrchestrationService(configService, audit);

        site = configService.createSite(1L, "KCGMC-OPD", "KCGMC OPD", "Asia/Kolkata", LocalTime.MIDNIGHT, "admin", "t0");
        regSvc = configService.createService(1L, site.publicId(), null, "REG", Map.of("en", "Registration", "ta", "பதிவு"), "R", 600, 300, false, false);
        vitalsSvc = configService.createService(1L, site.publicId(), null, "VIT", Map.of("en", "Vitals"), "V", 600, 300, false, false);
        opdSvc = configService.createService(1L, site.publicId(), null, "OPD", Map.of("en", "Medicine OPD"), "M", 900, 600, false, false);
        labSvc = configService.createService(1L, site.publicId(), null, "LAB", Map.of("en", "Diagnostics Lab"), "L", 900, 600, false, false);
        pharmSvc = configService.createService(1L, site.publicId(), null, "PHARM", Map.of("en", "Pharmacy"), "P", 600, 300, false, false);
    }

    @Test
    void concurrentIssuance50ThreadsProduces1000UniqueNumbersWithZeroDuplicates() throws Exception {
        int threads = 50;
        int perThread = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        Set<String> numbers = ConcurrentHashMap.newKeySet();

        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            futures.add(pool.submit(() -> {
                try {
                    startGate.await();
                    for (int i = 0; i < perThread; i++) {
                        TokenJourneyView token = engine.issueToken(new IssueTokenCommand(
                            1L, site.publicId(), List.of(regSvc.publicId()), 10, false, false,
                            "en", "KIOSK", null, null, false, null, false, "kiosk-1", "kiosk", "tr"
                        ));
                        numbers.add(token.tokenNumber());
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        }
        startGate.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdownNow();

        assertThat(numbers).hasSize(threads * perThread);
    }

    @Test
    void concurrentCallNext200ThreadsNeverDoubleAllocatesAStage() throws Exception {
        int totalTokens = 50;
        for (int i = 0; i < totalTokens; i++) {
            engine.issueToken(new IssueTokenCommand(
                1L, site.publicId(), List.of(regSvc.publicId()), 10, false, false,
                "en", "KIOSK", null, null, false, null, false, "kiosk", "kiosk", "tr"
            ));
        }

        // Create 10 active counters
        List<ServicePointView> counters = new ArrayList<>();
        for (int c = 1; c <= 10; c++) {
            var sp = configService.createServicePoint(
                1L, site.publicId(), null, "REG-" + c, Map.of("en", "Reg " + c),
                HardwareType.HEADLESS_HOST, Set.of(regSvc.id())
            );
            counters.add(sp);
        }

        int raceThreads = 200;
        ExecutorService pool = Executors.newFixedThreadPool(50);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Callable<Optional<TokenStageView>>> tasks = new ArrayList<>();
        for (int i = 0; i < raceThreads; i++) {
            ServicePointView sp = counters.get(i % counters.size());
            tasks.add(() -> {
                startGate.await();
                return engine.callNext(1L, sp.publicId(), false, null, "op-" + sp.code(), null, "tr");
            });
        }
        List<Future<Optional<TokenStageView>>> results = new ArrayList<>();
        for (var task : tasks) {
            results.add(pool.submit(task));
        }
        startGate.countDown();

        List<UUID> claimedStageIds = new ArrayList<>();
        for (var r : results) {
            r.get().ifPresent(stage -> claimedStageIds.add(stage.publicId()));
        }
        pool.shutdownNow();

        // Exactly 50 stages claimed across 200 racing callers, with 50 distinct stage IDs!
        assertThat(claimedStageIds).hasSize(totalTokens);
        assertThat(Set.copyOf(claimedStageIds)).hasSize(totalTokens);
    }

    @Test
    void idempotencyKeyReturnsOriginalTokenWithoutConsumingSecondNumber() {
        String key = "idem-req-9988";
        TokenJourneyView first = engine.issueToken(new IssueTokenCommand(
            1L, site.publicId(), List.of(regSvc.publicId()), 10, false, false,
            "ta", "API", "APT-1", null, false, key, false, "hmis", "hmis", "t1"
        ));
        TokenJourneyView retry = engine.issueToken(new IssueTokenCommand(
            1L, site.publicId(), List.of(regSvc.publicId()), 10, false, false,
            "ta", "API", "APT-1", null, false, key, false, "hmis", "hmis", "t2"
        ));
        TokenJourneyView nextNew = engine.issueToken(new IssueTokenCommand(
            1L, site.publicId(), List.of(regSvc.publicId()), 10, false, false,
            "en", "API", "APT-2", null, false, "idem-req-9989", false, "hmis", "hmis", "t3"
        ));

        assertThat(retry.publicId()).isEqualTo(first.publicId());
        assertThat(retry.tokenNumber()).isEqualTo("R-001");
        assertThat(nextNew.tokenNumber()).isEqualTo("R-002");
    }

    @Test
    void multiStageAutoAdvanceSkipReinstateForwardBackAndPausedExclusion() {
        var spReg = configService.createServicePoint(1L, site.publicId(), null, "R1", Map.of("en", "Reg 1"), HardwareType.HEADLESS_HOST, Set.of(regSvc.id()));
        var spVit = configService.createServicePoint(1L, site.publicId(), null, "V1", Map.of("en", "Vitals 1"), HardwareType.HEADLESS_HOST, Set.of(vitalsSvc.id()));
        var spOpd1 = configService.createServicePoint(1L, site.publicId(), null, "D1", Map.of("en", "Dr 1"), HardwareType.HEADLESS_HOST, Set.of(opdSvc.id()));
        var spOpd2 = configService.createServicePoint(1L, site.publicId(), null, "D2", Map.of("en", "Dr 2"), HardwareType.HEADLESS_HOST, Set.of(opdSvc.id()));
        var spLab = configService.createServicePoint(1L, site.publicId(), null, "L1", Map.of("en", "Lab 1"), HardwareType.HEADLESS_HOST, Set.of(labSvc.id()));

        // Issue 3-stage journey: Reg -> Vitals -> OPD (AC-06)
        TokenJourneyView j = engine.issueToken(new IssueTokenCommand(
            1L, site.publicId(), List.of(regSvc.publicId(), vitalsSvc.publicId(), opdSvc.publicId()),
            10, false, false, "en", "KIOSK", null, null, false, null, false, "k1", "k1", "t1"
        ));
        assertThat(j.stages()).hasSize(3);
        assertThat(j.stages().get(0).status()).isEqualTo(StageStatus.WAITING);
        assertThat(j.stages().get(1).status()).isEqualTo(StageStatus.CREATED);

        // Call -> Skip -> Reinstate (AC-07)
        TokenStageView s1Called = engine.callNext(1L, spReg.publicId(), false, null, "op1", null, "t2").orElseThrow();
        engine.skipStage(1L, s1Called.publicId());
        TokenStageView s1Reinstated = engine.reinstateSkippedStage(1L, s1Called.publicId());
        assertThat(s1Reinstated.status()).isEqualTo(StageStatus.WAITING);

        // Complete Reg -> Vitals auto-activates to WAITING
        TokenStageView s1Again = engine.callNext(1L, spReg.publicId(), false, null, "op1", null, "t3").orElseThrow();
        engine.startServing(1L, s1Again.publicId());
        TokenJourneyView afterReg = engine.completeStage(1L, s1Again.publicId(), "op1", null, "t4");
        assertThat(afterReg.stages().get(1).status()).isEqualTo(StageStatus.WAITING);

        // Complete Vitals -> OPD auto-activates to WAITING
        TokenStageView s2 = engine.callNext(1L, spVit.publicId(), false, null, "op2", null, "t5").orElseThrow();
        engine.startServing(1L, s2.publicId());
        engine.completeStage(1L, s2.publicId(), "op2", null, "t6");

        // Dr 1 calls OPD -> Forward-Back to Lab -> Dr 1 PAUSES (breaks) -> Lab completes -> fallback routes to Dr 2 (DEC-08, AC-07, AC-08)!
        TokenStageView s3 = engine.callNext(1L, spOpd1.publicId(), false, null, "dr1", null, "t7").orElseThrow();
        engine.startServing(1L, s3.publicId());
        engine.forwardBackStage(1L, s3.publicId(), labSvc.publicId());

        // Pause Dr 1 with mandatory break reason -> paused counter cannot claim tokens (AC-08)
        configService.updateServicePointStatus(1L, spOpd1.publicId(), ServicePointStatus.PAUSED, "CLINICAL_EMERGENCY");
        assertThatThrownBy(() -> engine.callNext(1L, spOpd1.publicId(), false, null, "dr1", null, "t8"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("SERVICE_POINT_UNAVAILABLE"));

        // Lab serves and completes -> Forward-Back automatically falls back to active Dr 2 at highest priority!
        TokenStageView labStage = engine.callNext(1L, spLab.publicId(), false, null, "lab1", null, "t9").orElseThrow();
        engine.startServing(1L, labStage.publicId());
        engine.completeStage(1L, labStage.publicId(), "lab1", null, "t10");

        TokenStageView returnedAtDr2 = engine.callNext(1L, spOpd2.publicId(), false, null, "dr2", null, "t11").orElseThrow();
        assertThat(returnedAtDr2.enqueueSource()).isEqualTo("FORWARD_BACK_RETURN");
        assertThat(returnedAtDr2.priorityScore()).isGreaterThan(400);
    }

    @Test
    void globalTokenRoamingActiveIdleAndCrossAreaConcurrencyGuard() {
        // Enable Global Token Mode with allowParallelQueues=true when zero active tokens exist
        engine.updateGlobalTokenPolicy(
            1L, site.publicId(), true, "TENANT_ADMIN", true,
            new GlobalTokenPolicy(true, NumberScope.SITE, "G", true, true),
            ToggleExecutionMode.IMMEDIATE_ONLY, false, "Enable campus global token", "admin1", "t0"
        );

        var spOpd = configService.createServicePoint(1L, site.publicId(), null, "OPD-1", Map.of("en", "OPD 1"), HardwareType.HEADLESS_HOST, Set.of(opdSvc.id()));
        var spLab = configService.createServicePoint(1L, site.publicId(), null, "LAB-1", Map.of("en", "Lab 1"), HardwareType.HEADLESS_HOST, Set.of(labSvc.id()));
        var spPharm = configService.createServicePoint(1L, site.publicId(), null, "PHM-1", Map.of("en", "Pharm 1"), HardwareType.HEADLESS_HOST, Set.of(pharmSvc.id()));

        // Issue Global Token G-0001 at OPD
        TokenJourneyView global = engine.issueToken(new IssueTokenCommand(
            1L, site.publicId(), List.of(opdSvc.publicId()), 10, false, false,
            "ta", "KIOSK", "UHID-555", NumberScope.GLOBAL, true, null, false, "k1", "k1", "t1"
        ));
        assertThat(global.tokenNumber()).isEqualTo("G-0001");
        assertThat(global.roaming()).isTrue();

        // Complete OPD -> enters ACTIVE_IDLE (reusable across areas, FR-GLB-007)
        TokenStageView opdStage = engine.callNext(1L, spOpd.publicId(), false, null, "dr1", null, "t2").orElseThrow();
        engine.startServing(1L, opdStage.publicId());
        TokenJourneyView afterOpd = engine.completeStage(1L, opdStage.publicId(), "dr1", null, "t3");
        assertThat(afterOpd.journeyStatus()).isEqualTo(JourneyStatus.ACTIVE_IDLE);

        // Reuse SAME G-0001 concurrently in Lab and Pharmacy
        engine.enqueueGlobalTokenInArea(1L, global.publicId(), site.publicId(), labSvc.publicId(), "CROSS_AREA_CHECKIN");
        engine.enqueueGlobalTokenInArea(1L, global.publicId(), site.publicId(), pharmSvc.publicId(), "CROSS_AREA_CHECKIN");

        // Lab calls G-0001 -> Cross-Area Concurrency Guard MUST defer calling G-0001 in Pharmacy! (FR-GLB-006)
        TokenStageView labCalled = engine.callNext(1L, spLab.publicId(), false, null, "lab1", null, "t4").orElseThrow();
        assertThat(engine.callNext(1L, spPharm.publicId(), false, null, "phm1", null, "t5")).isEmpty();

        // Once Lab completes, Pharmacy can immediately call G-0001!
        engine.startServing(1L, labCalled.publicId());
        engine.completeStage(1L, labCalled.publicId(), "lab1", null, "t6");

        TokenStageView pharmCalled = engine.callNext(1L, spPharm.publicId(), false, null, "phm1", null, "t7").orElseThrow();
        assertThat(pharmCalled.serviceCode()).isEqualTo("PHARM");
        engine.startServing(1L, pharmCalled.publicId());
        engine.completeStage(1L, pharmCalled.publicId(), "phm1", null, "t8");

        // Explicit close -> COMPLETED
        TokenJourneyView closed = engine.closeGlobalToken(1L, global.publicId());
        assertThat(closed.journeyStatus()).isEqualTo(JourneyStatus.COMPLETED);
    }
}
