package com.oneqms.tenantconfig;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.licensing.LicenseEnforcementService;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.ConfigModels.HardwareType;
import com.oneqms.tenantconfig.ConfigModels.ServicePointStatus;
import com.oneqms.tenantconfig.ConfigModels.ServicePointView;
import com.oneqms.tenantconfig.ConfigModels.ServiceView;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.ConfigModels.ZoneView;
import com.oneqms.tenantconfig.internal.TenantConfigPostgresRepository;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Dynamic multi-tenant Site, Zone, Service (including Type 1/2 internal services),
 * and Service Point (Counter/Room) configuration service (FR-CFG-001..008, FR-SVC-001..008).
 */
@Service
public class TenantConfigService {

    private final AuditLedgerService auditLedger;
    private final TenantConfigPostgresRepository postgresRepository;
    private final LicenseEnforcementService licenseEnforcement;
    private final AtomicLong seq = new AtomicLong(1);
    private final Map<UUID, SiteView> sites = new ConcurrentHashMap<>();
    private final Map<UUID, ZoneView> zones = new ConcurrentHashMap<>();
    private final Map<UUID, ServiceView> services = new ConcurrentHashMap<>();
    private final Map<UUID, ServicePointView> servicePoints = new ConcurrentHashMap<>();

    public TenantConfigService(AuditLedgerService auditLedger) {
        this(auditLedger, null, null);
    }

    public TenantConfigService(
        AuditLedgerService auditLedger,
        TenantConfigPostgresRepository postgresRepository
    ) {
        this(auditLedger, postgresRepository, null);
    }

    @Autowired
    public TenantConfigService(
        AuditLedgerService auditLedger,
        @Autowired(required = false) TenantConfigPostgresRepository postgresRepository,
        @Autowired(required = false) LicenseEnforcementService licenseEnforcement
    ) {
        this.auditLedger = auditLedger;
        this.postgresRepository = postgresRepository;
        this.licenseEnforcement = licenseEnforcement;
    }

    public SiteView createSite(
        long tenantId, String code, String name, String ianaTimezone, LocalTime rolloverTime,
        String actorId, String traceId
    ) {
        ZoneId.of(ianaTimezone); // validate IANA timezone
        if (licenseEnforcement != null) {
            int activeSites = (int) listSites(tenantId).stream().filter(SiteView::active).count();
            licenseEnforcement.assertCanProvisionSiteForTenant(tenantId, activeSites);
        }
        UUID publicId = UUID.randomUUID();
        SiteView site = new SiteView(
            seq.getAndIncrement(), publicId, tenantId, code, name,
            ianaTimezone, rolloverTime != null ? rolloverTime : LocalTime.MIDNIGHT, true
        );
        if (postgresRepository != null) {
            long dbId = postgresRepository.insertSite(site);
            site = new SiteView(dbId, publicId, tenantId, code, name, site.ianaTimezone(), site.businessDayRolloverTime(), true);
        }
        sites.put(publicId, site);
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, null, "internal", "SITE_CREATED", "SITE", publicId.toString(),
            "ALLOW", "Site " + code + " created", traceId, Instant.now()
        ));
        return site;
    }

    public ZoneView createZone(
        long tenantId, UUID sitePublicId, String code, String floorNo,
        Map<String, String> namesI18n, boolean acceptsGlobalTokens
    ) {
        SiteView site = requireSite(tenantId, sitePublicId);
        UUID publicId = UUID.randomUUID();
        ZoneView zone = new ZoneView(
            seq.getAndIncrement(), publicId, tenantId, site.id(), code, floorNo,
            Map.copyOf(namesI18n), acceptsGlobalTokens, true
        );
        if (postgresRepository != null) {
            long dbId = postgresRepository.insertZone(zone);
            zone = new ZoneView(dbId, publicId, tenantId, site.id(), code, floorNo, zone.namesI18n(), acceptsGlobalTokens, true);
        }
        zones.put(publicId, zone);
        return zone;
    }

    public ServiceView createService(
        long tenantId, UUID sitePublicId, Long parentServiceId, String code,
        Map<String, String> namesI18n, String tokenPrefix,
        int slaWaitSec, int slaServiceSec,
        boolean internalHiddenOperator, boolean internalHiddenDisplay
    ) {
        SiteView site = requireSite(tenantId, sitePublicId);
        UUID publicId = UUID.randomUUID();
        ServiceView service = new ServiceView(
            seq.getAndIncrement(), publicId, tenantId, site.id(), parentServiceId, code,
            Map.copyOf(namesI18n), tokenPrefix, slaWaitSec, slaServiceSec,
            internalHiddenOperator, internalHiddenDisplay, true
        );
        if (postgresRepository != null) {
            long dbId = postgresRepository.insertService(service);
            service = new ServiceView(
                dbId, publicId, tenantId, site.id(), parentServiceId, code,
                service.namesI18n(), tokenPrefix, slaWaitSec, slaServiceSec,
                internalHiddenOperator, internalHiddenDisplay, true
            );
        }
        services.put(publicId, service);
        return service;
    }

    public ServicePointView createServicePoint(
        long tenantId, UUID sitePublicId, Long zoneId, String code,
        Map<String, String> displayNameI18n, HardwareType hardwareType, Set<Long> mappedServiceIds
    ) {
        SiteView site = requireSite(tenantId, sitePublicId);
        UUID publicId = UUID.randomUUID();
        ServicePointStatus initialStatus = hardwareType == HardwareType.HEADLESS_HOST
            ? ServicePointStatus.ACTIVE
            : ServicePointStatus.OFFLINE;
        if (licenseEnforcement != null && initialStatus == ServicePointStatus.ACTIVE) {
            int activeSps = countActiveServicePointsForTenant(tenantId, site.id());
            licenseEnforcement.assertCanActivateServicePointForTenant(tenantId, activeSps);
        }
        ServicePointView sp = new ServicePointView(
            seq.getAndIncrement(), publicId, tenantId, site.id(), zoneId, code,
            Map.copyOf(displayNameI18n), hardwareType, initialStatus,
            Set.copyOf(mappedServiceIds), null
        );
        if (postgresRepository != null) {
            long dbId = postgresRepository.insertServicePoint(sp);
            sp = new ServicePointView(
                dbId, publicId, tenantId, site.id(), zoneId, code,
                sp.displayNameI18n(), hardwareType, initialStatus, sp.mappedServiceIds(), null
            );
        }
        servicePoints.put(publicId, sp);
        return sp;
    }

    public ServicePointView updateServicePointStatus(
        long tenantId, UUID spPublicId, ServicePointStatus newStatus, String breakReason
    ) {
        ServicePointView existing = requireServicePoint(tenantId, spPublicId);
        if (newStatus == ServicePointStatus.PAUSED && (breakReason == null || breakReason.isBlank())) {
            throw QmsException.badRequest("BREAK_REASON_REQUIRED", "Pausing a counter requires a mandatory break reason (FR-OPR-006)");
        }
        boolean becomingActive = (newStatus == ServicePointStatus.ACTIVE || newStatus == ServicePointStatus.IDLE)
            && (existing.status() != ServicePointStatus.ACTIVE && existing.status() != ServicePointStatus.IDLE);
        if (licenseEnforcement != null && becomingActive) {
            int activeSps = countActiveServicePointsForTenant(tenantId, existing.siteId());
            licenseEnforcement.assertCanActivateServicePointForTenant(tenantId, activeSps);
        }
        ServicePointView updated = new ServicePointView(
            existing.id(), existing.publicId(), existing.tenantId(), existing.siteId(), existing.zoneId(),
            existing.code(), existing.displayNameI18n(), existing.hardwareType(), newStatus,
            existing.mappedServiceIds(), newStatus == ServicePointStatus.PAUSED ? breakReason : null
        );
        servicePoints.put(spPublicId, updated);
        if (postgresRepository != null) {
            postgresRepository.updateServicePointStatus(tenantId, existing.id(), newStatus.name());
        }
        return updated;
    }

    public boolean isGlobalTokenEntitled(long tenantId) {
        if (postgresRepository != null) {
            return postgresRepository.isGlobalTokenEntitled(tenantId);
        }
        return true;
    }

    public SiteView requireSite(long tenantId, UUID sitePublicId) {
        SiteView site = sites.get(sitePublicId);
        if (site == null && postgresRepository != null) {
            site = postgresRepository.findSiteByPublicId(tenantId, sitePublicId).orElse(null);
            if (site != null) {
                sites.put(sitePublicId, site);
            }
        }
        if (site == null || site.tenantId() != tenantId) {
            throw QmsException.notFound("SITE_NOT_FOUND", "Site not found");
        }
        return site;
    }

    public ServiceView requireActiveService(long tenantId, long siteId, UUID servicePublicId) {
        ServiceView svc = services.get(servicePublicId);
        if (svc == null && postgresRepository != null) {
            svc = postgresRepository.findServiceByPublicId(tenantId, siteId, servicePublicId).orElse(null);
            if (svc != null) {
                services.put(servicePublicId, svc);
            }
        }
        if (svc == null || svc.tenantId() != tenantId || svc.siteId() != siteId) {
            throw QmsException.notFound("SERVICE_NOT_FOUND", "Service not found");
        }
        if (!svc.active()) {
            throw QmsException.unprocessable("SERVICE_INACTIVE", "Service " + svc.code() + " is inactive");
        }
        return svc;
    }

    public ServiceView findServiceById(long tenantId, long serviceId) {
        return services.values().stream()
            .filter(s -> s.tenantId() == tenantId && s.id() == serviceId)
            .findFirst()
            .or(() -> {
                if (postgresRepository == null) {
                    return java.util.Optional.empty();
                }
                var loaded = postgresRepository.findServiceById(tenantId, serviceId);
                loaded.ifPresent(s -> services.put(s.publicId(), s));
                return loaded;
            })
            .orElseThrow(() -> QmsException.notFound("SERVICE_NOT_FOUND", "Service not found"));
    }

    public ServicePointView requireServicePoint(long tenantId, UUID spPublicId) {
        ServicePointView sp = servicePoints.get(spPublicId);
        if (sp == null && postgresRepository != null) {
            sp = postgresRepository.findServicePointByPublicId(tenantId, spPublicId).orElse(null);
            if (sp != null) {
                servicePoints.put(spPublicId, sp);
            }
        }
        if (sp == null || sp.tenantId() != tenantId) {
            throw QmsException.notFound("SERVICE_POINT_NOT_FOUND", "Service point not found");
        }
        return sp;
    }

    public List<ServicePointView> listActiveServicePointsForService(long tenantId, long siteId, long serviceId) {
        if (postgresRepository != null && servicePoints.values().stream().noneMatch(sp -> sp.tenantId() == tenantId && sp.siteId() == siteId)) {
            postgresRepository.findServicePointsBySite(tenantId, siteId).forEach(sp -> servicePoints.put(sp.publicId(), sp));
        }
        return servicePoints.values().stream()
            .filter(sp -> sp.tenantId() == tenantId
                && sp.siteId() == siteId
                && (sp.status() == ServicePointStatus.ACTIVE || sp.status() == ServicePointStatus.IDLE)
                && sp.mappedServiceIds().contains(serviceId))
            .toList();
    }

    public List<SiteView> listSites(long tenantId) {
        if (postgresRepository != null) {
            List<SiteView> dbSites = postgresRepository.findSitesByTenant(tenantId);
            if (!dbSites.isEmpty()) {
                dbSites.forEach(s -> sites.put(s.publicId(), s));
                return dbSites;
            }
        }
        return sites.values().stream().filter(s -> s.tenantId() == tenantId).toList();
    }

    private int countActiveServicePointsForTenant(long tenantId, long siteId) {
        if (postgresRepository != null) {
            postgresRepository.findServicePointsBySite(tenantId, siteId)
                .forEach(sp -> servicePoints.put(sp.publicId(), sp));
        }
        return (int) servicePoints.values().stream()
            .filter(sp -> sp.tenantId() == tenantId
                && (sp.status() == ServicePointStatus.ACTIVE || sp.status() == ServicePointStatus.IDLE))
            .count();
    }

    public List<ZoneView> listZones(long tenantId, UUID sitePublicId) {
        SiteView site = requireSite(tenantId, sitePublicId);
        if (postgresRepository != null) {
            List<ZoneView> dbZones = postgresRepository.findZonesBySite(tenantId, site.id());
            if (!dbZones.isEmpty()) {
                dbZones.forEach(z -> zones.put(z.publicId(), z));
                return dbZones;
            }
        }
        return zones.values().stream()
            .filter(z -> z.tenantId() == tenantId && z.siteId() == site.id())
            .toList();
    }

    public List<ServiceView> listServices(long tenantId, UUID sitePublicId) {
        SiteView site = requireSite(tenantId, sitePublicId);
        if (postgresRepository != null) {
            List<ServiceView> dbServices = postgresRepository.findServicesBySite(tenantId, site.id());
            if (!dbServices.isEmpty()) {
                dbServices.forEach(s -> services.put(s.publicId(), s));
                return dbServices;
            }
        }
        return services.values().stream()
            .filter(s -> s.tenantId() == tenantId && s.siteId() == site.id())
            .toList();
    }

    public List<ServicePointView> listServicePoints(long tenantId, UUID sitePublicId) {
        SiteView site = requireSite(tenantId, sitePublicId);
        if (postgresRepository != null) {
            List<ServicePointView> dbPoints = postgresRepository.findServicePointsBySite(tenantId, site.id());
            if (!dbPoints.isEmpty()) {
                dbPoints.forEach(sp -> servicePoints.put(sp.publicId(), sp));
                return dbPoints;
            }
        }
        return servicePoints.values().stream()
            .filter(sp -> sp.tenantId() == tenantId && sp.siteId() == site.id())
            .toList();
    }
}
