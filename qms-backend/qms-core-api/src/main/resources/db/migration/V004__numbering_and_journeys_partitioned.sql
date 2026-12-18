-- V004__numbering_and_journeys_partitioned.sql
-- Atomic PostgreSQL numbering counters + Two-Level Token Journeys & Stages (Monthly Partitioned)

CREATE TABLE numbering_counter (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id       BIGINT NOT NULL REFERENCES tenants(id),
    scope           VARCHAR(16) NOT NULL, -- SERVICE | SITE | GLOBAL
    scope_ref       VARCHAR(128) NOT NULL,
    period_key      VARCHAR(32) NOT NULL, -- e.g. 2026-12-18
    last_value      BIGINT NOT NULL DEFAULT 0,
    counter_mode    VARCHAR(16) NOT NULL DEFAULT 'STRICT',
    version         BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_numbering_counter UNIQUE (tenant_id, scope, scope_ref, period_key)
);

CREATE TABLE token_journeys (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY,
    public_id           UUID NOT NULL DEFAULT uuidv7(),
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    origin_site_id      BIGINT NOT NULL REFERENCES sites(id),
    current_site_id     BIGINT NOT NULL REFERENCES sites(id),
    business_date       DATE NOT NULL,
    token_number        VARCHAR(40) NOT NULL,
    base_number         VARCHAR(32) NOT NULL,
    group_subscript     VARCHAR(8),
    number_scope        VARCHAR(16) NOT NULL DEFAULT 'SITE',
    is_roaming          BOOLEAN NOT NULL DEFAULT FALSE,
    category_id         BIGINT REFERENCES visitor_categories(id),
    source_channel      VARCHAR(32) NOT NULL,
    external_ref        VARCHAR(128),
    preferred_language  VARCHAR(16) NOT NULL DEFAULT 'en',
    display_label       VARCHAR(80),
    contact_encrypted   BYTEA,
    custom_data         JSONB NOT NULL DEFAULT '{}'::jsonb,
    journey_status      VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    policy_version_id   BIGINT REFERENCES scheduling_policies(id),
    issued_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at          TIMESTAMPTZ,
    closed_at           TIMESTAMPTZ,
    version             BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id, issued_at),
    CONSTRAINT uq_token_journeys_public_id UNIQUE (public_id, issued_at)
) PARTITION BY RANGE (issued_at);

CREATE TABLE token_journeys_default PARTITION OF token_journeys DEFAULT;

CREATE INDEX idx_journeys_tenant_date_number ON token_journeys(tenant_id, business_date, token_number);
CREATE INDEX idx_journeys_external_ref ON token_journeys(tenant_id, external_ref) WHERE external_ref IS NOT NULL;

CREATE TABLE token_stages (
    id                          BIGINT GENERATED ALWAYS AS IDENTITY,
    public_id                   UUID NOT NULL DEFAULT uuidv7(),
    tenant_id                   BIGINT NOT NULL REFERENCES tenants(id),
    journey_id                  BIGINT NOT NULL,
    journey_issued_at           TIMESTAMPTZ NOT NULL,
    sequence_order              INTEGER NOT NULL DEFAULT 1,
    site_id                     BIGINT NOT NULL REFERENCES sites(id),
    zone_id                     BIGINT REFERENCES zones(id),
    service_id                  BIGINT NOT NULL REFERENCES services(id),
    enqueue_source              VARCHAR(32) NOT NULL DEFAULT 'INITIAL_ISSUE',
    assigned_service_point_id   BIGINT REFERENCES service_points(id),
    return_to_service_point_id  BIGINT REFERENCES service_points(id),
    priority_score              INTEGER NOT NULL DEFAULT 0,
    stage_status                VARCHAR(32) NOT NULL DEFAULT 'WAITING',
    recall_count                INTEGER NOT NULL DEFAULT 0,
    attempt_no                  INTEGER NOT NULL DEFAULT 1,
    enqueued_at                 TIMESTAMPTZ NOT NULL DEFAULT now(),
    called_at                   TIMESTAMPTZ,
    serving_started_at          TIMESTAMPTZ,
    completed_at                TIMESTAMPTZ,
    wait_breached               BOOLEAN NOT NULL DEFAULT FALSE,
    service_breached            BOOLEAN NOT NULL DEFAULT FALSE,
    version                     BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id, enqueued_at),
    CONSTRAINT uq_token_stages_public_id UNIQUE (public_id, enqueued_at)
) PARTITION BY RANGE (enqueued_at);

CREATE TABLE token_stages_default PARTITION OF token_stages DEFAULT;

CREATE INDEX idx_stages_call_next_hot ON token_stages(tenant_id, site_id, service_id, stage_status, priority_score DESC, enqueued_at ASC);

CREATE TABLE token_remarks (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    journey_id          BIGINT NOT NULL,
    stage_id            BIGINT NOT NULL,
    service_point_id    BIGINT NOT NULL REFERENCES service_points(id),
    operator_id         VARCHAR(128) NOT NULL,
    remark_text         TEXT NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE idempotency_records (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    idempotency_key     VARCHAR(128) NOT NULL,
    request_hash        VARCHAR(64) NOT NULL,
    response_status     INTEGER NOT NULL,
    response_body       JSONB NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_idempotency_tenant_key UNIQUE (tenant_id, idempotency_key)
);

ALTER TABLE numbering_counter ENABLE ROW LEVEL SECURITY;
ALTER TABLE token_journeys ENABLE ROW LEVEL SECURITY;
ALTER TABLE token_stages ENABLE ROW LEVEL SECURITY;
ALTER TABLE token_remarks ENABLE ROW LEVEL SECURITY;
ALTER TABLE idempotency_records ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_numbering_counter ON numbering_counter USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_token_journeys ON token_journeys USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_token_stages ON token_stages USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_token_remarks ON token_remarks USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_idempotency ON idempotency_records USING (tenant_id = qms_current_tenant_id());
