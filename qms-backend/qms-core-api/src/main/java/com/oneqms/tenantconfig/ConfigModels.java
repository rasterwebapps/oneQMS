package com.oneqms.tenantconfig;

import java.time.LocalTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Exposed immutable configuration views for sites, zones, services, and service points (counters/rooms).
 */
public final class ConfigModels {

    private ConfigModels() {}

    public enum HardwareType {
        PC_BROWSER,
        TABLET_PWA,
        HEADLESS_HOST,
        CALL_PAD_4X4,
        VIRTUAL
    }

    public enum ServicePointStatus {
        ACTIVE,
        IDLE,
        PAUSED,
        OFFLINE
    }

    public record SiteView(
        long id,
        UUID publicId,
        long tenantId,
        String code,
        String name,
        String ianaTimezone,
        LocalTime businessDayRolloverTime,
        boolean active
    ) {}

    public record ZoneView(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        String code,
        String floorNo,
        Map<String, String> namesI18n,
        boolean acceptsGlobalTokens,
        boolean active
    ) {}

    public record ServiceView(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        Long parentServiceId,
        String code,
        Map<String, String> namesI18n,
        String tokenPrefix,
        int slaWaitSec,
        int slaServiceSec,
        boolean internalHiddenOperator,
        boolean internalHiddenDisplay,
        boolean active
    ) {}

    public record ServicePointView(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        Long zoneId,
        String code,
        Map<String, String> displayNameI18n,
        HardwareType hardwareType,
        ServicePointStatus status,
        Set<Long> mappedServiceIds,
        String currentBreakReason
    ) {}
}
