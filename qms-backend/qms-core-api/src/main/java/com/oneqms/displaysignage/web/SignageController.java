package com.oneqms.displaysignage.web;

import com.oneqms.displaysignage.SignageCmsService;
import com.oneqms.displaysignage.SignageCmsService.EmergencyBroadcastView;
import com.oneqms.displaysignage.SignageCmsService.PlaylistView;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Promotional Video Signage CMS & Emergency Broadcast Override API (FR-DSP-007, FR-DSP-009).
 */
@RestController
@RequestMapping("/api/v1")
public class SignageController {

    private final SignageCmsService signageService;

    public SignageController(SignageCmsService signageService) {
        this.signageService = signageService;
    }

    public record CreatePlaylistRequest(
        UUID siteId,
        @NotBlank String name,
        @NotEmpty List<UUID> mediaAssetIds,
        Boolean hqLocked,
        Boolean audioMutedDefault,
        Boolean autoDuckDuringVoice,
        Integer idleFullScreenTimeoutSec
    ) {}

    public record TriggerEmergencyRequest(
        @NotNull UUID siteId,
        @NotEmpty Map<String, String> messageI18n,
        Boolean playAudio
    ) {}

    @PostMapping("/signage/playlists")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public PlaylistView createPlaylist(@Valid @RequestBody CreatePlaylistRequest req, Authentication auth) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        String role = resolveTopRole(auth);
        return signageService.createPlaylist(
            TenantContext.requireTenantId(), req.siteId(), req.name(), req.mediaAssetIds(),
            Boolean.TRUE.equals(req.hqLocked()), req.audioMutedDefault(), req.autoDuckDuringVoice(),
            req.idleFullScreenTimeoutSec() != null ? req.idleFullScreenTimeoutSec() : 300,
            role, ctx.actorId(), ctx.traceId()
        );
    }

    @DeleteMapping("/signage/playlists/{playlistId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public void deletePlaylist(@PathVariable UUID playlistId, Authentication auth) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        signageService.deletePlaylist(
            TenantContext.requireTenantId(), playlistId, resolveTopRole(auth), ctx.actorId(), ctx.traceId()
        );
    }

    @PostMapping("/announcements/broadcast")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public EmergencyBroadcastView triggerEmergency(@Valid @RequestBody TriggerEmergencyRequest req) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return signageService.triggerEmergencyBroadcast(
            TenantContext.requireTenantId(), req.siteId(), req.messageI18n(),
            req.playAudio() == null || req.playAudio(), ctx.actorId(), ctx.traceId()
        );
    }

    @PostMapping("/announcements/{broadcastId}/clear")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public EmergencyBroadcastView clearEmergency(@PathVariable UUID broadcastId) {
        return signageService.clearEmergencyBroadcast(TenantContext.requireTenantId(), broadcastId);
    }

    private String resolveTopRole(Authentication auth) {
        var roles = auth.getAuthorities().stream()
            .map(a -> a.getAuthority().replace("ROLE_", ""))
            .collect(java.util.stream.Collectors.toSet());
        if (roles.contains("PLATFORM_ADMIN")) {
            return "PLATFORM_ADMIN";
        }
        if (roles.contains("TENANT_ADMIN")) {
            return "TENANT_ADMIN";
        }
        return "SITE_MANAGER";
    }
}
