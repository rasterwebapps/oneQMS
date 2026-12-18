#!/usr/bin/env bash
# Generates typed Java, TypeScript, and Python client SDKs from docs/contracts/openapi.yaml (INT-API-007).
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SPEC="${REPO_ROOT}/docs/contracts/openapi.yaml"
OUT_ROOT="${1:-${REPO_ROOT}/dist/sdks}"

mkdir -p "${OUT_ROOT}"
OUT_ABS="$(cd "${OUT_ROOT}" && pwd)"
echo "Generating oneQMS client SDKs from ${SPEC} into ${OUT_ABS}..."

docker run --rm -v "${REPO_ROOT}:/local:ro" -v "${OUT_ABS}:/out" openapitools/openapi-generator-cli:v7.12.0 generate \
  -i /local/docs/contracts/openapi.yaml -g java --library native -o /out/java \
  --additional-properties=groupId=com.oneqms,artifactId=oneqms-client-sdk

docker run --rm -v "${REPO_ROOT}:/local:ro" -v "${OUT_ABS}:/out" openapitools/openapi-generator-cli:v7.12.0 generate \
  -i /local/docs/contracts/openapi.yaml -g typescript-fetch -o /out/typescript

docker run --rm -v "${REPO_ROOT}:/local:ro" -v "${OUT_ABS}:/out" openapitools/openapi-generator-cli:v7.12.0 generate \
  -i /local/docs/contracts/openapi.yaml -g python -o /out/python

echo "Generated Java, TypeScript, and Python SDKs in ${OUT_ABS}."
