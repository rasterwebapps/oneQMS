# Non-root Offline Neural TTS Sidecar (GAP-03)
# Runs 100% offline in Closed-LAN DM-B: Piper ONNX (MIT) + AI4Bharat Indic-TTS + ffmpeg -16 LUFS
FROM python:3.12-slim

ARG INSTALL_PIPER_RUNTIME=true

RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg \
    && rm -rf /var/lib/apt/lists/* \
    && if [ "${INSTALL_PIPER_RUNTIME}" = "true" ]; then \
         pip install --no-cache-dir piper-tts onnxruntime; \
       fi \
    && useradd --create-home --uid 10001 ttsuser

WORKDIR /app
COPY app/ /app/app/

RUN mkdir -p /var/cache/oneqms-tts /models && chown -R ttsuser:ttsuser /app /var/cache/oneqms-tts /models

ENV QMS_TTS_CACHE_DIR=/var/cache/oneqms-tts \
    QMS_TTS_MODELS_DIR=/models \
    QMS_TTS_MAX_LOADED_MODELS=2 \
    PORT=5002 \
    PYTHONUNBUFFERED=1

USER ttsuser
EXPOSE 5002

HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD python3 -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:5002/health', timeout=2)"

CMD ["python3", "-m", "app.server"]
