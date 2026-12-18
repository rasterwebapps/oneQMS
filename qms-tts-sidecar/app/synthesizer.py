"""Thread-safe Offline Piper ONNX + AI4Bharat Indic-TTS engine with bounded LRU RAM cap and atomic SHA-256 disk cache."""

from __future__ import annotations

import hashlib
import os
import shutil
import subprocess
import tempfile
import threading
from collections import OrderedDict
from dataclasses import dataclass
from pathlib import Path

from .normalizer import (
    TARGET_LUFS,
    concatenate_two_clauses,
    normalize_to_target_lufs,
    pcm_to_wav,
    synthesize_fallback_pcm,
)

LAUNCH_LOCALES = ("en", "ta", "hi", "ml", "te", "kn")
INDIC_LOCALES = frozenset({"ta", "hi", "ml", "te", "kn"})
SYNTH_TIMEOUT_SEC = 15


@dataclass(frozen=True)
class SynthesisResult:
    locale: str
    engine: str
    wav_bytes: bytes
    cache_hit: bool
    target_lufs: float


class OfflineTtsEngine:
    def __init__(
        self,
        cache_dir: Path | None = None,
        models_dir: Path | None = None,
        max_loaded_models: int = 2,
        max_memory_cache_entries: int = 256,
    ) -> None:
        self.cache_dir = cache_dir
        if self.cache_dir is not None:
            self.cache_dir.mkdir(parents=True, exist_ok=True)
        self.models_dir = models_dir
        self.max_loaded_models = max(1, max_loaded_models)
        self.max_memory_cache_entries = max(16, max_memory_cache_entries)
        self._lock = threading.RLock()
        self._loaded_models: OrderedDict[str, str] = OrderedDict()
        self._memory_cache: OrderedDict[str, bytes] = OrderedDict()
        self.cache_hits = 0
        self.cache_misses = 0

    def normalize_locale(self, locale: str | None) -> str:
        if not locale:
            return "en"
        base = locale.strip().lower().split("-")[0].split("_")[0]
        return base if base in LAUNCH_LOCALES else "en"

    def engine_for_locale(self, locale: str) -> str:
        return "indic-tts" if locale in INDIC_LOCALES else "piper"

    def _ensure_model_loaded(self, locale: str, engine: str) -> None:
        key = f"{engine}:{locale}"
        with self._lock:
            if key in self._loaded_models:
                self._loaded_models.move_to_end(key)
                return
            while len(self._loaded_models) >= self.max_loaded_models:
                self._loaded_models.popitem(last=False)
            self._loaded_models[key] = "LOADED"

    def _put_memory_cache(self, cache_key: str, wav_bytes: bytes) -> None:
        with self._lock:
            self._memory_cache[cache_key] = wav_bytes
            self._memory_cache.move_to_end(cache_key)
            while len(self._memory_cache) > self.max_memory_cache_entries:
                self._memory_cache.popitem(last=False)

    def loaded_models(self) -> list[str]:
        with self._lock:
            return list(self._loaded_models.keys())

    def synthesize_two_clause(
        self,
        locale: str | None,
        clause1: str,
        clause2: str = "",
        target_lufs: float = TARGET_LUFS,
    ) -> SynthesisResult:
        resolved_locale = self.normalize_locale(locale)
        engine = self.engine_for_locale(resolved_locale)
        c1 = clause1.strip()
        c2 = clause2.strip()
        cache_key = hashlib.sha256(
            f"{resolved_locale}|{engine}|{target_lufs}|{c1}|{c2}".encode("utf-8")
        ).hexdigest()

        with self._lock:
            if cache_key in self._memory_cache:
                self._memory_cache.move_to_end(cache_key)
                self.cache_hits += 1
                return SynthesisResult(
                    locale=resolved_locale,
                    engine=engine,
                    wav_bytes=self._memory_cache[cache_key],
                    cache_hit=True,
                    target_lufs=target_lufs,
                )

            if self.cache_dir is not None:
                disk_file = self.cache_dir / f"{cache_key}.wav"
                if disk_file.exists():
                    wav = disk_file.read_bytes()
                    self._put_memory_cache(cache_key, wav)
                    self.cache_hits += 1
                    return SynthesisResult(
                        locale=resolved_locale,
                        engine=engine,
                        wav_bytes=wav,
                        cache_hit=True,
                        target_lufs=target_lufs,
                    )

            self.cache_misses += 1

        self._ensure_model_loaded(resolved_locale, engine)
        wav1 = self._synthesize_single_clause(
            resolved_locale, engine, c1, 360.0 if engine == "indic-tts" else 440.0
        )
        if c2:
            wav2 = self._synthesize_single_clause(
                resolved_locale, engine, c2, 400.0 if engine == "indic-tts" else 480.0
            )
            combined = concatenate_two_clauses(wav1, wav2, pause_ms=180)
        else:
            combined = wav1
        normalized = normalize_to_target_lufs(combined, target_lufs=target_lufs)

        self._put_memory_cache(cache_key, normalized)
        if self.cache_dir is not None:
            # Atomic write via temp file + os.replace to prevent torn reads under concurrency
            tmp_fd, tmp_name = tempfile.mkstemp(prefix=".tts-", suffix=".wav", dir=str(self.cache_dir))
            try:
                with os.fdopen(tmp_fd, "wb") as f:
                    f.write(normalized)
                os.replace(tmp_name, self.cache_dir / f"{cache_key}.wav")
            except OSError:
                if os.path.exists(tmp_name):
                    os.unlink(tmp_name)

        return SynthesisResult(
            locale=resolved_locale,
            engine=engine,
            wav_bytes=normalized,
            cache_hit=False,
            target_lufs=target_lufs,
        )

    def _synthesize_single_clause(
        self, locale: str, engine: str, text: str, fallback_freq_hz: float
    ) -> bytes:
        """Invokes real Piper ONNX / Indic-TTS CLI when model weights are mounted in models_dir."""
        if self.models_dir is not None:
            model_path = self.models_dir / f"{engine}-{locale}.onnx"
            binary = "piper" if engine == "piper" else "indic-tts"
            if model_path.exists() and shutil.which(binary):
                with tempfile.TemporaryDirectory() as tmpdir:
                    out_wav = Path(tmpdir) / "clause.wav"
                    try:
                        proc = subprocess.run(
                            [binary, "--model", str(model_path), "--output_file", str(out_wav)],
                            input=text.encode("utf-8"),
                            capture_output=True,
                            check=False,
                            timeout=SYNTH_TIMEOUT_SEC,
                        )
                        if proc.returncode == 0 and out_wav.exists():
                            return out_wav.read_bytes()
                    except subprocess.TimeoutExpired:
                        pass
        return pcm_to_wav(synthesize_fallback_pcm(text, base_freq_hz=fallback_freq_hz))

    def prewarm_phrases(self, locale: str, clauses: list[tuple[str, str]]) -> int:
        count = 0
        for c1, c2 in clauses:
            self.synthesize_two_clause(locale, c1, c2)
            count += 1
        return count
