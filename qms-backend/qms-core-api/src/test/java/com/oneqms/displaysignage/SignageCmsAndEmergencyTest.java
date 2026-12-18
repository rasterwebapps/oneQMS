package com.oneqms.displaysignage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.shared.QmsException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SignageCmsAndEmergencyTest {

    @Test
    void enforcesHqLockedMandatoryAdsMutedDefaultsAndEmergencyPause() {
        var signage = new SignageCmsService(new AuditLedgerService());
        UUID siteId = UUID.randomUUID();

        // Rejects unsafe executable MIME type
        assertThatThrownBy(() -> signage.registerMediaAsset(
            1L, "evil.exe", "application/octet-stream", 1024, "tenants/1/signage/evil.exe", 10
        ))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("UNSUPPORTED_MEDIA_TYPE"));

        // Valid MP4 promotional video
        var video = signage.registerMediaAsset(
            1L, "Health Awareness", "video/mp4", 4_500_000, "tenants/1/signage/health.mp4", 30
        );
        var playlist = signage.createPlaylist(
            1L, siteId, "Govt Health Compliance", List.of(video.publicId()),
            true, null, null, 300, "TENANT_ADMIN", "hq-admin", "t1"
        );
        assertThat(playlist.audioMutedByDefault()).isTrue();
        assertThat(playlist.autoDuckDuringVoiceCall()).isTrue();

        // SITE_MANAGER cannot delete HQ-locked mandatory ad (FR-DSP-007)
        assertThatThrownBy(() -> signage.deletePlaylist(1L, playlist.publicId(), "SITE_MANAGER", "mgr-1", "t2"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("HQ_LOCKED_PLAYLIST"));

        // Emergency broadcast pauses promotional videos immediately (FR-DSP-009)
        assertThat(signage.isPromotionalVideoPausedByEmergency(1L, siteId)).isFalse();
        var emergency = signage.triggerEmergencyBroadcast(
            1L, siteId, Map.of("en", "Fire Drill — Please Evacuate"), true, "mgr-1", "t3"
        );
        assertThat(signage.isPromotionalVideoPausedByEmergency(1L, siteId)).isTrue();

        signage.clearEmergencyBroadcast(1L, emergency.publicId());
        assertThat(signage.isPromotionalVideoPausedByEmergency(1L, siteId)).isFalse();
    }
}
