#!/usr/bin/env bash
# Builds a reproducible Ubuntu LTS / Raspberry Pi OS .deb package for oneqms-device-agent (GAP-06).
set -euo pipefail

VERSION="${1:-1.0.0}"
ARCH="${2:-all}"
AGENT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STAGE_DIR="${AGENT_DIR}/dist/deb-stage"

rm -rf "${STAGE_DIR}"
mkdir -p "${STAGE_DIR}/DEBIAN" \
         "${STAGE_DIR}/opt/oneqms-device-agent/src" \
         "${STAGE_DIR}/etc/default" \
         "${STAGE_DIR}/etc/systemd/system"

cp "${AGENT_DIR}/package.json" "${STAGE_DIR}/opt/oneqms-device-agent/"
cp "${AGENT_DIR}/src/"*.mjs "${STAGE_DIR}/opt/oneqms-device-agent/src/"

cat > "${STAGE_DIR}/DEBIAN/control" <<EOF
Package: oneqms-device-agent
Version: ${VERSION}
Section: utils
Priority: optional
Architecture: ${ARCH}
Depends: nodejs (>= 20.0.0)
Maintainer: oneQMS Engineering <ops@oneqms.local>
Description: oneQMS Local 127.0.0.1 ESC/POS GS v 0 Print Bridge & Legacy RS-485 Adapter
EOF

cat > "${STAGE_DIR}/DEBIAN/postinst" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
if ! id -u oneqms-agent >/dev/null 2>&1; then
  useradd --system --no-create-home --shell /usr/sbin/nologin oneqms-agent || true
fi
usermod -aG lp,dialout oneqms-agent 2>/dev/null || true
chmod 600 /etc/default/oneqms-device-agent || true
if command -v systemctl >/dev/null 2>&1; then
  systemctl daemon-reload || true
  systemctl enable --now oneqms-device-agent.service || true
fi
EOF
chmod 755 "${STAGE_DIR}/DEBIAN/postinst"

cat > "${STAGE_DIR}/DEBIAN/prerm" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
if command -v systemctl >/dev/null 2>&1; then
  systemctl stop oneqms-device-agent.service || true
  systemctl disable oneqms-device-agent.service || true
fi
EOF
chmod 755 "${STAGE_DIR}/DEBIAN/prerm"

cat > "${STAGE_DIR}/etc/default/oneqms-device-agent" <<EOF
# Configure session token, LAN kiosk origin, and physical thermal printer host/port:
QMS_AGENT_PORT=19100
QMS_AGENT_SESSION_TOKEN=replace-with-strong-local-session-token
QMS_ALLOWED_ORIGINS=https://qms.local
QMS_PRINTER_HOST=127.0.0.1
QMS_PRINTER_PORT=9100
EOF

cat > "${STAGE_DIR}/etc/systemd/system/oneqms-device-agent.service" <<EOF
[Unit]
Description=oneQMS Local Thermal Print & Hardware Bridge (127.0.0.1 only)
After=network.target

[Service]
Type=simple
User=oneqms-agent
SupplementaryGroups=lp dialout
WorkingDirectory=/opt/oneqms-device-agent
EnvironmentFile=-/etc/default/oneqms-device-agent
ExecStart=/usr/bin/node /opt/oneqms-device-agent/src/server.mjs
Restart=always
RestartSec=3
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict

[Install]
WantedBy=multi-user.target
EOF

mkdir -p "${AGENT_DIR}/dist"
dpkg-deb --build "${STAGE_DIR}" "${AGENT_DIR}/dist/oneqms-device-agent_${VERSION}_${ARCH}.deb"
echo "Built DEB package: ${AGENT_DIR}/dist/oneqms-device-agent_${VERSION}_${ARCH}.deb"
