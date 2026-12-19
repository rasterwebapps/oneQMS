package com.oneqms.devicefleet;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.devicefleet.internal.DeviceFleetPostgresRepository;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.TenantConfigService;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Device Fleet Registry, RFC 8628 Pairing, Pre-Provisioned Custom Embedded SoC Credentials (GAP-04),
 * and Real-Time Printer/Hardware Fault Telemetry (PAPER_LOW/OUT/JAM/COVER_OPEN, AC-20).
 */
@Service
public class DeviceFleetService {

    private static final Set<String> ALERT_EVENTS = Set.of(
        "PAPER_LOW", "PAPER_OUT", "PAPER_JAM", "COVER_OPEN", "DEVICE_FAULT", "OFFLINE"
    );

    public enum DeviceType {
        KIOSK, MASTER_DISPLAY, COUNTER_DISPLAY, SOC_LED, CALL_PAD, PRINT_AGENT
    }

    public enum ProvisioningMode {
        RFC8628_PAIRING, PRE_PROVISIONED_SOC
    }

    public enum DeviceStatus {
        PENDING_PAIRING, ACTIVE, OFFLINE, REVOKED
    }

    public record DeviceView(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        UUID displayUnitPublicId,
        DeviceType deviceType,
        ProvisioningMode provisioningMode,
        String pairingCode,
        String name,
        DeviceStatus status,
        Instant lastHeartbeatAt
    ) {}

    public record TelemetryAlert(
        UUID devicePublicId,
        long tenantId,
        long siteId,
        String eventCode,
        String severity,
        Map<String, Object> details,
        Instant recordedAt
    ) {}

    private final TenantConfigService configService;
    private final AuditLedgerService auditLedger;
    private final DeviceFleetPostgresRepository postgresRepository;
    private final StringRedisTemplate valkeyTemplate;
    private final SecureRandom random = new SecureRandom();
    private final AtomicLong seq = new AtomicLong(1);
    private final Map<UUID, DeviceView> devices = new ConcurrentHashMap<>();
    private final List<TelemetryAlert> activeAlerts = new CopyOnWriteArrayList<>();

    public DeviceFleetService(TenantConfigService configService, AuditLedgerService auditLedger) {
        this(configService, auditLedger, null, null);
    }

    @Autowired
    public DeviceFleetService(
        TenantConfigService configService,
        AuditLedgerService auditLedger,
        @Autowired(required = false) DeviceFleetPostgresRepository postgresRepository,
        @Autowired(required = false) StringRedisTemplate valkeyTemplate
    ) {
        this.configService = configService;
        this.auditLedger = auditLedger;
        this.postgresRepository = postgresRepository;
        this.valkeyTemplate = valkeyTemplate;
    }

    public DeviceView registerDevice(
        long tenantId, UUID sitePublicId, UUID displayUnitPublicId, DeviceType type,
        ProvisioningMode mode, String name, String actorId, String traceId
    ) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        UUID publicId = UUID.randomUUID();
        boolean preProvisioned = mode == ProvisioningMode.PRE_PROVISIONED_SOC;
        String pairingCode = preProvisioned ? null : String.format("%06d", random.nextInt(1_000_000));
        DeviceStatus initialStatus = preProvisioned ? DeviceStatus.ACTIVE : DeviceStatus.PENDING_PAIRING;

        ProvisioningMode effectiveMode = mode != null ? mode : ProvisioningMode.RFC8628_PAIRING;
        long deviceId = seq.getAndIncrement();
        if (postgresRepository != null) {
            deviceId = postgresRepository.upsertDevice(
                tenantId, publicId, site.id(), type.name(),
                effectiveMode.name(), pairingCode, name, initialStatus.name(), null
            );
        }
        DeviceView device = new DeviceView(
            deviceId, publicId, tenantId, site.id(), displayUnitPublicId,
            type, effectiveMode,
            pairingCode, name, initialStatus, null
        );
        devices.put(publicId, device);
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, publicId.toString(), "internal", "DEVICE_REGISTERED", "DEVICE", publicId.toString(),
            "ALLOW", "Mode=" + device.provisioningMode() + " status=" + initialStatus, traceId, Instant.now()
        ));
        return device;
    }

    public DeviceView approvePairing(long tenantId, UUID devicePublicId, String pairingCode, String actorId, String traceId) {
        DeviceView existing = requireDevice(tenantId, devicePublicId);
        if (existing.status() == DeviceStatus.REVOKED) {
            throw QmsException.conflict("DEVICE_REVOKED", "Revoked device cannot be paired");
        }
        if (existing.pairingCode() == null || !existing.pairingCode().equals(pairingCode)) {
            throw QmsException.badRequest("INVALID_PAIRING_CODE", "Pairing code mismatch");
        }
        DeviceView paired = new DeviceView(
            existing.id(), existing.publicId(), existing.tenantId(), existing.siteId(),
            existing.displayUnitPublicId(), existing.deviceType(), existing.provisioningMode(),
            null, existing.name(), DeviceStatus.ACTIVE, Instant.now()
        );
        devices.put(devicePublicId, paired);
        if (postgresRepository != null) {
            postgresRepository.upsertDevice(
                tenantId, paired.publicId(), paired.siteId(), paired.deviceType().name(),
                paired.provisioningMode().name(), null, paired.name(), paired.status().name(), paired.lastHeartbeatAt()
            );
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, devicePublicId.toString(), "internal", "DEVICE_PAIRED", "DEVICE", devicePublicId.toString(),
            "ALLOW", "RFC 8628 pairing approved", traceId, Instant.now()
        ));
        return paired;
    }

    public TelemetryAlert recordTelemetry(
        long tenantId, UUID devicePublicId, String eventCode, Map<String, Object> details
    ) {
        DeviceView existing = requireDevice(tenantId, devicePublicId);
        if (existing.status() == DeviceStatus.REVOKED) {
            throw QmsException.forbidden("DEVICE_REVOKED", "Revoked device cannot publish telemetry");
        }
        Instant now = Instant.now();
        DeviceView touched = new DeviceView(
            existing.id(), existing.publicId(), existing.tenantId(), existing.siteId(),
            existing.displayUnitPublicId(), existing.deviceType(), existing.provisioningMode(),
            existing.pairingCode(), existing.name(), existing.status(), now
        );
        devices.put(devicePublicId, touched);

        String code = eventCode != null ? eventCode.toUpperCase() : "HEARTBEAT";
        String severity = switch (code) {
            case "PAPER_OUT", "PAPER_JAM", "DEVICE_FAULT", "OFFLINE" -> "CRITICAL";
            case "PAPER_LOW", "COVER_OPEN" -> "WARN";
            default -> "INFO";
        };
        TelemetryAlert alert = new TelemetryAlert(
            devicePublicId, tenantId, existing.siteId(), code, severity,
            details != null ? Map.copyOf(details) : Map.of(), now
        );
        if (postgresRepository != null) {
            long dbDeviceId = postgresRepository.upsertDevice(
                tenantId, touched.publicId(), touched.siteId(), touched.deviceType().name(),
                touched.provisioningMode().name(), touched.pairingCode(), touched.name(),
                touched.status().name(), now
            );
            postgresRepository.insertTelemetry(tenantId, dbDeviceId, code, severity, toJson(alert.details()));
        }
        if (ALERT_EVENTS.contains(code)) {
            activeAlerts.add(alert);
            while (activeAlerts.size() > 1000) {
                activeAlerts.remove(0);
            }
        }
        return alert;
    }

    public DeviceView revokeDevice(long tenantId, UUID devicePublicId, String actorId, String reason, String traceId) {
        DeviceView existing = requireDevice(tenantId, devicePublicId);
        DeviceView revoked = new DeviceView(
            existing.id(), existing.publicId(), existing.tenantId(), existing.siteId(),
            existing.displayUnitPublicId(), existing.deviceType(), existing.provisioningMode(),
            null, existing.name(), DeviceStatus.REVOKED, existing.lastHeartbeatAt()
        );
        devices.put(devicePublicId, revoked);
        if (postgresRepository != null) {
            postgresRepository.upsertDevice(
                tenantId, revoked.publicId(), revoked.siteId(), revoked.deviceType().name(),
                revoked.provisioningMode().name(), null, revoked.name(),
                revoked.status().name(), revoked.lastHeartbeatAt()
            );
        }
        if (valkeyTemplate != null) {
            // AC-13: Immediate <=10s WebSocket session teardown for revoked devices
            valkeyTemplate.convertAndSend("qms:revocations", "DEVICE_REVOKED:" + tenantId + ":" + devicePublicId);
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, devicePublicId.toString(), "internal", "DEVICE_REVOKED", "DEVICE", devicePublicId.toString(),
            "ALLOW", reason, traceId, Instant.now()
        ));
        return revoked;
    }

    private static String toJson(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return "{}";
        }
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : details.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            String k = String.valueOf(e.getKey()).replace("\\", "\\\\").replace("\"", "\\\"");
            String v = String.valueOf(e.getValue()).replace("\\", "\\\\").replace("\"", "\\\"");
            sb.append('"').append(k).append("\":\"").append(v).append('"');
        }
        return sb.append('}').toString();
    }

    public List<TelemetryAlert> activeAlertsForTenant(long tenantId) {
        return activeAlerts.stream().filter(a -> a.tenantId() == tenantId).toList();
    }

    private DeviceView requireDevice(long tenantId, UUID devicePublicId) {
        DeviceView d = devices.get(devicePublicId);
        if (d == null && postgresRepository != null) {
            d = postgresRepository.findDeviceByPublicId(tenantId, devicePublicId)
                .map(this::fromRow)
                .orElse(null);
            if (d != null) {
                devices.put(d.publicId(), d);
            }
        }
        if (d == null || d.tenantId() != tenantId) {
            throw QmsException.notFound("DEVICE_NOT_FOUND", "Device not found");
        }
        return d;
    }

    private DeviceView fromRow(DeviceFleetPostgresRepository.DeviceRow row) {
        return new DeviceView(
            row.id(),
            row.publicId(),
            row.tenantId(),
            row.siteId(),
            null,
            DeviceType.valueOf(row.deviceType()),
            ProvisioningMode.valueOf(row.provisioningMode()),
            row.pairingCode(),
            row.name(),
            DeviceStatus.valueOf(row.status()),
            row.lastHeartbeatAt()
        );
    }
}
