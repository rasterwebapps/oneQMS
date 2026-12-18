package com.oneqms.displaysignage;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.displaysignage.DisplayModels.CounterSection;
import com.oneqms.displaysignage.DisplayModels.DisplayLanguageRequestView;
import com.oneqms.displaysignage.DisplayModels.DisplayUnitView;
import com.oneqms.displaysignage.DisplayModels.LayoutPreset;
import com.oneqms.displaysignage.DisplayModels.Orientation;
import com.oneqms.displaysignage.DisplayModels.ProtocolProfile;
import com.oneqms.displaysignage.DisplayModels.RequestStatus;
import com.oneqms.displaysignage.DisplayModels.SplitRatio;
import com.oneqms.displaysignage.DisplayModels.SyncedCallRender;
import com.oneqms.displaysignage.internal.DisplaySignagePostgresRepository;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.TenantConfigService;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Manages per-TDU multi-section counter layouts, unified synchronized Display+Voice languages (DEC-04),
 * Operator language change requests -> 1-click Manager approval (FR-OPR-011, FR-MGR-010),
 * and GAP-01 Synced Single-Call Highlight resolution with zero-error English fallback.
 */
@Service
public class DisplayManagementService {

    private final TenantConfigService configService;
    private final AuditLedgerService auditLedger;
    private final DisplaySignagePostgresRepository postgresRepository;
    private final AtomicLong seq = new AtomicLong(1);
    private final Map<UUID, DisplayUnitView> displays = new ConcurrentHashMap<>();
    private final Map<UUID, DisplayLanguageRequestView> languageRequests = new ConcurrentHashMap<>();

    public DisplayManagementService(TenantConfigService configService, AuditLedgerService auditLedger) {
        this(configService, auditLedger, null);
    }

    @Autowired
    public DisplayManagementService(
        TenantConfigService configService,
        AuditLedgerService auditLedger,
        @Autowired(required = false) DisplaySignagePostgresRepository postgresRepository
    ) {
        this.configService = configService;
        this.auditLedger = auditLedger;
        this.postgresRepository = postgresRepository;
    }

    public DisplayUnitView createDisplay(
        long tenantId,
        UUID sitePublicId,
        String code,
        String name,
        LayoutPreset layoutPreset,
        SplitRatio splitRatio,
        Orientation orientation,
        ProtocolProfile protocolProfile,
        List<String> syncedLanguages,
        int rowsPerPage,
        int paginationSeconds,
        List<CounterSection> sections,
        Map<String, String> tickerTextI18n,
        String actorId,
        String traceId
    ) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        List<String> safeLanguages = normalizeLanguagesWithEnglishFallback(syncedLanguages);
        UUID publicId = UUID.randomUUID();
        long displayId = seq.getAndIncrement();
        LayoutPreset effectivePreset = layoutPreset != null ? layoutPreset : LayoutPreset.SPLIT_LEFT_TOKENS_RIGHT_VIDEO;
        SplitRatio effectiveSplit = splitRatio != null ? splitRatio : SplitRatio.RATIO_65_35;
        Orientation effectiveOrientation = orientation != null ? orientation : Orientation.LANDSCAPE_16_9;
        ProtocolProfile effectiveProfile = protocolProfile != null ? protocolProfile : ProtocolProfile.FULL_WEB;
        if (postgresRepository != null) {
            displayId = postgresRepository.upsertDisplayUnit(
                tenantId, publicId, site.id(), code, name,
                effectivePreset.name(), effectiveSplit.name(),
                effectiveOrientation.name(), effectiveProfile.name(), safeLanguages
            );
        }
        DisplayUnitView display = new DisplayUnitView(
            displayId,
            publicId,
            tenantId,
            site.id(),
            code,
            name,
            effectivePreset,
            effectiveSplit,
            effectiveOrientation,
            effectiveProfile,
            safeLanguages,
            Math.max(1, rowsPerPage),
            Math.max(3, paginationSeconds),
            sections != null ? List.copyOf(sections) : List.of(),
            tickerTextI18n != null ? Map.copyOf(tickerTextI18n) : Map.of(),
            1L
        );
        displays.put(publicId, display);
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, null, "internal", "DISPLAY_CREATED", "DISPLAY_UNIT", publicId.toString(),
            "ALLOW", "Created TDU " + code + " with languages " + safeLanguages, traceId, Instant.now()
        ));
        return display;
    }

    /**
     * Direct per-TDU language update for TENANT_ADMIN / SITE_MANAGER (zero cross-floor impact, AC-25).
     */
    public DisplayUnitView updateDisplayLanguagesDirect(
        long tenantId, UUID displayPublicId, List<String> newLanguages, String actorId, String reason, String traceId
    ) {
        DisplayUnitView existing = requireDisplay(tenantId, displayPublicId);
        List<String> safeLanguages = normalizeLanguagesWithEnglishFallback(newLanguages);
        DisplayUnitView updated = new DisplayUnitView(
            existing.id(), existing.publicId(), existing.tenantId(), existing.siteId(),
            existing.code(), existing.name(), existing.layoutPreset(), existing.splitRatio(),
            existing.orientation(), existing.protocolProfile(), safeLanguages,
            existing.rowsPerPage(), existing.paginationSeconds(), existing.sections(),
            existing.tickerTextI18n(), existing.version() + 1
        );
        displays.put(displayPublicId, updated);
        if (postgresRepository != null) {
            postgresRepository.upsertDisplayUnit(
                tenantId, updated.publicId(), updated.siteId(), updated.code(), updated.name(),
                updated.layoutPreset().name(), updated.splitRatio().name(),
                updated.orientation().name(), updated.protocolProfile().name(), safeLanguages
            );
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, null, "internal", "DISPLAY_LANGUAGES_UPDATED", "DISPLAY_UNIT", displayPublicId.toString(),
            "ALLOW", "Updated TDU " + existing.code() + " languages -> " + safeLanguages + " (" + reason + ")",
            traceId, Instant.now()
        ));
        return updated;
    }

    /**
     * Operator submits a Display Language Change Request for 1-click Manager/Admin approval (FR-OPR-011).
     */
    public DisplayLanguageRequestView submitLanguageChangeRequest(
        long tenantId, UUID displayPublicId, List<String> requestedLanguages,
        String reason, String operatorId, String traceId
    ) {
        DisplayUnitView display = requireDisplay(tenantId, displayPublicId);
        List<String> safeLanguages = normalizeLanguagesWithEnglishFallback(requestedLanguages);
        UUID reqPublicId = UUID.randomUUID();
        DisplayLanguageRequestView req = new DisplayLanguageRequestView(
            seq.getAndIncrement(), reqPublicId, tenantId, display.siteId(), displayPublicId,
            safeLanguages, reason, operatorId, RequestStatus.PENDING, null, null, Instant.now(), null
        );
        languageRequests.put(reqPublicId, req);
        if (postgresRepository != null) {
            postgresRepository.upsertLanguageRequest(
                tenantId, reqPublicId, display.siteId(), display.id(),
                safeLanguages, reason, operatorId, RequestStatus.PENDING.name(), null
            );
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, operatorId, null, "internal", "DISPLAY_LANGUAGE_REQUEST_SUBMITTED",
            "DISPLAY_LANGUAGE_REQUEST", reqPublicId.toString(),
            "ALLOW", "Requested " + safeLanguages + " for TDU " + display.code(), traceId, Instant.now()
        ));
        return req;
    }

    public List<DisplayLanguageRequestView> listPendingLanguageRequests(long tenantId) {
        if (postgresRepository != null) {
            List<DisplaySignagePostgresRepository.LanguageRequestRow> dbRows =
                postgresRepository.findPendingLanguageRequests(tenantId);
            List<DisplayLanguageRequestView> hydrated = dbRows.stream().map(this::fromLanguageRequestRow).toList();
            hydrated.forEach(r -> languageRequests.put(r.publicId(), r));
            if (!hydrated.isEmpty()) {
                return hydrated;
            }
        }
        return languageRequests.values().stream()
            .filter(r -> r.tenantId() == tenantId && r.status() == RequestStatus.PENDING)
            .toList();
    }

    /**
     * 1-click Manager/Admin approval or rejection (FR-MGR-010, AC-25).
     */
    public DisplayLanguageRequestView reviewLanguageChangeRequest(
        long tenantId, UUID requestPublicId, boolean approve, String reviewNote, String reviewerId, String traceId
    ) {
        DisplayLanguageRequestView existing = languageRequests.get(requestPublicId);
        if (existing == null && postgresRepository != null) {
            listPendingLanguageRequests(tenantId);
            existing = languageRequests.get(requestPublicId);
        }
        if (existing == null || existing.tenantId() != tenantId) {
            throw QmsException.notFound("LANGUAGE_REQUEST_NOT_FOUND", "Display language change request not found");
        }
        if (existing.status() != RequestStatus.PENDING) {
            throw QmsException.conflict("REQUEST_ALREADY_REVIEWED", "Request already " + existing.status());
        }

        RequestStatus newStatus = approve ? RequestStatus.APPROVED : RequestStatus.REJECTED;
        DisplayLanguageRequestView reviewed = new DisplayLanguageRequestView(
            existing.id(), existing.publicId(), existing.tenantId(), existing.siteId(),
            existing.displayPublicId(), existing.requestedLanguages(), existing.reason(),
            existing.requestedBy(), newStatus, reviewerId, reviewNote, existing.createdAt(), Instant.now()
        );
        languageRequests.put(requestPublicId, reviewed);
        if (postgresRepository != null) {
            DisplayUnitView display = displays.get(existing.displayPublicId());
            if (display != null) {
                postgresRepository.upsertLanguageRequest(
                    tenantId, requestPublicId, existing.siteId(), display.id(),
                    existing.requestedLanguages(), existing.reason(), existing.requestedBy(),
                    newStatus.name(), reviewerId
                );
            }
        }

        if (approve) {
            updateDisplayLanguagesDirect(
                tenantId, existing.displayPublicId(), existing.requestedLanguages(),
                reviewerId, "Approved operator request " + requestPublicId, traceId
            );
        }
        return reviewed;
    }

    /**
     * Resolves Display + Voice synchronized rendering for a token call (DEC-04 + GAP-01).
     * When Operator supplies an overrideLanguage, the active "Now Calling" highlight card AND voice
     * BOTH render in overrideLanguage (with zero-error English fallback), while floor defaults remain untouched.
     */
    public SyncedCallRender resolveSyncedCallRender(
        long tenantId,
        UUID displayPublicId,
        String tokenNumber,
        Map<String, String> counterLabelsI18n,
        String overrideLanguage
    ) {
        DisplayUnitView display = requireDisplay(tenantId, displayPublicId);
        boolean overrideActive = overrideLanguage != null && !overrideLanguage.isBlank();
        List<String> activeLangs = overrideActive
            ? List.of(overrideLanguage.trim().toLowerCase())
            : display.syncedLanguages();

        String englishFallback = counterLabelsI18n != null
            ? counterLabelsI18n.getOrDefault("en", "Counter")
            : "Counter";

        Map<String, String> rendered = new LinkedHashMap<>();
        for (String lang : activeLangs) {
            String label = (counterLabelsI18n != null) ? counterLabelsI18n.get(lang) : null;
            rendered.put(lang, (label != null && !label.isBlank()) ? label : englishFallback);
        }

        return new SyncedCallRender(
            tokenNumber,
            activeLangs,
            rendered,
            overrideActive,
            display.syncedLanguages()
        );
    }

    public DisplayUnitView requireDisplay(long tenantId, UUID displayPublicId) {
        DisplayUnitView display = displays.get(displayPublicId);
        if (display == null && postgresRepository != null) {
            display = postgresRepository.findDisplayByPublicId(tenantId, displayPublicId)
                .map(this::fromDisplayRow)
                .orElse(null);
            if (display != null) {
                displays.put(display.publicId(), display);
            }
        }
        if (display == null || display.tenantId() != tenantId) {
            throw QmsException.notFound("DISPLAY_NOT_FOUND", "Display unit not found");
        }
        return display;
    }

    public List<DisplayUnitView> listDisplaysForSite(long tenantId, UUID sitePublicId) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        if (postgresRepository != null) {
            List<DisplayUnitView> dbDisplays = postgresRepository.findDisplaysBySite(tenantId, site.id())
                .stream().map(this::fromDisplayRow).toList();
            dbDisplays.forEach(d -> displays.put(d.publicId(), d));
            if (!dbDisplays.isEmpty()) {
                return dbDisplays;
            }
        }
        return displays.values().stream()
            .filter(d -> d.tenantId() == tenantId && d.siteId() == site.id())
            .toList();
    }

    private DisplayUnitView fromDisplayRow(DisplaySignagePostgresRepository.DisplayRow row) {
        return new DisplayUnitView(
            row.id(),
            row.publicId(),
            row.tenantId(),
            row.siteId(),
            row.code(),
            row.name(),
            parseEnum(LayoutPreset.class, row.layoutPreset(), LayoutPreset.SPLIT_LEFT_TOKENS_RIGHT_VIDEO),
            parseEnum(SplitRatio.class, row.splitRatio(), SplitRatio.RATIO_65_35),
            parseEnum(Orientation.class, row.orientation(), Orientation.LANDSCAPE_16_9),
            parseEnum(ProtocolProfile.class, row.protocolProfile(), ProtocolProfile.FULL_WEB),
            normalizeLanguagesWithEnglishFallback(parseJsonStringArray(row.languagesJson())),
            8,
            6,
            List.of(),
            Map.of(),
            row.version()
        );
    }

    private DisplayLanguageRequestView fromLanguageRequestRow(DisplaySignagePostgresRepository.LanguageRequestRow row) {
        return new DisplayLanguageRequestView(
            row.id(),
            row.publicId(),
            row.tenantId(),
            row.siteId(),
            row.displayPublicId(),
            normalizeLanguagesWithEnglishFallback(parseJsonStringArray(row.requestedLanguagesJson())),
            row.reason(),
            row.requestedBy(),
            parseEnum(RequestStatus.class, row.status(), RequestStatus.PENDING),
            row.reviewedBy(),
            null,
            row.createdAt(),
            row.reviewedAt()
        );
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String value, E fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private static List<String> parseJsonStringArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of("en");
        }
        String trimmed = json.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            return List.of("en");
        }
        return java.util.Arrays.stream(trimmed.split(","))
            .map(s -> s.trim().replaceAll("^\"|\"$", ""))
            .filter(s -> !s.isBlank())
            .toList();
    }

    private List<String> normalizeLanguagesWithEnglishFallback(List<String> languages) {
        if (languages == null || languages.isEmpty()) {
            return List.of("en");
        }
        List<String> cleaned = languages.stream()
            .filter(l -> l != null && !l.isBlank())
            .map(l -> l.trim().toLowerCase())
            .distinct()
            .toList();
        return cleaned.isEmpty() ? List.of("en") : cleaned;
    }
}
