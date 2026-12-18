"""Hardened HTTP server for the closed-LAN DM-B Offline Neural TTS Sidecar (port 5002)."""

from __future__ import annotations

import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from .normalizer import TARGET_LUFS, transcode_wav_to_mp3
from .synthesizer import LAUNCH_LOCALES, OfflineTtsEngine

MAX_BODY_BYTES = 64 * 1024
MAX_CLAUSE_CHARS = 500
MAX_PREWARM_PHRASES = 200


def create_tts_server(
    host: str = "0.0.0.0",
    port: int = 5002,
    engine: OfflineTtsEngine | None = None,
) -> ThreadingHTTPServer:
    models_env = os.environ.get("QMS_TTS_MODELS_DIR", "").strip()
    models_dir = Path(models_env) if models_env else None
    tts_engine = engine or OfflineTtsEngine(
        cache_dir=Path(os.environ.get("QMS_TTS_CACHE_DIR", "/tmp/oneqms-tts-cache")),
        models_dir=models_dir,
        max_loaded_models=int(os.environ.get("QMS_TTS_MAX_LOADED_MODELS", "2")),
    )

    class TtsHandler(BaseHTTPRequestHandler):
        def _send_json(self, status: int, payload: dict) -> None:
            body = json.dumps(payload).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self) -> None:
            if self.path == "/health":
                self._send_json(
                    200,
                    {
                        "status": "UP",
                        "supportedLocales": list(LAUNCH_LOCALES),
                        "modelsDir": str(tts_engine.models_dir) if tts_engine.models_dir else None,
                        "loadedModels": tts_engine.loaded_models(),
                        "cacheHits": tts_engine.cache_hits,
                        "cacheMisses": tts_engine.cache_misses,
                    },
                )
                return
            self._send_json(404, {"error": "NOT_FOUND"})

        def do_POST(self) -> None:
            try:
                length = int(self.headers.get("Content-Length", "0"))
            except ValueError:
                self._send_json(400, {"error": "INVALID_CONTENT_LENGTH"})
                return
            if length < 0 or length > MAX_BODY_BYTES:
                self._send_json(413, {"error": "PAYLOAD_TOO_LARGE"})
                return

            raw = self.rfile.read(length)
            try:
                body = json.loads(raw.decode("utf-8"))
            except (UnicodeDecodeError, json.JSONDecodeError):
                self._send_json(400, {"error": "INVALID_JSON"})
                return
            if not isinstance(body, dict):
                self._send_json(400, {"error": "JSON_OBJECT_REQUIRED"})
                return

            if self.path == "/v1/synthesize":
                clause1 = str(body.get("clause1", "")).strip()
                clause2 = str(body.get("clause2", "")).strip()
                if not clause1:
                    self._send_json(400, {"error": "CLAUSE1_REQUIRED"})
                    return
                if len(clause1) > MAX_CLAUSE_CHARS or len(clause2) > MAX_CLAUSE_CHARS:
                    self._send_json(400, {"error": "CLAUSE_TOO_LONG"})
                    return
                try:
                    target_lufs = float(body.get("targetLufs", TARGET_LUFS))
                except (TypeError, ValueError):
                    self._send_json(400, {"error": "INVALID_TARGET_LUFS"})
                    return
                if not (-70.0 <= target_lufs <= -5.0):
                    self._send_json(400, {"error": "TARGET_LUFS_OUT_OF_RANGE"})
                    return

                res = tts_engine.synthesize_two_clause(
                    locale=body.get("locale"),
                    clause1=clause1,
                    clause2=clause2,
                    target_lufs=target_lufs,
                )
                requested_format = str(body.get("format", "wav")).lower()
                if requested_format == "mp3":
                    audio_bytes, mime = transcode_wav_to_mp3(res.wav_bytes)
                else:
                    audio_bytes, mime = res.wav_bytes, "audio/wav"

                self.send_response(200)
                self.send_header("Content-Type", mime)
                self.send_header("Content-Length", str(len(audio_bytes)))
                self.send_header("X-Resolved-Locale", res.locale)
                self.send_header("X-Tts-Engine", res.engine)
                self.send_header("X-Cache-Hit", "true" if res.cache_hit else "false")
                self.send_header("X-Target-Lufs", str(res.target_lufs))
                self.end_headers()
                self.wfile.write(audio_bytes)
                return

            if self.path == "/v1/prewarm":
                locale = str(body.get("locale", "en"))
                phrases = body.get("phrases", [])
                if not isinstance(phrases, list) or len(phrases) > MAX_PREWARM_PHRASES:
                    self._send_json(400, {"error": "INVALID_PHRASES_LIST"})
                    return
                pairs = [
                    (str(item["clause1"])[:MAX_CLAUSE_CHARS], str(item.get("clause2", ""))[:MAX_CLAUSE_CHARS])
                    for item in phrases
                    if isinstance(item, dict) and "clause1" in item
                ]
                warmed = tts_engine.prewarm_phrases(locale, pairs)
                self._send_json(200, {"warmedCount": warmed, "locale": locale})
                return

            self._send_json(404, {"error": "NOT_FOUND"})

        def log_message(self, fmt: str, *args) -> None:  # noqa: A002
            return  # Keep logs clean and PII-free

    return ThreadingHTTPServer((host, port), TtsHandler)


if __name__ == "__main__":
    listen_port = int(os.environ.get("PORT", "5002"))
    srv = create_tts_server(port=listen_port)
    print(f"oneQMS Offline Neural TTS Sidecar listening on :{listen_port}")
    srv.serve_forever()
