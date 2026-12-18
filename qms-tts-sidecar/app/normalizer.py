"""Audio PCM synthesis helpers, 2-clause concatenation, and -16 LUFS normalization (GAP-03)."""

from __future__ import annotations

import hashlib
import io
import math
import shutil
import struct
import subprocess
import tempfile
import wave
from pathlib import Path

SAMPLE_RATE = 22050
TARGET_LUFS = -16.0
FFMPEG_TIMEOUT_SEC = 15


def synthesize_fallback_pcm(text: str, base_freq_hz: float = 440.0) -> bytes:
    """Deterministic cross-restart 16-bit mono PCM speech-cadence frame when ONNX weights are absent."""
    duration_sec = min(1.5, max(0.25, 0.04 * max(1, len(text))))
    num_samples = int(SAMPLE_RATE * duration_sec)
    stable_offset = hashlib.sha256(text.encode("utf-8")).digest()[0] % 90
    freq = base_freq_hz + stable_offset
    samples = bytearray()
    for i in range(num_samples):
        t = i / SAMPLE_RATE
        env = min(1.0, i / 400.0, (num_samples - i) / 400.0)
        val = int(12000 * env * math.sin(2.0 * math.pi * freq * t))
        samples.extend(struct.pack("<h", max(-32768, min(32767, val))))
    return bytes(samples)


def pcm_to_wav(pcm_bytes: bytes, sample_rate: int = SAMPLE_RATE) -> bytes:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(pcm_bytes)
    return buf.getvalue()


def wav_to_pcm(wav_bytes: bytes) -> tuple[bytes, int]:
    with wave.open(io.BytesIO(wav_bytes), "rb") as wf:
        return wf.readframes(wf.getnframes()), wf.getframerate()


def concatenate_two_clauses(clause1_wav: bytes, clause2_wav: bytes, pause_ms: int = 180) -> bytes:
    """Concatenates two spoken clauses with a natural 180ms prosody pause (GAP-03)."""
    if not clause2_wav:
        return clause1_wav
    pcm1, sr1 = wav_to_pcm(clause1_wav)
    pcm2, sr2 = wav_to_pcm(clause2_wav)
    sample_rate = sr1 or sr2 or SAMPLE_RATE
    silence_samples = int(sample_rate * (pause_ms / 1000.0))
    silence_bytes = b"\x00\x00" * silence_samples
    return pcm_to_wav(pcm1 + silence_bytes + pcm2, sample_rate=sample_rate)


def normalize_to_target_lufs(wav_bytes: bytes, target_lufs: float = TARGET_LUFS) -> bytes:
    """Normalizes WAV loudness to -16 LUFS via ffmpeg loudnorm (with timeout), or pure-PCM RMS fallback."""
    if shutil.which("ffmpeg"):
        with tempfile.TemporaryDirectory() as tmpdir:
            in_path = Path(tmpdir) / "in.wav"
            out_path = Path(tmpdir) / "out.wav"
            in_path.write_bytes(wav_bytes)
            cmd = [
                "ffmpeg",
                "-y",
                "-i",
                str(in_path),
                "-af",
                f"silenceremove=start_periods=1:start_threshold=-50dB:detection=peak,loudnorm=I={target_lufs}:TP=-1.5:LRA=11",
                "-ar",
                str(SAMPLE_RATE),
                "-ac",
                "1",
                str(out_path),
            ]
            try:
                proc = subprocess.run(cmd, capture_output=True, check=False, timeout=FFMPEG_TIMEOUT_SEC)
                if proc.returncode == 0 and out_path.exists() and out_path.stat().st_size > 44:
                    return out_path.read_bytes()
            except subprocess.TimeoutExpired:
                pass

    # Pure-PCM fallback RMS normalization to target dBFS (~target_lufs)
    pcm, sr = wav_to_pcm(wav_bytes)
    if not pcm:
        return wav_bytes
    count = len(pcm) // 2
    samples = struct.unpack(f"<{count}h", pcm)
    mean_sq = sum(s * s for s in samples) / max(1, count)
    rms = math.sqrt(mean_sq)
    if rms < 1e-6:
        return wav_bytes

    target_rms = 32767.0 * (10.0 ** (target_lufs / 20.0))
    gain = min(4.0, target_rms / rms)
    scaled = [max(-32768, min(32767, int(s * gain))) for s in samples]
    return pcm_to_wav(struct.pack(f"<{count}h", *scaled), sample_rate=sr)


def transcode_wav_to_mp3(wav_bytes: bytes) -> tuple[bytes, str]:
    """Transcodes normalized WAV to MP3 via ffmpeg when available; otherwise returns WAV with accurate MIME."""
    if shutil.which("ffmpeg"):
        with tempfile.TemporaryDirectory() as tmpdir:
            in_path = Path(tmpdir) / "in.wav"
            out_path = Path(tmpdir) / "out.mp3"
            in_path.write_bytes(wav_bytes)
            cmd = [
                "ffmpeg",
                "-y",
                "-i",
                str(in_path),
                "-codec:a",
                "libmp3lame",
                "-b:a",
                "128k",
                str(out_path),
            ]
            try:
                proc = subprocess.run(cmd, capture_output=True, check=False, timeout=FFMPEG_TIMEOUT_SEC)
                if proc.returncode == 0 and out_path.exists() and out_path.stat().st_size > 0:
                    return out_path.read_bytes(), "audio/mpeg"
            except subprocess.TimeoutExpired:
                pass
    return wav_bytes, "audio/wav"
