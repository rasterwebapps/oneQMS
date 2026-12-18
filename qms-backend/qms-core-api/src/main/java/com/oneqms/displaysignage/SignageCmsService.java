package com.oneqms.displaysignage;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.displaysignage.internal.DisplaySignagePostgresRepository;
import com.oneqms.shared.QmsException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Built-In Digital Signage & Promotional Video CMS (FR-DSP-007) + <2s Emergency Broadcast Override (FR-DSP-009).
 * Enforces allowed media MIME types, HQ-locked mandatory compliance ads, muted/auto-ducked audio defaults,
 * and automatic pause of promotional videos whenever an Emergency Broadcast is active.
 */
@Service
public class SignageCmsService {

    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
        "video/mp4", "video/webm", "image/png", "image/jpeg"
    );

    public record MediaAssetView(
        long id,
        UUID publicId,
        long tenantId,
        String name,
        String mimeType,
        long sizeBytes,
        String relativeObjectKey,
        int durationSeconds
    ) {}

    public record PlaylistView(
        long id,
        UUID publicId,
        long tenantId,
        UUID sitePublicId,
        String name,
        List<UUID> mediaAssetPublicIds,
        boolean hqLocked,
        boolean audioMutedByDefault,
        boolean autoDuckDuringVoiceCall,
        int idleFullScreenTimeoutSec,
        boolean active
    ) {}

    public record EmergencyBroadcastView(
        long id,
        UUID publicId,
        long tenantId,
        UUID sitePublicId,
        Map<String, String> messageI18n,
        boolean playAudio,
        boolean active,
        String triggeredBy,
        Instant triggeredAt
    ) {}

    private final AuditLedgerService auditLedger;
    private final DisplaySignagePostgresRepository postgresRepository;
    private final com.oneqms.tenantconfig.TenantConfigService configService;
    private final org.springframework.data.redis.core.StringRedisTemplate valkeyTemplate;
    private final AtomicLong seq = new AtomicLong(1);
    private final Map<UUID, MediaAssetView> assets = new ConcurrentHashMap<>();
    private final Map<UUID, PlaylistView> playlists = new ConcurrentHashMap<>();
    private final Map<UUID, EmergencyBroadcastView> emergencies = new ConcurrentHashMap<>();

    public SignageCmsService(AuditLedgerService auditLedger) {
        this(auditLedger, null, null, null);
    }

    @Autowired
    public SignageCmsService(
        AuditLedgerService auditLedger,
        @Autowired(required = false) DisplaySignagePostgresRepository postgresRepository,
        @Autowired(required = false) com.oneqms.tenantconfig.TenantConfigService configService,
        @Autowired(required = false) org.springframework.data.redis.core.StringRedisTemplate valkeyTemplate
    ) {
        this.auditLedger = auditLedger;
        this.postgresRepository = postgresRepository;
        this.configService = configService;
        this.valkeyTemplate = valkeyTemplate;
    }

    public MediaAssetView registerMediaAsset(
        long tenantId, String name, String mimeType, long sizeBytes, String relativeObjectKey, int durationSeconds
    ) {
        if (mimeType == null || !ALLOWED_MIME_TYPES.contains(mimeType.toLowerCase())) {
            throw QmsException.badRequest("UNSUPPORTED_MEDIA_TYPE", "Allowed signage MIME types: MP4, WebM, PNG, JPEG");
        }
        if (relativeObjectKey == null || !relativeObjectKey.startsWith("tenants/" + tenantId + "/")) {
            throw QmsException.badRequest("INVALID_MEDIA_KEY", "Media object key must be tenant-prefixed (DR-008)");
        }
        UUID publicId = UUID.randomUUID();
        MediaAssetView asset = new MediaAssetView(
            seq.getAndIncrement(), publicId, tenantId, name, mimeType.toLowerCase(),
            sizeBytes, relativeObjectKey, Math.max(3, durationSeconds)
        );
        assets.put(publicId, asset);
        if (postgresRepository != null) {
            postgresRepository.insertMediaAsset(
                tenantId, publicId, null, name, asset.mimeType(), sizeBytes,
                "sha256-pending", relativeObjectKey, asset.durationSeconds(), "admin"
            );
        }
        return asset;
    }

    public PlaylistView createPlaylist(
        long tenantId,
        UUID sitePublicId,
        String name,
        List<UUID> mediaAssetIds,
        boolean hqLocked,
        Boolean audioMutedDefault,
        Boolean autoDuckDuringVoice,
        int idleTimeoutSec,
        String actorRole,
        String actorId,
        String traceId
    ) {
        if (hqLocked && !"TENANT_ADMIN".equals(actorRole) && !"PLATFORM_ADMIN".equals(actorRole)) {
            throw QmsException.forbidden("HQ_LOCK_FORBIDDEN", "Only TENANT_ADMIN or PLATFORM_ADMIN can create HQ-locked mandatory playlists");
        }
        UUID publicId = UUID.randomUUID();
        PlaylistView view = new PlaylistView(
            seq.getAndIncrement(), publicId, tenantId, sitePublicId, name,
            List.copyOf(mediaAssetIds), hqLocked,
            audioMutedDefault == null || audioMutedDefault,
            autoDuckDuringVoice == null || autoDuckDuringVoice,
            Math.max(30, idleTimeoutSec), true
        );
        playlists.put(publicId, view);
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, null, "internal", "SIGNAGE_PLAYLIST_CREATED", "SIGNAGE_PLAYLIST", publicId.toString(),
            "ALLOW", "hqLocked=" + hqLocked, traceId, Instant.now()
        ));
        return view;
    }

    public void deletePlaylist(long tenantId, UUID playlistPublicId, String actorRole, String actorId, String traceId) {
        PlaylistView existing = playlists.get(playlistPublicId);
        if (existing == null || existing.tenantId() != tenantId) {
            throw QmsException.notFound("PLAYLIST_NOT_FOUND", "Signage playlist not found");
        }
        if (existing.hqLocked() && !"TENANT_ADMIN".equals(actorRole) && !"PLATFORM_ADMIN".equals(actorRole)) {
            throw QmsException.forbidden(
                "HQ_LOCKED_PLAYLIST",
                "Site Managers cannot delete HQ-locked mandatory compliance playlists (FR-DSP-007)"
            );
        }
        playlists.remove(playlistPublicId);
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, null, "internal", "SIGNAGE_PLAYLIST_DELETED", "SIGNAGE_PLAYLIST", playlistPublicId.toString(),
            "ALLOW", "Deleted playlist " + existing.name(), traceId, Instant.now()
        ));
    }

    public EmergencyBroadcastView triggerEmergencyBroadcast(
        long tenantId, UUID sitePublicId, Map<String, String> messageI18n, boolean playAudio, String actorId, String traceId
    ) {
        UUID publicId = UUID.randomUUID();
        EmergencyBroadcastView view = new EmergencyBroadcastView(
            seq.getAndIncrement(), publicId, tenantId, sitePublicId,
            Map.copyOf(messageI18n), playAudio, true, actorId, Instant.now()
        );
        emergencies.put(publicId, view);
        String msgJson = messageI18n.entrySet().stream()
            .map(e -> "\"" + e.getKey().replace("\"", "\\\"") + "\":\"" + e.getValue().replace("\"", "\\\"") + "\"")
            .collect(java.util.stream.Collectors.joining(",", "{", "}"));
        Long resolvedSiteId = null;
        if (configService != null && sitePublicId != null) {
            try {
                resolvedSiteId = configService.requireSite(tenantId, sitePublicId).id();
            } catch (Exception ignored) {
                resolvedSiteId = null;
            }
        }
        if (postgresRepository != null && resolvedSiteId != null) {
            postgresRepository.upsertEmergencyBroadcast(
                tenantId, publicId, resolvedSiteId, msgJson, playAudio, true, actorId, view.triggeredAt(), null
            );
        }
        if (valkeyTemplate != null && resolvedSiteId != null) {
            // FR-DSP-009: <2s full-screen emergency broadcast fan-out to all displays on the site
            String channel = "tenant:" + tenantId + ":site:" + resolvedSiteId + ":display";
            String payload = "{\"eventType\":\"EMERGENCY_BROADCAST\",\"payload\":{\"active\":true,\"broadcastId\":\""
                + publicId + "\",\"messageI18n\":" + msgJson + ",\"playAudio\":" + playAudio + "}}";
            valkeyTemplate.convertAndSend(channel, payload);
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, null, "internal", "EMERGENCY_BROADCAST_TRIGGERED", "EMERGENCY_BROADCAST", publicId.toString(),
            "ALLOW", "Active emergency override pauses promotional videos", traceId, Instant.now()
        ));
        return view;
    }

    public boolean isPromotionalVideoPausedByEmergency(long tenantId, UUID sitePublicId) {
        return emergencies.values().stream()
            .anyMatch(e -> e.tenantId() == tenantId && e.sitePublicId().equals(sitePublicId) && e.active());
    }

    public EmergencyBroadcastView clearEmergencyBroadcast(long tenantId, UUID broadcastPublicId) {
        EmergencyBroadcastView existing = emergencies.get(broadcastPublicId);
        if (existing == null || existing.tenantId() != tenantId) {
            throw QmsException.notFound("EMERGENCY_NOT_FOUND", "Emergency broadcast not found");
        }
        EmergencyBroadcastView cleared = new EmergencyBroadcastView(
            existing.id(), existing.publicId(), existing.tenantId(), existing.sitePublicId(),
            existing.messageI18n(), existing.playAudio(), false, existing.triggeredBy(), existing.triggeredAt()
        );
        emergencies.put(broadcastPublicId, cleared);
        return cleared;
    }
}
