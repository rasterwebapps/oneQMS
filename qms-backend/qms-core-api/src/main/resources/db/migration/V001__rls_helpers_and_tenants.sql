-- V001__rls_helpers_and_tenants.sql
-- Hybrid Key Standard (DR-001):
--   Every table uses id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY.
--   Externally exposed entities also include public_id UUID NOT NULL DEFAULT uuidv7() UNIQUE.
--   Strict tenant isolation via PostgreSQL 18 Row-Level Security using app.tenant_id (BIGINT).

CREATE OR REPLACE FUNCTION qms_current_tenant_id()
RETURNS BIGINT
LANGUAGE sql
STABLE
AS $$
    SELECT NULLIF(current_setting('app.tenant_id', true), '')::BIGINT;
$$;

CREATE TABLE tenants (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    code                    VARCHAR(64) NOT NULL UNIQUE,
    name                    VARCHAR(200) NOT NULL,
    terminology_overrides   JSONB NOT NULL DEFAULT '{}'::jsonb,
    default_locale          VARCHAR(16) NOT NULL DEFAULT 'en',
    supported_locales       JSONB NOT NULL DEFAULT '["en","ta","hi","ml","te","kn"]'::jsonb,
    global_token_entitled   BOOLEAN NOT NULL DEFAULT FALSE,
    retention_policy        JSONB NOT NULL DEFAULT '{"contactPiiDays":30,"tokenEventsMonths":24,"auditMonths":36,"securityLogsMinDays":180}'::jsonb,
    status                  VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE tenant_entitlements (
    id                          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id                   BIGINT NOT NULL REFERENCES tenants(id),
    max_sites                   INTEGER NOT NULL DEFAULT 1,
    max_active_service_points   INTEGER NOT NULL DEFAULT 25,
    enabled_features            JSONB NOT NULL DEFAULT '[]'::jsonb,
    valid_until                 TIMESTAMPTZ NOT NULL,
    grace_days                  INTEGER NOT NULL DEFAULT 14,
    last_seen_utc               TIMESTAMPTZ NOT NULL DEFAULT now(),
    signature_algorithm         VARCHAR(32) NOT NULL DEFAULT 'Ed25519',
    signed_payload              TEXT,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                     BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_tenant_entitlements_tenant UNIQUE (tenant_id)
);

CREATE TABLE api_clients (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    client_key          VARCHAR(128) NOT NULL UNIQUE,
    name                VARCHAR(200) NOT NULL,
    owner_contact       VARCHAR(255) NOT NULL,
    environment         VARCHAR(32) NOT NULL DEFAULT 'PRODUCTION',
    allowed_site_ids    JSONB NOT NULL DEFAULT '[]'::jsonb,
    allowed_scopes      JSONB NOT NULL DEFAULT '[]'::jsonb,
    allowed_ip_cidrs    JSONB NOT NULL DEFAULT '[]'::jsonb,
    status              VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    expires_at          TIMESTAMPTZ,
    last_used_at        TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    version             BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_api_clients_tenant_status ON api_clients(tenant_id, status);

ALTER TABLE tenant_entitlements ENABLE ROW LEVEL SECURITY;
ALTER TABLE api_clients ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_tenant_entitlements_isolation ON tenant_entitlements
    USING (tenant_id = qms_current_tenant_id());

CREATE POLICY rls_api_clients_isolation ON api_clients
    USING (tenant_id = qms_current_tenant_id());
