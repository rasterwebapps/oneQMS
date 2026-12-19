-- V012: Phase 4 Growth Modules — Visitor Feedback (CSAT), India DLT Templates, and Hybrid Edge (DM-C) Sync
-- Hybrid Primary Key Standard (DR-001): BIGINT IDENTITY PK + uuidv7() public_id on exposed sync batches + strict RLS.

CREATE TABLE visitor_feedback (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES tenants(id),
    site_id BIGINT NOT NULL REFERENCES sites(id),
    journey_public_id UUID NOT NULL,
    rating SMALLINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment_text VARCHAR(500),
    locale VARCHAR(16) NOT NULL DEFAULT 'en',
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_visitor_feedback_site_time ON visitor_feedback (tenant_id, site_id, submitted_at DESC);

ALTER TABLE visitor_feedback ENABLE ROW LEVEL SECURITY;
ALTER TABLE visitor_feedback FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_visitor_feedback_tenant ON visitor_feedback
    USING (tenant_id = qms_current_tenant_id())
    WITH CHECK (tenant_id = qms_current_tenant_id());

CREATE TABLE notification_dlt_templates (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES tenants(id),
    channel VARCHAR(24) NOT NULL CHECK (channel IN ('EMAIL', 'SMS', 'WHATSAPP')),
    template_code VARCHAR(64) NOT NULL,
    dlt_entity_id VARCHAR(64),
    dlt_template_id VARCHAR(64),
    enabled BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, channel, template_code)
);

ALTER TABLE notification_dlt_templates ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification_dlt_templates FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_notification_dlt_templates_tenant ON notification_dlt_templates
    USING (tenant_id = qms_current_tenant_id())
    WITH CHECK (tenant_id = qms_current_tenant_id());

CREATE TABLE edge_sync_batches (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id BIGINT NOT NULL REFERENCES tenants(id),
    site_id BIGINT NOT NULL REFERENCES sites(id),
    edge_node_id VARCHAR(120) NOT NULL,
    batch_seq BIGINT NOT NULL CHECK (batch_seq > 0),
    event_count INTEGER NOT NULL CHECK (event_count >= 0),
    payload_sha256 VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL CHECK (status IN ('ACCEPTED', 'DUPLICATE', 'CONFLICT_RESOLVED')),
    received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, edge_node_id, batch_seq)
);

ALTER TABLE edge_sync_batches ENABLE ROW LEVEL SECURITY;
ALTER TABLE edge_sync_batches FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_edge_sync_batches_tenant ON edge_sync_batches
    USING (tenant_id = qms_current_tenant_id())
    WITH CHECK (tenant_id = qms_current_tenant_id());
