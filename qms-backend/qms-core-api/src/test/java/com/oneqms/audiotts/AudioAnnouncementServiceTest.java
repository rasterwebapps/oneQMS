package com.oneqms.audiotts;

import static org.assertj.core.api.Assertions.assertThat;

import com.oneqms.audiotts.AudioAnnouncementService.VoiceMode;
import com.oneqms.audiotts.internal.OfflinePiperIndicAudioAdapter;
import com.oneqms.audiotts.spi.AudioEnginePort;
import com.oneqms.storage.internal.LocalFilesystemStorageAdapter;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies 6-language (EN/TA/HI/ML/TE/KN) 2-clause Neural TTS caching into BlobStoragePort (GAP-03)
 * and Zero-Error English Fallback on unsupported languages or TTS sidecar failures (DEC-04).
 */
class AudioAnnouncementServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesAndCachesTwoClauseClipsForAllSixLaunchLanguages() {
        var storage = new LocalFilesystemStorageAdapter(tempDir.toString());
        var audioService = new AudioAnnouncementService(new OfflinePiperIndicAudioAdapter(), storage);

        for (String lang : List.of("en", "ta", "hi", "ml", "te", "kn")) {
            var first = audioService.resolveOrGenerateTwoClauseClips(
                1L, lang, "indic-v1", "G-042", "Counter 4", VoiceMode.TWO_CHUNK_PREWARMED_NEURAL
            );
            assertThat(first.resolvedLanguage()).isEqualTo(lang);
            assertThat(first.relativeClipKeys()).hasSize(2);
            assertThat(first.generatedCount()).isEqualTo(2);
            assertThat(first.relativeClipKeys().get(0)).startsWith("tenants/1/audio/" + lang + "/");

            // Second call hits cache 100% (0 synthesis on hot call path -> <20 ms!)
            var cached = audioService.resolveOrGenerateTwoClauseClips(
                1L, lang, "indic-v1", "G-042", "Counter 4", VoiceMode.TWO_CHUNK_PREWARMED_NEURAL
            );
            assertThat(cached.cacheHits()).isEqualTo(2);
            assertThat(cached.generatedCount()).isEqualTo(0);
        }
    }

    @Test
    void gracefullyFallsBackToEnglishWithoutThrowingWhenLanguageUnsupportedOrEngineFails() {
        var storage = new LocalFilesystemStorageAdapter(tempDir.toString());
        AudioEnginePort failingEngine = new AudioEnginePort() {
            @Override
            public byte[] synthesizeNormalizedMp3(String languageCode, String voiceId, String text) {
                throw new RuntimeException("TTS sidecar offline");
            }

            @Override
            public boolean supportsLanguage(String languageCode) {
                return false;
            }

            @Override
            public String providerId() {
                return "FAILING_TEST";
            }
        };

        var audioService = new AudioAnnouncementService(failingEngine, storage);
        var result = audioService.resolveOrGenerateTwoClauseClips(
            1L, "fr", "default", "A-001", "Room 1", VoiceMode.TWO_CHUNK_PREWARMED_NEURAL
        );
        assertThat(result.resolvedLanguage()).isEqualTo("en");
        assertThat(result.relativeClipKeys()).isNotEmpty();
    }
}
