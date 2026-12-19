-- V002__audit_log_partitioned.sql
-- Immutable, monthly range-partitioned security & configuration audit ledger (FR-AUD-001, DR-003).
-- Internal log table uses id BIGINT IDENTITY only (composite PK with partition key occurred_at).

CREATE TABLE audit_logs (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    tenant_id       BIGINT NOT NULL REFERENCES tenants(id),
    actor_id        VARCHAR(128) NOT NULL,
    client_id       VARCHAR(128),
    source_ip       VARCHAR(64),
    action          VARCHAR(100) NOT NULL,
    resource_type   VARCHAR(64) NOT NULL,
    resource_id     VARCHAR(128) NOT NULL,
    decision        VARCHAR(32) NOT NULL,
    reason          TEXT,
    before_state    JSONB,
    after_state     JSONB,
    trace_id        VARCHAR(64) NOT NULL,
    occurred_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (id, occurred_at)
) PARTITION BY RANGE (occurred_at);

CREATE TABLE audit_logs_default PARTITION OF audit_logs DEFAULT;

CREATE INDEX idx_audit_logs_tenant_time ON audit_logs(tenant_id, occurred_at DESC);
CREATE INDEX idx_audit_logs_trace ON audit_logs(trace_id);

ALTER TABLE audit_logs ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_audit_logs_isolation ON audit_logs
    USING (tenant_id = qms_current_tenant_id());
