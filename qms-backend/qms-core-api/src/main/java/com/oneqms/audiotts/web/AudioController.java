package com.oneqms.audiotts.web;

import com.oneqms.audiotts.AudioAnnouncementService;
import com.oneqms.audiotts.AudioAnnouncementService.AnnouncementClipResult;
import com.oneqms.audiotts.AudioAnnouncementService.VoiceMode;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Neural TTS Preview & 1-Click Language Pre-Warming API (FR-DSP-006, GAP-03).
 */
@RestController
@RequestMapping("/api/v1/audio/tts")
public class AudioController {

    private final AudioAnnouncementService audioService;

    public AudioController(AudioAnnouncementService audioService) {
        this.audioService = audioService;
    }

    public record TtsPreviewRequest(
        @NotBlank String languageCode,
        String voiceId,
        @NotBlank String tokenNumber,
        @NotBlank String counterLabel,
        VoiceMode voiceMode
    ) {}

    public record TtsPrewarmRequest(
        @NotBlank String languageCode,
        String voiceId,
        @NotEmpty List<String> tokens,
        @NotEmpty List<String> counterLabels
    ) {}

    @PostMapping("/preview")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public AnnouncementClipResult preview(@Valid @RequestBody TtsPreviewRequest req) {
        return audioService.resolveOrGenerateTwoClauseClips(
            TenantContext.requireTenantId(),
            req.languageCode(), req.voiceId(), req.tokenNumber(), req.counterLabel(), req.voiceMode()
        );
    }

    @PostMapping("/prewarm")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public Map<String, Object> prewarm(@Valid @RequestBody TtsPrewarmRequest req) {
        int generated = audioService.prewarmLanguageClips(
            TenantContext.requireTenantId(), req.languageCode(), req.voiceId(), req.tokens(), req.counterLabels()
        );
        return Map.of("languageCode", req.languageCode(), "newlyGeneratedClips", generated);
    }
}
