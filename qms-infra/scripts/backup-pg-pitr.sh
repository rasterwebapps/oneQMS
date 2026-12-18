#!/usr/bin/env bash
# Cluster-Level PostgreSQL 18 Physical Backup + WAL Archive Check for PITR DR (GAP-09: RPO <= 5m, RTO <= 30m).
set -euo pipefail

BACKUP_ROOT="${1:-/var/backups/oneqms/pg-pitr}"
RETENTION_DAYS="${QMS_BACKUP_RETENTION_DAYS:-14}"
TIMESTAMP="$(date -u +%Y%m%dT%H%M%SZ)"
TARGET_DIR="${BACKUP_ROOT}/base-${TIMESTAMP}"
TMP_FILE="${TARGET_DIR}/base.tar.gz.tmp"
FINAL_FILE="${TARGET_DIR}/base.tar.gz"
CONTAINER_NAME="${QMS_PG_CONTAINER:-oneqms-postgres}"
PG_USER="${QMS_FLYWAY_USER:-oneqms}"

umask 077
mkdir -p "${TARGET_DIR}"

echo "[1/3] Executing atomic pg_basebackup from ${CONTAINER_NAME}..."
docker exec "${CONTAINER_NAME}" pg_basebackup -U "${PG_USER}" -D - -Ft -z -X stream > "${TMP_FILE}"
mv "${TMP_FILE}" "${FINAL_FILE}"

echo "[2/3] Verifying WAL archive mode and writing SHA-256 checksum..."
docker exec "${CONTAINER_NAME}" psql -U "${PG_USER}" -d oneqms -tAc "SHOW archive_mode;" | grep -qi "on" \
  || echo "WARN: PostgreSQL archive_mode is not ON (enable archive_mode=on in compose.dm-b.yml for <=5m RPO PITR)"

if command -v sha256sum >/dev/null 2>&1; then
  (cd "${TARGET_DIR}" && sha256sum base.tar.gz > SHA256SUMS.txt)
else
  (cd "${TARGET_DIR}" && shasum -a 256 base.tar.gz > SHA256SUMS.txt)
fi

echo "[3/3] Pruning backups older than ${RETENTION_DAYS} days..."
find "${BACKUP_ROOT}" -maxdepth 1 -type d -name "base-*" -mtime "+${RETENTION_DAYS}" -exec rm -rf {} + || true

echo "PITR base backup stored at ${FINAL_FILE}"
