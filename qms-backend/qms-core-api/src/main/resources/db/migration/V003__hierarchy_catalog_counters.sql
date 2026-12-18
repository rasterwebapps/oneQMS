-- V003__hierarchy_catalog_counters.sql
-- Configurable multi-tier hierarchy: Tenant -> Site -> Zone -> Service -> Service Point (Counter)
-- Hybrid Key Standard (DR-001): BIGINT IDENTITY PK on all tables + public_id UUIDv7 on exposed entities.

CREATE TABLE sites (
    id                          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id                   UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id                   BIGINT NOT NULL REFERENCES tenants(id),
    code                        VARCHAR(64) NOT NULL,
    name                        VARCHAR(200) NOT NULL,
    iana_timezone               VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
    business_day_rollover_time  TIME NOT NULL DEFAULT '00:00:00',
    operating_calendar          JSONB NOT NULL DEFAULT '{}'::jsonb,
    group_calling_config        JSONB NOT NULL DEFAULT '{"enabled":false,"groupSize":2}'::jsonb,
    is_active                   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                     BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_sites_tenant_code UNIQUE (tenant_id, code)
);

CREATE TABLE zones (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT NOT NULL REFERENCES sites(id),
    code                    VARCHAR(64) NOT NULL,
    floor_no                VARCHAR(32),
    names_i18n              JSONB NOT NULL DEFAULT '{}'::jsonb,
    directions_i18n         JSONB NOT NULL DEFAULT '{}'::jsonb,
    accepts_global_tokens   BOOLEAN NOT NULL DEFAULT TRUE,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_zones_site_code UNIQUE (site_id, code)
);

CREATE TABLE services (
    id                          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id                   UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id                   BIGINT NOT NULL REFERENCES tenants(id),
    site_id                     BIGINT NOT NULL REFERENCES sites(id),
    parent_service_id           BIGINT REFERENCES services(id),
    code                        VARCHAR(64) NOT NULL,
    names_i18n                  JSONB NOT NULL DEFAULT '{}'::jsonb,
    token_prefix                VARCHAR(16) NOT NULL DEFAULT 'A',
    token_format                VARCHAR(32) NOT NULL DEFAULT '{PREFIX}-{SEQ:3}',
    sla_wait_sec                INTEGER NOT NULL DEFAULT 900,
    sla_service_sec             INTEGER NOT NULL DEFAULT 600,
    is_internal_hidden_operator BOOLEAN NOT NULL DEFAULT FALSE,
    is_internal_hidden_display  BOOLEAN NOT NULL DEFAULT FALSE,
    workflow_type               VARCHAR(32) NOT NULL DEFAULT 'SINGLE',
    custom_form_schema          JSONB NOT NULL DEFAULT '{}'::jsonb,
    daily_capacity_cap          INTEGER,
    is_active                   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                     BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_services_site_code UNIQUE (site_id, code)
);

CREATE TABLE service_points (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT NOT NULL REFERENCES sites(id),
    zone_id                 BIGINT REFERENCES zones(id),
    code                    VARCHAR(64) NOT NULL,
    display_name_i18n       JSONB NOT NULL DEFAULT '{}'::jsonb,
    hardware_type           VARCHAR(32) NOT NULL DEFAULT 'PC_BROWSER',
    external_resource_id    VARCHAR(128),
    status                  VARCHAR(32) NOT NULL DEFAULT 'OFFLINE',
    roster_schedule         JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_service_points_site_code UNIQUE (site_id, code)
);

-- Internal M:N join table: id BIGINT IDENTITY only (DR-001)
CREATE TABLE service_point_services (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    service_point_id    BIGINT NOT NULL REFERENCES service_points(id) ON DELETE CASCADE,
    service_id          BIGINT NOT NULL REFERENCES services(id) ON DELETE CASCADE,
    preference_order    INTEGER NOT NULL DEFAULT 1,
    CONSTRAINT uq_sp_service UNIQUE (service_point_id, service_id)
);

CREATE TABLE visitor_categories (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    code                VARCHAR(64) NOT NULL,
    names_i18n          JSONB NOT NULL DEFAULT '{}'::jsonb,
    priority_weight     INTEGER NOT NULL DEFAULT 10,
    sla_multiplier      NUMERIC(4,2) NOT NULL DEFAULT 1.00,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    version             BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_categories_tenant_code UNIQUE (tenant_id, code)
);

-- Advisable Balanced Defaults (DEC-07) — 100% configurable per site/service
CREATE TABLE scheduling_policies (
    id                          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id                   BIGINT NOT NULL REFERENCES tenants(id),
    site_id                     BIGINT NOT NULL REFERENCES sites(id),
    policy_version              INTEGER NOT NULL DEFAULT 1,
    config_json                 JSONB NOT NULL DEFAULT '{
      "earlyCheckInMinutes": 30,
      "lateGraceMinutes": 15,
      "lateArrivalBehavior": "CONVERT_TO_WALKIN",
      "appointmentToWalkInRatio": "2:1",
      "maxRecallsBeforeSkip": 3,
      "callTimeoutSeconds": 180,
      "skippedReinstatementMinutes": 30,
      "reinstatementOffsetPositions": 2,
      "agingIntervalSeconds": 300,
      "agingWeight": 5,
      "forwardBackClosedFallback": "ROUTE_SAME_SERVICE_ELSE_ALERT_MANAGER"
    }'::jsonb,
    is_active                   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE sites ENABLE ROW LEVEL SECURITY;
ALTER TABLE zones ENABLE ROW LEVEL SECURITY;
ALTER TABLE services ENABLE ROW LEVEL SECURITY;
ALTER TABLE service_points ENABLE ROW LEVEL SECURITY;
ALTER TABLE service_point_services ENABLE ROW LEVEL SECURITY;
ALTER TABLE visitor_categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE scheduling_policies ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_sites ON sites USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_zones ON zones USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_services ON services USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_service_points ON service_points USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_sp_services ON service_point_services USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_categories ON visitor_categories USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_policies ON scheduling_policies USING (tenant_id = qms_current_tenant_id());
