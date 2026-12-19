#!/usr/bin/env bash
# Build-server utility to bundle self-hosted Noto Sans 6-script TrueType fonts for AC-26 (zero runtime CDNs).
# Portable across macOS Bash 3.2 and Linux Bash 4+. Run ONCE on a connected build machine before Docker/DM-B packaging.
set -euo pipefail

FONT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../libs/qms-i18n/fonts" && pwd)"
mkdir -p "${FONT_DIR}"

BASE="https://raw.githubusercontent.com/notofonts/notofonts.github.io/main/fonts"

echo "Bundling self-hosted Noto Sans 6-script font assets into ${FONT_DIR}..."
while read -r file relpath; do
  [ -z "${file}" ] && continue
  if [ -s "${FONT_DIR}/${file}" ]; then
    echo "  -> ${file} (cached)"
    continue
  fi
  echo "  -> ${file}"
  curl -fsSL --retry 3 --retry-delay 2 --connect-timeout 15 --max-time 60 "${BASE}/${relpath}" -o "${FONT_DIR}/${file}.tmp"
  mv "${FONT_DIR}/${file}.tmp" "${FONT_DIR}/${file}"
done <<'EOF'
NotoSans-Regular.ttf NotoSans/hinted/ttf/NotoSans-Regular.ttf
NotoSans-Bold.ttf NotoSans/hinted/ttf/NotoSans-Bold.ttf
NotoSansTamil-Regular.ttf NotoSansTamil/hinted/ttf/NotoSansTamil-Regular.ttf
NotoSansDevanagari-Regular.ttf NotoSansDevanagari/hinted/ttf/NotoSansDevanagari-Regular.ttf
NotoSansMalayalam-Regular.ttf NotoSansMalayalam/hinted/ttf/NotoSansMalayalam-Regular.ttf
NotoSansTelugu-Regular.ttf NotoSansTelugu/hinted/ttf/NotoSansTelugu-Regular.ttf
NotoSansKannada-Regular.ttf NotoSansKannada/hinted/ttf/NotoSansKannada-Regular.ttf
EOF

echo "Done. Verify with: ls -lh ${FONT_DIR}/*.ttf"
