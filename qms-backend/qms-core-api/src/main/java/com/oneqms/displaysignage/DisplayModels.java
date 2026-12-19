package com.oneqms.displaysignage;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Per-TDU Layout, Multi-Section Counter Grouping, Unified Synced Languages, and Language Request models.
 */
public final class DisplayModels {

    private DisplayModels() {}

    public enum LayoutPreset {
        FULL_TOKEN_GRID,
        SPLIT_LEFT_TOKENS_RIGHT_VIDEO,
        SPLIT_TOP_NOW_CALLING_BOTTOM_GRID,
        PORTRAIT_VERTICAL
    }

    public enum SplitRatio {
        RATIO_70_30,
        RATIO_65_35,
        RATIO_60_40,
        RATIO_50_50
    }

    public enum Orientation {
        LANDSCAPE_16_9,
        PORTRAIT_9_16
    }

    public enum ProtocolProfile {
        FULL_WEB,
        COMPACT_SOC,
        LEGACY_BRIDGE
    }

    public enum BindingMode {
        EXPLICIT_COUNTERS,
        DYNAMIC_ZONE,
        DYNAMIC_SERVICE
    }

    public enum RequestStatus {
        PENDING,
        APPROVED,
        REJECTED
    }

    public record CounterSection(
        int sectionOrder,
        Map<String, String> titleI18n,
        BindingMode bindingMode,
        List<String> targetCodes
    ) {}

    public record DisplayUnitView(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        String code,
        String name,
        LayoutPreset layoutPreset,
        SplitRatio splitRatio,
        Orientation orientation,
        ProtocolProfile protocolProfile,
        List<String> syncedLanguages, // Mandatory DEC-04: Display text == Voice language
        int rowsPerPage,
        int paginationSeconds,
        List<CounterSection> sections,
        Map<String, String> tickerTextI18n,
        long version
    ) {}

    public record DisplayLanguageRequestView(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        UUID displayPublicId,
        List<String> requestedLanguages,
        String reason,
        String requestedBy,
        RequestStatus status,
        String reviewedBy,
        String reviewNote,
        Instant createdAt,
        Instant reviewedAt
    ) {}

    /**
     * Synchronized Display + Voice render payload (DEC-04 + GAP-01 Synced Single-Call Highlight).
     */
    public record SyncedCallRender(
        String tokenNumber,
        List<String> activeLanguages,
        Map<String, String> renderedCounterLabels,
        boolean singleCallOverrideActive,
        List<String> floorDefaultLanguages
    ) {}
}
