-- V005__token_events_and_outbox.sql
-- Append-only token_events ledger (with GAP-02 acted_by_external_user), Transactional Outbox, Operator Sessions & Breaks.

CREATE TABLE token_events (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    journey_id              BIGINT NOT NULL,
    stage_id                BIGINT,
    event_type              VARCHAR(64) NOT NULL,
    from_status             VARCHAR(32),
    to_status               VARCHAR(32),
    actor_id                VARCHAR(128) NOT NULL,
    client_id               VARCHAR(128),
    acted_by_external_user  VARCHAR(128),
    service_point_id        BIGINT REFERENCES service_points(id),
    reason_code             VARCHAR(64),
    payload                 JSONB NOT NULL DEFAULT '{}'::jsonb,
    trace_id                VARCHAR(64) NOT NULL,
    occurred_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (id, occurred_at)
) PARTITION BY RANGE (occurred_at);

CREATE TABLE token_events_default PARTITION OF token_events DEFAULT;
CREATE INDEX idx_token_events_journey ON token_events(tenant_id, journey_id, occurred_at);

CREATE TABLE outbox_events (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    event_id            UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    aggregate_type      VARCHAR(64) NOT NULL,
    aggregate_id        BIGINT NOT NULL,
    event_type          VARCHAR(64) NOT NULL,
    channel             VARCHAR(200) NOT NULL,
    payload             JSONB NOT NULL,
    status              VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    retry_count         INTEGER NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at        TIMESTAMPTZ
);

CREATE INDEX idx_outbox_pending ON outbox_events(status, created_at) WHERE status = 'PENDING';

CREATE TABLE operator_sessions (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    service_point_id    BIGINT NOT NULL REFERENCES service_points(id),
    operator_id         VARCHAR(128) NOT NULL,
    session_mode        VARCHAR(32) NOT NULL DEFAULT 'INTERACTIVE', -- INTERACTIVE | HEADLESS_HOST
    started_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    ended_at            TIMESTAMPTZ
);

CREATE TABLE operator_breaks (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    session_id          BIGINT NOT NULL REFERENCES operator_sessions(id),
    service_point_id    BIGINT NOT NULL REFERENCES service_points(id),
    operator_id         VARCHAR(128) NOT NULL,
    reason_code         VARCHAR(64) NOT NULL,
    reason_note         VARCHAR(255),
    started_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    ended_at            TIMESTAMPTZ
);

ALTER TABLE token_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE outbox_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE operator_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE operator_breaks ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_token_events ON token_events USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_outbox_events ON outbox_events USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_operator_sessions ON operator_sessions USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_operator_breaks ON operator_breaks USING (tenant_id = qms_current_tenant_id());
