#!/usr/bin/env bash
# Builds an Air-Gapped Closed-LAN DM-B Installation Bundle (AC-26) on a connected build server.
# Output directory contains all OCI images (including realtime-gateway), SHA-256 manifest,
# compose.dm-b.yml, Keycloak realm, Postgres init scripts, and Internal CA generator.
set -euo pipefail

VERSION="${1:-1.0.0}"
OUT_DIR="${2:-./dist/oneqms-dm-b-${VERSION}}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

IMAGES=(
  "postgres:18-alpine"
  "valkey/valkey:8.1-alpine"
  "quay.io/keycloak/keycloak:26.1.4"
  "chrislusf/seaweedfs:3.85"
  "oneqms/core-api:${VERSION}"
  "oneqms/realtime-gateway:${VERSION}"
  "oneqms/frontend:${VERSION}"
  "oneqms/tts-sidecar:${VERSION}"
)

mkdir -p "${OUT_DIR}/images" "${OUT_DIR}/config" "${OUT_DIR}/keycloak" "${OUT_DIR}/postgres"

echo "[1/4] Building oneQMS OCI images (version=${VERSION})..."
docker build -f "${REPO_ROOT}/qms-backend/Dockerfile.core-api" -t "oneqms/core-api:${VERSION}" "${REPO_ROOT}/qms-backend"
docker build -f "${REPO_ROOT}/qms-backend/Dockerfile.realtime-gateway" -t "oneqms/realtime-gateway:${VERSION}" "${REPO_ROOT}/qms-backend"
docker build -f "${REPO_ROOT}/qms-frontend/Dockerfile" -t "oneqms/frontend:${VERSION}" "${REPO_ROOT}/qms-frontend"
docker build -f "${REPO_ROOT}/qms-tts-sidecar/Dockerfile" -t "oneqms/tts-sidecar:${VERSION}" "${REPO_ROOT}/qms-tts-sidecar"

echo "[2/4] Pulling pinned open-source backing images (zero MinIO, zero Redis)..."
for img in "postgres:18-alpine" "valkey/valkey:8.1-alpine" "quay.io/keycloak/keycloak:26.1.4" "chrislusf/seaweedfs:3.85"; do
  docker pull "${img}"
done

echo "[3/4] Exporting offline OCI image archive..."
docker save "${IMAGES[@]}" | gzip -9 > "${OUT_DIR}/images/oneqms-images-${VERSION}.tar.gz"

cp "${REPO_ROOT}/qms-infra/docker-compose/compose.dm-b.yml" "${OUT_DIR}/config/"
cp "${REPO_ROOT}/qms-infra/keycloak/oneqms-realm.json" "${OUT_DIR}/keycloak/"
cp "${REPO_ROOT}/qms-infra/postgres/"* "${OUT_DIR}/postgres/"
cp "${REPO_ROOT}/qms-infra/offline-bundle/generate-internal-ca.sh" "${OUT_DIR}/"
cp "${REPO_ROOT}/qms-infra/offline-bundle/deploy-dm-b.sh" "${OUT_DIR}/"

echo "[4/4] Generating SHA-256 integrity manifest..."
(cd "${OUT_DIR}" && sha256sum images/*.tar.gz config/* keycloak/* postgres/* *.sh > SHA256SUMS.txt)

echo "Air-gapped DM-B bundle ready at: ${OUT_DIR}"
