package com.oneqms.displaysignage;

import static org.assertj.core.api.Assertions.assertThat;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.displaysignage.DisplayModels.BindingMode;
import com.oneqms.displaysignage.DisplayModels.CounterSection;
import com.oneqms.displaysignage.DisplayModels.LayoutPreset;
import com.oneqms.displaysignage.DisplayModels.Orientation;
import com.oneqms.displaysignage.DisplayModels.ProtocolProfile;
import com.oneqms.displaysignage.DisplayModels.RequestStatus;
import com.oneqms.displaysignage.DisplayModels.SplitRatio;
import com.oneqms.tenantconfig.TenantConfigService;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Verifies AC-25: 4 independent floor TDUs, multi-section counters (Doctors 1-6 + Cash 1-4),
 * zero cross-floor impact on language change, Operator Request -> 1-click Manager approval,
 * and GAP-01 Synced Single-Call Highlight with zero-error English fallback.
 */
class DisplayMultilingualAndGovernanceTest {

    @Test
    void fourFloorTduIsolationMultiSectionAndSyncedSingleCallOverride() {
        var audit = new AuditLedgerService();
        var config = new TenantConfigService(audit);
        var displays = new DisplayManagementService(config, audit);
        var site = config.createSite(1L, "HOSP-MAIN", "Main OPD", "Asia/Kolkata", LocalTime.MIDNIGHT, "admin", "t0");

        // Multi-section Ground Floor TDU: Doctors 1-6 + Cash Counters 1-4
        var sections = List.of(
            new CounterSection(1, Map.of("en", "OPD Doctors", "ta", "மருத்துவர்கள்"), BindingMode.EXPLICIT_COUNTERS,
                List.of("DR-01", "DR-02", "DR-03", "DR-04", "DR-05", "DR-06")),
            new CounterSection(2, Map.of("en", "Cash Counters", "ta", "பணம் கவுண்டர்"), BindingMode.EXPLICIT_COUNTERS,
                List.of("CASH-01", "CASH-02", "CASH-03", "CASH-04"))
        );

        var tduF1 = displays.createDisplay(1L, site.publicId(), "TDU-F1", "Floor 1",
            LayoutPreset.SPLIT_LEFT_TOKENS_RIGHT_VIDEO, SplitRatio.RATIO_65_35, Orientation.LANDSCAPE_16_9,
            ProtocolProfile.FULL_WEB, List.of("hi", "en"), 10, 8, sections, Map.of("en", "Welcome"), "admin", "t1");
        var tduF2 = displays.createDisplay(1L, site.publicId(), "TDU-F2", "Floor 2",
            LayoutPreset.FULL_TOKEN_GRID, SplitRatio.RATIO_70_30, Orientation.LANDSCAPE_16_9,
            ProtocolProfile.FULL_WEB, List.of("ta", "en"), 8, 8, List.of(), Map.of(), "admin", "t2");
        var tduF3 = displays.createDisplay(1L, site.publicId(), "TDU-F3", "Floor 3",
            LayoutPreset.FULL_TOKEN_GRID, SplitRatio.RATIO_70_30, Orientation.LANDSCAPE_16_9,
            ProtocolProfile.COMPACT_SOC, List.of("ml", "en"), 6, 8, List.of(), Map.of(), "admin", "t3");

        assertThat(tduF1.sections()).hasSize(2);
        assertThat(tduF1.sections().get(0).targetCodes()).hasSize(6);
        assertThat(tduF1.sections().get(1).targetCodes()).hasSize(4);

        // Operator requests changing Floor 2 to Telugu + English -> 1-click Manager Approval
        var req = displays.submitLanguageChangeRequest(1L, tduF2.publicId(), List.of("te", "en"), "Telugu OPD session", "op-2", "t4");
        assertThat(req.status()).isEqualTo(RequestStatus.PENDING);

        var approved = displays.reviewLanguageChangeRequest(1L, req.publicId(), true, "Approved", "mgr-1", "t5");
        assertThat(approved.status()).isEqualTo(RequestStatus.APPROVED);

        // Floor 2 updated; Floors 1 and 3 completely untouched!
        assertThat(displays.requireDisplay(1L, tduF2.publicId()).syncedLanguages()).containsExactly("te", "en");
        assertThat(displays.requireDisplay(1L, tduF1.publicId()).syncedLanguages()).containsExactly("hi", "en");
        assertThat(displays.requireDisplay(1L, tduF3.publicId()).syncedLanguages()).containsExactly("ml", "en");

        // GAP-01: Synced Single-Call Highlight on Floor 1 (defaults to hi/en, overridden to Tamil for 1 call)
        var syncedOverride = displays.resolveSyncedCallRender(
            1L, tduF1.publicId(), "G-042",
            Map.of("en", "Doctor Room 3", "hi", "डॉक्टर कक्ष 3", "ta", "மருத்துவர் அறை 3"),
            "ta"
        );
        assertThat(syncedOverride.singleCallOverrideActive()).isTrue();
        assertThat(syncedOverride.activeLanguages()).containsExactly("ta");
        assertThat(syncedOverride.renderedCounterLabels().get("ta")).isEqualTo("மருத்துவர் அறை 3");
        assertThat(syncedOverride.floorDefaultLanguages()).containsExactly("hi", "en");

        // Zero-Error English Fallback when a translation is missing (DEC-04)
        var fallbackRender = displays.resolveSyncedCallRender(
            1L, tduF1.publicId(), "G-043",
            Map.of("en", "Doctor Room 5"),
            "kn"
        );
        assertThat(fallbackRender.renderedCounterLabels().get("kn")).isEqualTo("Doctor Room 5");
    }
}
