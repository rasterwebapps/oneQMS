-- V011__reporting_rollups_and_notifications.sql
-- Pre-Aggregated OLAP Rollups (DR-006 — never scan live token_events), R1 SMTP Alerts & P4 Consent/DLT Hooks (DEC-14)

CREATE TABLE rollup_hourly_service_stats (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT NOT NULL REFERENCES sites(id),
    service_id              BIGINT NOT NULL REFERENCES services(id),
    bucket_hour_utc         TIMESTAMPTZ NOT NULL,
    tokens_issued           INTEGER NOT NULL DEFAULT 0,
    tokens_completed        INTEGER NOT NULL DEFAULT 0,
    tokens_skipped          INTEGER NOT NULL DEFAULT 0,
    avg_wait_seconds        INTEGER NOT NULL DEFAULT 0,
    max_wait_seconds        INTEGER NOT NULL DEFAULT 0,
    avg_service_seconds     INTEGER NOT NULL DEFAULT 0,
    max_service_seconds     INTEGER NOT NULL DEFAULT 0,
    wait_sla_breaches       INTEGER NOT NULL DEFAULT 0,
    service_sla_breaches    INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uq_rollup_hourly_svc UNIQUE (tenant_id, site_id, service_id, bucket_hour_utc)
);

CREATE TABLE rollup_daily_operator_stats (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT NOT NULL REFERENCES sites(id),
    business_date           DATE NOT NULL,
    operator_id             VARCHAR(128) NOT NULL,
    tokens_served           INTEGER NOT NULL DEFAULT 0,
    avg_service_seconds     INTEGER NOT NULL DEFAULT 0,
    total_break_seconds     INTEGER NOT NULL DEFAULT 0,
    sla_compliance_pct      NUMERIC(5,2) NOT NULL DEFAULT 100.00,
    CONSTRAINT uq_rollup_daily_opr UNIQUE (tenant_id, site_id, business_date, operator_id)
);

CREATE TABLE notification_configs (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    channel             VARCHAR(32) NOT NULL, -- EMAIL (R1) | SMS | WHATSAPP | PUSH (P4)
    provider_id         VARCHAR(64) NOT NULL,
    config_json         JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_notification_cfg UNIQUE (tenant_id, channel)
);

-- Phase 4 schema hooks (DEC-14 / FR-NTF-003): consent capture & India TRAI DLT template mapping
CREATE TABLE notification_templates (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    channel             VARCHAR(32) NOT NULL,
    template_code       VARCHAR(64) NOT NULL,
    language_code       VARCHAR(16) NOT NULL,
    dlt_template_id     VARCHAR(64),
    body_template       TEXT NOT NULL,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_ntf_template UNIQUE (tenant_id, channel, template_code, language_code)
);

CREATE TABLE notification_consents (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    journey_id          BIGINT NOT NULL,
    channel             VARCHAR(32) NOT NULL,
    consented           BOOLEAN NOT NULL DEFAULT FALSE,
    opted_out_at        TIMESTAMPTZ,
    captured_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE rollup_hourly_service_stats ENABLE ROW LEVEL SECURITY;
ALTER TABLE rollup_daily_operator_stats ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification_configs ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification_templates ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification_consents ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_rollup_hourly ON rollup_hourly_service_stats USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_rollup_daily ON rollup_daily_operator_stats USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_ntf_cfg ON notification_configs USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_ntf_tpl ON notification_templates USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_ntf_consent ON notification_consents USING (tenant_id = qms_current_tenant_id());
