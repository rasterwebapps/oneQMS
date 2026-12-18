package com.oneqms.licensing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.licensing.LicenseEnforcementService.LicenseState;
import com.oneqms.shared.QmsException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class Ed25519LicenseVerifierTest {

    private final Ed25519LicenseVerifier verifier = new Ed25519LicenseVerifier();
    private final LicenseEnforcementService enforcer = new LicenseEnforcementService();

    @Test
    void signsAndVerifiesAndRejectsTamperedPayload() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519");
        KeyPair kp = kpg.generateKeyPair();

        LicensePayload valid = new LicensePayload(
            UUID.randomUUID(), 2, 96, Set.of("GLOBAL_TOKEN", "NEURAL_TTS"),
            Instant.now().plus(365, ChronoUnit.DAYS), 14
        );
        String sig = verifier.sign(valid, kp.getPrivate());
        assertThat(verifier.verify(valid, sig, kp.getPublic())).isTrue();

        // Tamper service point cap from 96 -> 999
        LicensePayload tampered = new LicensePayload(
            valid.tenantPublicId(), 2, 999, valid.enabledFeatures(), valid.validUntil(), 14
        );
        assertThat(verifier.verify(tampered, sig, kp.getPublic())).isFalse();
    }

    @Test
    void enforcesHardProvisioningCapsAndSoftGraceAndClockRollback() {
        Instant now = Instant.parse("2026-12-18T10:00:00Z");
        LicensePayload license = new LicensePayload(
            UUID.randomUUID(), 1, 96, Set.of("GLOBAL_TOKEN"),
            now.plus(10, ChronoUnit.DAYS), 14
        );

        // Hard-block above cap (403)
        assertThatThrownBy(() -> enforcer.assertCanProvisionSite(license, 1, now, now))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> {
                assertThat(((QmsException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(((QmsException) ex).getErrorCode()).isEqualTo("LICENSE_LIMIT_EXCEEDED");
            });

        // Soft grace banner 5 days after expiry
        Instant inGrace = now.plus(15, ChronoUnit.DAYS);
        assertThat(enforcer.evaluateStatus(license, inGrace, now)).isEqualTo(LicenseState.GRACE_PERIOD_WARNING);

        // Past grace blocks new expansion
        Instant pastGrace = now.plus(30, ChronoUnit.DAYS);
        assertThat(enforcer.evaluateStatus(license, pastGrace, now)).isEqualTo(LicenseState.EXPIRED_EXPANSION_BLOCKED);

        // Backward OS clock jump detected via monotonic watermark (GAP-05)
        Instant rolledBack = now.minus(2, ChronoUnit.HOURS);
        assertThat(enforcer.evaluateStatus(license, rolledBack, now)).isEqualTo(LicenseState.CLOCK_ANOMALY_WARNING);
    }

    @Test
    void tenantConfigServiceHardBlocksSiteAndCounterCreationAboveLicensedCap() {
        var audit = new com.oneqms.auditledger.AuditLedgerService();
        var licenseSvc = new LicenseEnforcementService();
        var configSvc = new com.oneqms.tenantconfig.TenantConfigService(audit, null, licenseSvc);

        licenseSvc.registerTenantLicense(1L, new LicensePayload(
            UUID.randomUUID(), 1, 1, Set.of("GLOBAL_TOKEN"),
            Instant.now().plus(30, ChronoUnit.DAYS), 14
        ));

        var site = configSvc.createSite(1L, "HQ", "Main Site", "Asia/Kolkata", java.time.LocalTime.MIDNIGHT, "admin", "t1");
        assertThatThrownBy(() -> configSvc.createSite(1L, "S2", "Second Site", "Asia/Kolkata", java.time.LocalTime.MIDNIGHT, "admin", "t2"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("LICENSE_LIMIT_EXCEEDED"));

        var sp1 = configSvc.createServicePoint(
            1L, site.publicId(), null, "SP-1", java.util.Map.of("en", "Counter 1"),
            com.oneqms.tenantconfig.ConfigModels.HardwareType.HEADLESS_HOST, Set.of(1L)
        );
        assertThat(sp1.status()).isEqualTo(com.oneqms.tenantconfig.ConfigModels.ServicePointStatus.ACTIVE);

        assertThatThrownBy(() -> configSvc.createServicePoint(
            1L, site.publicId(), null, "SP-2", java.util.Map.of("en", "Counter 2"),
            com.oneqms.tenantconfig.ConfigModels.HardwareType.HEADLESS_HOST, Set.of(1L)
        ))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("LICENSE_LIMIT_EXCEEDED"));
    }
}
