#!/usr/bin/env bash
# End-to-end verification suite for the Docker build/staging server.
# Verifies: 10-year license hygiene (no MinIO/Redis), Gradle checks, Frontend/Agent/TTS suites,
# PostgreSQL 18 Flyway V001..V013 + strict non-superuser RLS cross-tenant isolation, and Valkey health.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

echo "[1/5] License hygiene gate — verifying ZERO MinIO or proprietary Redis in compose/infra..."
if grep -RniE 'minio/minio|image:[[:space:]]*redis:' "${REPO_ROOT}/qms-infra/docker-compose" "${REPO_ROOT}/qms-infra/helm"; then
  echo "FAIL: Forbidden MinIO or proprietary Redis reference detected!"
  exit 1
fi
echo "PASS: Clean Apache 2.0 / BSD-3-Clause / PostgreSQL stack confirmed."

echo "[2/5] Running backend Gradle check (Spring Modulith, ArchUnit, AC-14 Route Scanner, License & OpenAPI gates)..."
(cd "${REPO_ROOT}/qms-backend" && ./gradlew check licenseHygieneCheck openApiContractCheck --no-daemon)

echo "[3/5] Running frontend, local device-agent, offline TTS sidecar, and host harness suites..."
node --test "${REPO_ROOT}/qms-frontend/libs/qms-i18n/test/"*.test.mjs "${REPO_ROOT}/qms-frontend/tests/"*.test.mjs
node --test "${REPO_ROOT}/qms-device-agent/test/"*.test.mjs
node --test "${REPO_ROOT}/qms-infra/qa/mock-host-harness.test.mjs"
python3 -m unittest discover -s "${REPO_ROOT}/qms-tts-sidecar/tests" -t "${REPO_ROOT}/qms-tts-sidecar" -v

echo "[4/5] Booting PostgreSQL 18 + Valkey via compose.dev.yml..."
docker compose -f "${REPO_ROOT}/qms-infra/docker-compose/compose.dev.yml" up -d postgres valkey
for i in $(seq 1 30); do
  if docker exec oneqms-postgres pg_isready -U oneqms -d oneqms >/dev/null 2>&1; then
    break
  fi
  if [[ "$i" -eq 30 ]]; then
    echo "FAIL: PostgreSQL 18 did not become ready within 30 seconds"
    exit 1
  fi
  sleep 1
done

echo "[5/5] Applying migrations to ephemeral verification DB and executing strict non-superuser RLS proof..."
docker exec oneqms-postgres psql -v ON_ERROR_STOP=1 -U oneqms -d postgres -c "DROP DATABASE IF EXISTS oneqms_verify;" >/dev/null
docker exec oneqms-postgres psql -v ON_ERROR_STOP=1 -U oneqms -d postgres -c "CREATE DATABASE oneqms_verify;" >/dev/null
for sql in "${REPO_ROOT}"/qms-backend/qms-core-api/src/main/resources/db/migration/V*.sql; do
  echo "  -> Applying $(basename "${sql}")"
  docker exec -i oneqms-postgres psql -v ON_ERROR_STOP=1 -U oneqms -d oneqms_verify < "${sql}" >/dev/null
done

docker exec -i oneqms-postgres psql -v ON_ERROR_STOP=1 -U oneqms -d oneqms_verify < "${REPO_ROOT}/qms-infra/scripts/rls-smoke-test.sql"
docker exec oneqms-postgres psql -v ON_ERROR_STOP=1 -U oneqms -d postgres -c "DROP DATABASE IF EXISTS oneqms_verify;" >/dev/null
docker exec oneqms-valkey valkey-cli ping

echo "ALL SERVER VERIFICATION CHECKS PASSED!"
