-- V008__audio_tts_and_ticket_templates.sql
-- 6-Language 2-Clause -16 LUFS Neural TTS Cache Index (relative BlobStoragePort keys only, DR-008) & Ticket Templates

CREATE TABLE audio_language_configs (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    site_id             BIGINT REFERENCES sites(id),
    language_code       VARCHAR(16) NOT NULL,
    voice_mode          VARCHAR(40) NOT NULL DEFAULT 'TWO_CHUNK_PREWARMED_NEURAL',
    provider_id         VARCHAR(64) NOT NULL DEFAULT 'OFFLINE_PIPER_INDIC',
    voice_id            VARCHAR(128) NOT NULL,
    clause1_template    VARCHAR(255) NOT NULL,
    clause2_template    VARCHAR(255) NOT NULL,
    speech_rate         NUMERIC(3,2) NOT NULL DEFAULT 1.00,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_audio_lang_cfg UNIQUE NULLS NOT DISTINCT (tenant_id, site_id, language_code)
);

CREATE TABLE audio_cache_index (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    language_code       VARCHAR(16) NOT NULL,
    voice_id            VARCHAR(128) NOT NULL,
    text_sha256         VARCHAR(64) NOT NULL,
    relative_object_key VARCHAR(512) NOT NULL, -- DR-008: relative BlobStoragePort key only
    lufs_normalized     BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_audio_cache_hash UNIQUE (tenant_id, language_code, voice_id, text_sha256)
);

CREATE TABLE ticket_templates (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    site_id             BIGINT NOT NULL REFERENCES sites(id),
    paper_width_mm      INTEGER NOT NULL DEFAULT 58, -- 58 or 80
    logo_object_key     VARCHAR(512),
    header_i18n         JSONB NOT NULL DEFAULT '{}'::jsonb,
    footer_i18n         JSONB NOT NULL DEFAULT '{}'::jsonb,
    show_waiting_count  BOOLEAN NOT NULL DEFAULT TRUE,
    show_eta            BOOLEAN NOT NULL DEFAULT TRUE,
    show_qr_code        BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    version             BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE kiosk_info_pages (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    site_id             BIGINT NOT NULL REFERENCES sites(id),
    slug                VARCHAR(64) NOT NULL,
    title_i18n          JSONB NOT NULL DEFAULT '{}'::jsonb,
    body_markdown_i18n  JSONB NOT NULL DEFAULT '{}'::jsonb,
    display_order       INTEGER NOT NULL DEFAULT 1,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_kiosk_info_slug UNIQUE (site_id, slug)
);

ALTER TABLE audio_language_configs ENABLE ROW LEVEL SECURITY;
ALTER TABLE audio_cache_index ENABLE ROW LEVEL SECURITY;
ALTER TABLE ticket_templates ENABLE ROW LEVEL SECURITY;
ALTER TABLE kiosk_info_pages ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_audio_lang_cfg ON audio_language_configs USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_audio_cache ON audio_cache_index USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_ticket_templates ON ticket_templates USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_kiosk_info ON kiosk_info_pages USING (tenant_id = qms_current_tenant_id());
