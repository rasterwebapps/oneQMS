package com.oneqms.devicefleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.devicefleet.DeviceFleetService.DeviceStatus;
import com.oneqms.devicefleet.DeviceFleetService.DeviceType;
import com.oneqms.devicefleet.DeviceFleetService.ProvisioningMode;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.TenantConfigService;
import java.time.LocalTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DeviceFleetTelemetryTest {

    @Test
    void pairsKioskPreProvisionsSoCTriggersPaperOutAlertAndBlocksRevokedDevice() {
        var audit = new AuditLedgerService();
        var config = new TenantConfigService(audit);
        var fleet = new DeviceFleetService(config, audit);
        var site = config.createSite(1L, "KCGMC", "KCGMC", "Asia/Kolkata", LocalTime.MIDNIGHT, "admin", "t0");

        // 1. Kiosk paired via RFC 8628 6-digit code
        var kiosk = fleet.registerDevice(1L, site.publicId(), null, DeviceType.KIOSK, ProvisioningMode.RFC8628_PAIRING, "Kiosk-1", "admin", "t1");
        assertThat(kiosk.status()).isEqualTo(DeviceStatus.PENDING_PAIRING);
        var paired = fleet.approvePairing(1L, kiosk.publicId(), kiosk.pairingCode(), "admin", "t2");
        assertThat(paired.status()).isEqualTo(DeviceStatus.ACTIVE);

        // 2. Custom Embedded SoC LED Display pre-provisioned directly to ACTIVE (GAP-04)
        var soc = fleet.registerDevice(1L, site.publicId(), null, DeviceType.SOC_LED, ProvisioningMode.PRE_PROVISIONED_SOC, "LED-Room-14", "admin", "t3");
        assertThat(soc.status()).isEqualTo(DeviceStatus.ACTIVE);

        // 3. Thermal printer PAPER_OUT generates CRITICAL alert (AC-20)
        var alert = fleet.recordTelemetry(1L, kiosk.publicId(), "PAPER_OUT", Map.of("printer", "EPSON-TM-T82"));
        assertThat(alert.severity()).isEqualTo("CRITICAL");
        assertThat(fleet.activeAlertsForTenant(1L)).hasSize(1);

        // 4. Revoked device is immediately blocked from telemetry (AC-13)
        fleet.revokeDevice(1L, kiosk.publicId(), "admin", "Decommissioned", "t4");
        assertThatThrownBy(() -> fleet.recordTelemetry(1L, kiosk.publicId(), "HEARTBEAT", Map.of()))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("DEVICE_REVOKED"));
    }
}
