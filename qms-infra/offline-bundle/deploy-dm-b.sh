#!/usr/bin/env bash
# Installs and boots oneQMS on a zero-internet Closed-LAN DM-B server (DEC-01, AC-26).
set -euo pipefail

BUNDLE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERSION="${QMS_VERSION:-1.0.0}"
PROFILES="${QMS_PROFILES:-offline-tts}"
LAN_HOST="${QMS_LAN_HOST:-qms.local}"
LAN_IP="${QMS_LAN_IP:-127.0.0.1}"

: "${QMS_DB_PASSWORD:?Set QMS_DB_PASSWORD}"
: "${QMS_APP_DB_PASSWORD:?Set QMS_APP_DB_PASSWORD}"
: "${KC_ADMIN_USER:?Set KC_ADMIN_USER}"
: "${KC_ADMIN_PASSWORD:?Set KC_ADMIN_PASSWORD}"
: "${QMS_PRIVACY_PII_MASTER_KEY:?Set QMS_PRIVACY_PII_MASTER_KEY (32+ bytes)}"
: "${ONEQMS_VISITOR_QR_ROTATING_SECRET:?Set ONEQMS_VISITOR_QR_ROTATING_SECRET}"
: "${ONEQMS_VISITOR_PASS_SIGNING_SECRET:?Set ONEQMS_VISITOR_PASS_SIGNING_SECRET}"

echo "[1/4] Verifying SHA-256 checksums..."
if command -v sha256sum >/dev/null 2>&1; then
  (cd "${BUNDLE_DIR}" && sha256sum -c SHA256SUMS.txt)
else
  (cd "${BUNDLE_DIR}" && shasum -a 256 -c SHA256SUMS.txt)
fi

echo "[2/4] Loading OCI images from offline archive (zero internet required)..."
gunzip -c "${BUNDLE_DIR}/images/oneqms-images-${VERSION}.tar.gz" | docker load

if [[ ! -f "${BUNDLE_DIR}/certs/server.crt" ]]; then
  echo "[3/4] Generating Internal Root CA + TLS 1.3 LAN certificate (${LAN_HOST}, ${LAN_IP})..."
  bash "${BUNDLE_DIR}/generate-internal-ca.sh" "${BUNDLE_DIR}/certs" "${LAN_HOST}" "${LAN_IP}"
else
  echo "[3/4] Existing TLS certificates found in ${BUNDLE_DIR}/certs — reusing."
fi

echo "[4/4] Starting Closed-LAN DM-B stack (profiles=${PROFILES})..."
export QMS_VERSION="${VERSION}"
export QMS_LAN_HOST="${LAN_HOST}"
export QMS_CERTS_DIR="${BUNDLE_DIR}/certs"
export QMS_KEYCLOAK_REALM_FILE="${BUNDLE_DIR}/keycloak/oneqms-realm.json"
export QMS_PG_INIT_DIR="${BUNDLE_DIR}/postgres"

PROFILE_ARGS=()
for p in ${PROFILES}; do
  PROFILE_ARGS+=(--profile "${p}")
done

docker compose -f "${BUNDLE_DIR}/config/compose.dm-b.yml" "${PROFILE_ARGS[@]}" up -d

echo "oneQMS DM-B stack started. Run 'docker compose -f ${BUNDLE_DIR}/config/compose.dm-b.yml ps' to inspect container health."
