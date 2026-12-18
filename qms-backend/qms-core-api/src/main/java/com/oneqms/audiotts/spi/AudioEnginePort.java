package com.oneqms.audiotts.spi;

/**
 * Hexagonal SPI for multilingual Neural TTS generation & audio synthesis (FR-DSP-006, GAP-03).
 * Supports offline Piper/AI4Bharat Indic-TTS sidecar (DM-B) and Cloud TTS adapters (DM-A).
 * Always falls back gracefully to English ("en") on missing language/clip (DEC-04).
 */
public interface AudioEnginePort {

    byte[] synthesizeNormalizedMp3(String languageCode, String voiceId, String text);

    boolean supportsLanguage(String languageCode);

    String providerId();
}
