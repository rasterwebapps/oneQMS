package com.oneqms.shared;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Computes site-local business_date from authoritative UTC instants using site IANA timezone
 * and configurable daily rollover boundary (DEC-06, e.g., 00:00 or 04:00 for 24x7 hospitals).
 */
public final class BusinessDateResolver {

    private BusinessDateResolver() {}

    public static LocalDate resolveBusinessDate(Instant utcInstant, ZoneId siteZone, LocalTime rolloverTime) {
        ZonedDateTime local = utcInstant.atZone(siteZone);
        if (rolloverTime != null && local.toLocalTime().isBefore(rolloverTime)) {
            return local.toLocalDate().minusDays(1);
        }
        return local.toLocalDate();
    }

    public static Instant nextRolloverUtc(Instant utcInstant, ZoneId siteZone, LocalTime rolloverTime) {
        LocalTime boundary = rolloverTime != null ? rolloverTime : LocalTime.MIDNIGHT;
        ZonedDateTime local = utcInstant.atZone(siteZone);
        LocalDate targetDate = local.toLocalTime().isBefore(boundary)
            ? local.toLocalDate()
            : local.toLocalDate().plusDays(1);
        return ZonedDateTime.of(targetDate, boundary, siteZone).toInstant();
    }
}
