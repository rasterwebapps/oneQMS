#!/usr/bin/env bash
# Initializes isolated Keycloak database and non-superuser NOBYPASSRLS runtime user for oneQMS (AC-10).
set -euo pipefail

APP_USER="${QMS_APP_DB_USER:-oneqms_app}"
APP_PASS="${QMS_APP_DB_PASSWORD:-change-me-app-local}"

mkdir -p /var/lib/postgresql/wal_archive
chown -R postgres:postgres /var/lib/postgresql/wal_archive || true

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<-EOSQL
    SELECT 'CREATE DATABASE keycloak'
    WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'keycloak')\gexec

    DO \$\$
    BEGIN
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'qms_app') THEN
            CREATE ROLE qms_app NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${APP_USER}') THEN
            EXECUTE format('CREATE ROLE %I LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS IN ROLE qms_app', '${APP_USER}', '${APP_PASS}');
        END IF;
    END
    \$\$;

    GRANT CONNECT ON DATABASE "${POSTGRES_DB}" TO "${APP_USER}";
    GRANT USAGE ON SCHEMA public TO qms_app;
EOSQL
