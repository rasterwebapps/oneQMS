#!/usr/bin/env bash
# Pre-downloads open-source Piper ONNX & Indic voice models into qms-tts-sidecar/models/
# for zero-internet Closed-LAN DM-B mounting at /models (GAP-03).
# Run ONCE on a connected build machine before packing the air-gapped DM-B bundle.
set -euo pipefail

MODELS_DIR="${1:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/models}"
mkdir -p "${MODELS_DIR}"

echo "Downloading open-source Piper / Indic ONNX voice models into ${MODELS_DIR}..."
while read -r filename url; do
  [ -z "${filename}" ] && continue
  if [ -s "${MODELS_DIR}/${filename}" ]; then
    echo "  -> ${filename} (cached)"
    continue
  fi
  echo "  -> ${filename}"
  curl -fsSL --retry 3 --connect-timeout 20 --max-time 300 "${url}" -o "${MODELS_DIR}/${filename}.tmp"
  mv "${MODELS_DIR}/${filename}.tmp" "${MODELS_DIR}/${filename}"
done <<'EOF'
piper-en.onnx https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx
piper-en.onnx.json https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx.json
indic-tts-hi.onnx https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx
indic-tts-hi.onnx.json https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx.json
indic-tts-ml.onnx https://huggingface.co/rhasspy/piper-voices/resolve/main/ml/ml_IN/arjun/medium/ml_IN-arjun-medium.onnx
indic-tts-ml.onnx.json https://huggingface.co/rhasspy/piper-voices/resolve/main/ml/ml_IN/arjun/medium/ml_IN-arjun-medium.onnx.json
indic-tts-te.onnx https://huggingface.co/rhasspy/piper-voices/resolve/main/te/te_IN/maya/medium/te_IN-maya-medium.onnx
indic-tts-te.onnx.json https://huggingface.co/rhasspy/piper-voices/resolve/main/te/te_IN/maya/medium/te_IN-maya-medium.onnx.json
EOF

cat <<'NOTE'
Note for Tamil (ta) & Kannada (kn) AI4Bharat Indic-TTS VITS models:
  Place exported ONNX weights as:
    ${MODELS_DIR}/indic-tts-ta.onnx
    ${MODELS_DIR}/indic-tts-kn.onnx
  Mount ${MODELS_DIR} read-only to /models in compose.dm-b.yml.
NOTE
ls -lh "${MODELS_DIR}"
