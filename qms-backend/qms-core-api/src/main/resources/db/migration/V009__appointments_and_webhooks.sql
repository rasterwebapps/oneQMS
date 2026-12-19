-- V009__appointments_and_webhooks.sql
-- Host Appointment Projections (FR-APT) & Signed Outbound Webhooks with SSRF Allow-List + Partitioned Deliveries (INT-WH)

CREATE TABLE appointments (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT NOT NULL REFERENCES sites(id),
    service_id              BIGINT NOT NULL REFERENCES services(id),
    external_ref            VARCHAR(128) NOT NULL,
    external_resource_id    VARCHAR(128), -- e.g. Consultant ID
    slot_start_utc          TIMESTAMPTZ NOT NULL,
    slot_end_utc            TIMESTAMPTZ NOT NULL,
    preferred_language      VARCHAR(16) NOT NULL DEFAULT 'en',
    status                  VARCHAR(32) NOT NULL DEFAULT 'BOOKED', -- BOOKED | CHECKED_IN | CANCELLED
    checked_in_journey_id   BIGINT,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_appointments_tenant_extref UNIQUE (tenant_id, external_ref)
);

CREATE TABLE webhook_subscriptions (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT REFERENCES sites(id),
    target_url              VARCHAR(1024) NOT NULL,
    event_types_json        JSONB NOT NULL DEFAULT '[]'::jsonb,
    signing_secret_ref      VARCHAR(255) NOT NULL,
    allow_lan_ip_dmb        BOOLEAN NOT NULL DEFAULT FALSE, -- Explicit DM-B LAN allow-list (INT-WH-004)
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE webhook_deliveries (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    subscription_id     BIGINT NOT NULL REFERENCES webhook_subscriptions(id) ON DELETE CASCADE,
    event_id            UUID NOT NULL,
    event_type          VARCHAR(64) NOT NULL,
    payload             JSONB NOT NULL,
    status              VARCHAR(32) NOT NULL DEFAULT 'PENDING', -- PENDING | DELIVERED | RETRYING | DLQ
    attempt_count       INTEGER NOT NULL DEFAULT 0,
    last_http_status    INTEGER,
    next_retry_at       TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);

CREATE TABLE webhook_deliveries_default PARTITION OF webhook_deliveries DEFAULT;

ALTER TABLE appointments ENABLE ROW LEVEL SECURITY;
ALTER TABLE webhook_subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE webhook_deliveries ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_appointments ON appointments USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_webhook_subs ON webhook_subscriptions USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_webhook_deliveries ON webhook_deliveries USING (tenant_id = qms_current_tenant_id());
