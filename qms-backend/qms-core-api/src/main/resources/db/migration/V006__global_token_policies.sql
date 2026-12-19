-- V006__global_token_policies.sql
-- On-Demand Global Token Mode (OFF by default) + Mid-Day Change Guard & Scheduled Rollover (DEC-05, GAP-08)

CREATE TABLE global_token_policies (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT REFERENCES sites(id), -- NULL = Tenant default
    enabled                 BOOLEAN NOT NULL DEFAULT FALSE,
    uniqueness_scope        VARCHAR(16) NOT NULL DEFAULT 'SITE', -- SITE | TENANT
    reset_period            VARCHAR(16) NOT NULL DEFAULT 'DAILY', -- DAILY | WEEKLY | MONTHLY | NEVER
    token_prefix            VARCHAR(16) NOT NULL DEFAULT 'G',
    token_format            VARCHAR(32) NOT NULL DEFAULT 'G-{SEQ:4}',
    participating_zone_ids  JSONB NOT NULL DEFAULT '["ALL"]'::jsonb,
    allow_parallel_queues   BOOLEAN NOT NULL DEFAULT FALSE,
    allow_mixed_mode        BOOLEAN NOT NULL DEFAULT TRUE,
    auto_expire_policy      VARCHAR(32) NOT NULL DEFAULT 'EOD',
    updated_by              VARCHAR(128) NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_global_policy_scope UNIQUE NULLS NOT DISTINCT (tenant_id, site_id)
);

CREATE TABLE scheduled_policy_changes (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT REFERENCES sites(id),
    target_enabled          BOOLEAN NOT NULL,
    target_policy_json      JSONB NOT NULL,
    scheduled_for_utc       TIMESTAMPTZ NOT NULL,
    reason                  TEXT NOT NULL,
    requested_by            VARCHAR(128) NOT NULL,
    status                  VARCHAR(32) NOT NULL DEFAULT 'SCHEDULED', -- SCHEDULED | APPLIED | CANCELLED
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    applied_at              TIMESTAMPTZ
);

ALTER TABLE global_token_policies ENABLE ROW LEVEL SECURITY;
ALTER TABLE scheduled_policy_changes ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_global_policies ON global_token_policies USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_scheduled_changes ON scheduled_policy_changes USING (tenant_id = qms_current_tenant_id());
