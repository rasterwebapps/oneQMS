-- V007__displays_layouts_and_devices.sql
-- Per-TDU Layouts, Multi-Section Counter Grouping, Synced Languages, Operator Requests & Device Fleet

CREATE TABLE display_units (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT NOT NULL REFERENCES sites(id),
    zone_id                 BIGINT REFERENCES zones(id),
    code                    VARCHAR(64) NOT NULL,
    name                    VARCHAR(200) NOT NULL,
    layout_preset           VARCHAR(48) NOT NULL DEFAULT 'SPLIT_LEFT_TOKENS_RIGHT_VIDEO',
    split_ratio             VARCHAR(16) NOT NULL DEFAULT 'RATIO_65_35',
    orientation             VARCHAR(24) NOT NULL DEFAULT 'LANDSCAPE_16_9',
    protocol_profile        VARCHAR(24) NOT NULL DEFAULT 'FULL_WEB', -- FULL_WEB | COMPACT_SOC | LEGACY_BRIDGE
    languages_json          JSONB NOT NULL DEFAULT '["en"]'::jsonb, -- Unified Display + Voice sync (DEC-04)
    rows_per_page           INTEGER NOT NULL DEFAULT 8,
    pagination_seconds      INTEGER NOT NULL DEFAULT 8,
    ticker_text_i18n        JSONB NOT NULL DEFAULT '{}'::jsonb,
    theme_config_json       JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_display_units_site_code UNIQUE (site_id, code)
);

-- Internal M:N grouping table (e.g. Section 1: Doctors 1-6, Section 2: Cash 1-4): id BIGINT IDENTITY only
CREATE TABLE display_unit_sections (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    display_unit_id     BIGINT NOT NULL REFERENCES display_units(id) ON DELETE CASCADE,
    section_order       INTEGER NOT NULL DEFAULT 1,
    title_i18n          JSONB NOT NULL DEFAULT '{}'::jsonb,
    binding_mode        VARCHAR(32) NOT NULL DEFAULT 'EXPLICIT_COUNTERS', -- EXPLICIT_COUNTERS | DYNAMIC_ZONE | DYNAMIC_SERVICE
    target_ids_json     JSONB NOT NULL DEFAULT '[]'::jsonb
);

CREATE TABLE display_language_requests (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id               BIGINT NOT NULL REFERENCES tenants(id),
    site_id                 BIGINT NOT NULL REFERENCES sites(id),
    display_unit_id         BIGINT NOT NULL REFERENCES display_units(id) ON DELETE CASCADE,
    requested_languages     JSONB NOT NULL,
    reason                  TEXT NOT NULL,
    requested_by            VARCHAR(128) NOT NULL,
    status                  VARCHAR(32) NOT NULL DEFAULT 'PENDING', -- PENDING | APPROVED | REJECTED
    reviewed_by             VARCHAR(128),
    review_note             TEXT,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_at             TIMESTAMPTZ
);

CREATE TABLE devices (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    site_id             BIGINT NOT NULL REFERENCES sites(id),
    zone_id             BIGINT REFERENCES zones(id),
    display_unit_id     BIGINT REFERENCES display_units(id),
    device_type         VARCHAR(32) NOT NULL, -- KIOSK | MASTER_DISPLAY | COUNTER_DISPLAY | SOC_LED | CALL_PAD | PRINT_AGENT
    provisioning_mode   VARCHAR(32) NOT NULL DEFAULT 'RFC8628_PAIRING', -- RFC8628_PAIRING | PRE_PROVISIONED_SOC
    pairing_code        VARCHAR(16),
    name                VARCHAR(200) NOT NULL,
    app_version         VARCHAR(64),
    status              VARCHAR(32) NOT NULL DEFAULT 'PENDING_PAIRING', -- PENDING_PAIRING | ACTIVE | OFFLINE | REVOKED
    last_heartbeat_at   TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    version             BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE device_telemetry (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    device_id           BIGINT NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
    event_code          VARCHAR(48) NOT NULL, -- HEARTBEAT | PAPER_LOW | PAPER_OUT | PAPER_JAM | COVER_OPEN | DEVICE_FAULT
    severity            VARCHAR(16) NOT NULL DEFAULT 'INFO', -- INFO | WARN | CRITICAL
    details_json        JSONB NOT NULL DEFAULT '{}'::jsonb,
    recorded_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE display_units ENABLE ROW LEVEL SECURITY;
ALTER TABLE display_unit_sections ENABLE ROW LEVEL SECURITY;
ALTER TABLE display_language_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE device_telemetry ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_display_units ON display_units USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_display_sections ON display_unit_sections USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_display_lang_req ON display_language_requests USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_devices ON devices USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_device_telemetry ON device_telemetry USING (tenant_id = qms_current_tenant_id());
