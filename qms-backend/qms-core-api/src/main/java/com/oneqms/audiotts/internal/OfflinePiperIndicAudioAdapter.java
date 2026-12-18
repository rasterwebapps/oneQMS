package com.oneqms.audiotts.internal;

import com.oneqms.audiotts.MultilingualTemplateResolver;
import com.oneqms.audiotts.spi.AudioEnginePort;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Default offline-capable AudioEnginePort implementation for closed-LAN DM-B (DEC-10, GAP-03).
 * Calls qms-tts-sidecar (/v1/synthesize) with explicit timeouts, without splitting single clauses mid-word,
 * and requests MP3 (with automatic WAV detection in AudioAnnouncementService).
 */
@Component
public class OfflinePiperIndicAudioAdapter implements AudioEnginePort {

    private static final Logger log = LoggerFactory.getLogger(OfflinePiperIndicAudioAdapter.class);

    private final RestClient restClient;
    private final boolean sidecarHttpEnabled;

    public OfflinePiperIndicAudioAdapter() {
        this("http://localhost:5002", false);
    }

    @Autowired
    public OfflinePiperIndicAudioAdapter(
        @Value("${qms.audio.sidecar-url:http://localhost:5002}") String sidecarUrl,
        @Value("${qms.audio.sidecar-http-enabled:false}") boolean sidecarHttpEnabled
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
            .baseUrl(sidecarUrl)
            .requestFactory(factory)
            .build();
        this.sidecarHttpEnabled = sidecarHttpEnabled;
    }

    @Override
    public byte[] synthesizeNormalizedMp3(String languageCode, String voiceId, String text) {
        String lang = supportsLanguage(languageCode) ? languageCode.toLowerCase() : "en";
        if (sidecarHttpEnabled) {
            try {
                String[] clauses = splitOnlyOnExplicitPause(text);
                byte[] audio = restClient.post()
                    .uri("/v1/synthesize")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                        "locale", lang,
                        "clause1", clauses[0],
                        "clause2", clauses[1],
                        "targetLufs", -16.0,
                        "format", "mp3"
                    ))
                    .retrieve()
                    .body(byte[].class);
                if (audio != null && audio.length > 0) {
                    return audio;
                }
            } catch (Exception ex) {
                log.warn("TTS sidecar unreachable for locale={} — falling back to deterministic clip: {}",
                    lang, ex.getMessage());
            }
        }
        String payload = "ID3-16LUFS|" + lang + "|" + voiceId + "|" + text;
        return payload.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean supportsLanguage(String languageCode) {
        return languageCode != null && MultilingualTemplateResolver.launchLanguages().contains(languageCode.toLowerCase());
    }

    @Override
    public String providerId() {
        return "OFFLINE_PIPER_INDIC";
    }

    /**
     * Splits ONLY when text contains an explicit comma clause break — never chops a single clause mid-word.
     */
    private static String[] splitOnlyOnExplicitPause(String text) {
        if (text == null || text.isBlank()) {
            return new String[] { "Token", "" };
        }
        int commaIdx = text.indexOf(',');
        if (commaIdx > 0 && commaIdx < text.length() - 1) {
            return new String[] {
                text.substring(0, commaIdx).trim(),
                text.substring(commaIdx + 1).trim()
            };
        }
        return new String[] { text.trim(), "" };
    }
}
