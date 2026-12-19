#!/usr/bin/env bash
# Non-production staging/testing-server Keycloak user bootstrapper.
# Creates test users with tenant_id=1 and assigned realm roles (NEVER run with default passwords in production).
set -euo pipefail

KC_URL="${KC_URL:-http://localhost:8081}"
KC_ADMIN_USER="${KC_ADMIN_USER:-admin}"
KC_ADMIN_PASSWORD="${KC_ADMIN_PASSWORD:?Set KC_ADMIN_PASSWORD}"
TEST_USER_PASSWORD="${QMS_TEST_USER_PASSWORD:?Set QMS_TEST_USER_PASSWORD}"
TENANT_ID="${QMS_BOOTSTRAP_TENANT_ID:-1}"
REALM="${KC_REALM:-oneqms}"

TOKEN="$(curl -fsS -X POST "${KC_URL}/realms/master/protocol/openid-connect/token" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "client_id=admin-cli" \
  -d "username=${KC_ADMIN_USER}" \
  -d "password=${KC_ADMIN_PASSWORD}" \
  -d "grant_type=password" | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')"

create_user() {
  local username="$1"
  local role="$2"
  local email="${username}@oneqms.local"

  curl -fsS -o /dev/null -w "%{http_code}" -X POST "${KC_URL}/admin/realms/${REALM}/users" \
    -H "Authorization: Bearer ${TOKEN}" \
    -H "Content-Type: application/json" \
    -d "{
      \"username\": \"${username}\",
      \"email\": \"${email}\",
      \"enabled\": true,
      \"emailVerified\": true,
      \"attributes\": { \"tenant_id\": [\"${TENANT_ID}\"] },
      \"credentials\": [{ \"type\": \"password\", \"value\": \"${TEST_USER_PASSWORD}\", \"temporary\": false }]
    }" >/dev/null || true

  local user_id
  user_id="$(curl -fsS "${KC_URL}/admin/realms/${REALM}/users?username=${username}&exact=true" \
    -H "Authorization: Bearer ${TOKEN}" | python3 -c 'import sys,json; print(json.load(sys.stdin)[0]["id"])')"

  local role_json
  role_json="$(curl -fsS "${KC_URL}/admin/realms/${REALM}/roles/${role}" \
    -H "Authorization: Bearer ${TOKEN}")"

  curl -fsS -X POST "${KC_URL}/admin/realms/${REALM}/users/${user_id}/role-mappings/realm" \
    -H "Authorization: Bearer ${TOKEN}" \
    -H "Content-Type: application/json" \
    -d "[${role_json}]" >/dev/null

  echo "Bootstrapped test user '${username}' (role=${role}, tenant_id=${TENANT_ID})"
}

create_user "qms-platform-admin" "PLATFORM_ADMIN"
create_user "qms-tenant-admin"   "TENANT_ADMIN"
create_user "qms-site-manager"   "SITE_MANAGER"
create_user "qms-operator"       "OPERATOR"
create_user "qms-analyst"        "ANALYST"
create_user "qms-device-kiosk"   "DEVICE"
