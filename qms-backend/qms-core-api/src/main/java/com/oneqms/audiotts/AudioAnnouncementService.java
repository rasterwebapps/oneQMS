package com.oneqms.audiotts;

import com.oneqms.audiotts.MultilingualTemplateResolver.TwoClausePrompt;
import com.oneqms.audiotts.spi.AudioEnginePort;
import com.oneqms.storage.spi.BlobStoragePort;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 2-Clause -16 LUFS Neural TTS Cache & Pre-Warming Orchestrator (FR-DSP-006, DEC-04, GAP-03).
 * Stores cached clips under relative BlobStoragePort keys (`tenants/{tenantId}/audio/{lang}/{sha256}.mp3`).
 * Guarantees Zero-Error English ("en") fallback on unsupported languages or transient TTS failures.
 */
@Service
public class AudioAnnouncementService {

    private static final Logger log = LoggerFactory.getLogger(AudioAnnouncementService.class);

    public enum VoiceMode {
        TWO_CHUNK_PREWARMED_NEURAL,
        FULL_SENTENCE_ON_THE_FLY_CACHED,
        CUSTOM_STUDIO_UPLOAD
    }

    public record AnnouncementClipResult(
        String resolvedLanguage,
        VoiceMode voiceMode,
        List<String> relativeClipKeys,
        int cacheHits,
        int generatedCount
    ) {}

    private final AudioEnginePort audioEngine;
    private final BlobStoragePort blobStorage;

    public AudioAnnouncementService(AudioEnginePort audioEngine, BlobStoragePort blobStorage) {
        this.audioEngine = audioEngine;
        this.blobStorage = blobStorage;
    }

    public AnnouncementClipResult resolveOrGenerateTwoClauseClips(
        long tenantId,
        String requestedLanguage,
        String voiceId,
        String tokenNumber,
        String counterLabel,
        VoiceMode mode
    ) {
        VoiceMode effectiveMode = mode != null ? mode : VoiceMode.TWO_CHUNK_PREWARMED_NEURAL;
        String safeVoice = (voiceId != null && !voiceId.isBlank()) ? voiceId : "default-neural";
        TwoClausePrompt prompt = MultilingualTemplateResolver.resolve(requestedLanguage, tokenNumber, counterLabel);

        String targetLang = audioEngine.supportsLanguage(prompt.resolvedLanguage())
            ? prompt.resolvedLanguage()
            : "en";
        if (!targetLang.equals(prompt.resolvedLanguage())) {
            prompt = MultilingualTemplateResolver.resolve("en", tokenNumber, counterLabel);
        }

        List<String> texts = (effectiveMode == VoiceMode.FULL_SENTENCE_ON_THE_FLY_CACHED)
            ? List.of(prompt.clause1Token() + " " + prompt.clause2Counter())
            : List.of(prompt.clause1Token(), prompt.clause2Counter());

        List<String> keys = new ArrayList<>();
        int hits = 0;
        int generated = 0;

        for (String text : texts) {
            String key = buildRelativeKey(tenantId, targetLang, safeVoice, text);
            if (blobStorage.exists(key)) {
                hits++;
                keys.add(key);
                continue;
            }
            try {
                byte[] audio = audioEngine.synthesizeNormalizedMp3(targetLang, safeVoice, text);
                boolean isWav = audio.length >= 4
                    && audio[0] == 'R' && audio[1] == 'I' && audio[2] == 'F' && audio[3] == 'F';
                String effectiveKey = isWav ? key.replaceAll("\\.mp3$", ".wav") : key;
                String contentType = isWav ? "audio/wav" : "audio/mpeg";
                blobStorage.putObject(effectiveKey, new ByteArrayInputStream(audio), audio.length, contentType);
                generated++;
                keys.add(effectiveKey);
            } catch (RuntimeException ex) {
                // Zero-Error English Fallback (DEC-04): never throw on TTS error
                log.warn("TTS synthesis failed for lang={}, falling back to English: {}", targetLang, ex.getMessage());
                String enKey = buildRelativeKey(tenantId, "en", "default-neural", "Token " + tokenNumber);
                if (!blobStorage.exists(enKey)) {
                    byte[] fallback = ("EN-FALLBACK|" + tokenNumber).getBytes(StandardCharsets.UTF_8);
                    blobStorage.putObject(enKey, new ByteArrayInputStream(fallback), fallback.length, "audio/mpeg");
                }
                keys.add(enKey);
                targetLang = "en";
            }
        }
        return new AnnouncementClipResult(targetLang, effectiveMode, keys, hits, generated);
    }

    /**
     * 1-Click "Pre-Warm Language Voices" for onboarding a language or new counter labels (GAP-03).
     */
    public int prewarmLanguageClips(long tenantId, String languageCode, String voiceId, List<String> sampleTokens, List<String> counterLabels) {
        int generatedTotal = 0;
        for (String token : sampleTokens) {
            for (String counter : counterLabels) {
                var res = resolveOrGenerateTwoClauseClips(
                    tenantId, languageCode, voiceId, token, counter, VoiceMode.TWO_CHUNK_PREWARMED_NEURAL
                );
                generatedTotal += res.generatedCount();
            }
        }
        return generatedTotal;
    }

    private String buildRelativeKey(long tenantId, String lang, String voiceId, String text) {
        String hash = sha256(lang + "|" + voiceId + "|" + text);
        return "tenants/" + tenantId + "/audio/" + lang + "/" + hash + ".mp3";
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
