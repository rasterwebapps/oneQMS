-- V010__signage_cms_and_chat.sql
-- Promotional Video CMS (FR-DSP-007), HQ-Locked Mandatory Ads, Emergency Broadcast (<2s, FR-DSP-009) & Operator Chat

CREATE TABLE media_assets (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    site_id             BIGINT REFERENCES sites(id), -- NULL = Central HQ asset
    name                VARCHAR(200) NOT NULL,
    mime_type           VARCHAR(64) NOT NULL, -- video/mp4 | video/webm | image/png | image/jpeg
    size_bytes          BIGINT NOT NULL,
    sha256_hex          VARCHAR(64) NOT NULL,
    relative_object_key VARCHAR(512) NOT NULL, -- DR-008: relative BlobStoragePort key only
    duration_seconds    INTEGER NOT NULL DEFAULT 10,
    uploaded_by         VARCHAR(128) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE signage_playlists (
    id                          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id                   UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id                   BIGINT NOT NULL REFERENCES tenants(id),
    site_id                     BIGINT REFERENCES sites(id), -- NULL = All-sites Central HQ playlist
    name                        VARCHAR(200) NOT NULL,
    items_json                  JSONB NOT NULL DEFAULT '[]'::jsonb,
    hq_locked                   BOOLEAN NOT NULL DEFAULT FALSE, -- Mandatory compliance ad (cannot be removed by Site Manager)
    audio_muted_default         BOOLEAN NOT NULL DEFAULT TRUE,
    auto_duck_during_voice      BOOLEAN NOT NULL DEFAULT TRUE,
    idle_fullscreen_timeout_sec INTEGER NOT NULL DEFAULT 300,
    schedule_json               JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_active                   BOOLEAN NOT NULL DEFAULT TRUE,
    created_by                  VARCHAR(128) NOT NULL,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                     BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE emergency_broadcasts (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           UUID NOT NULL DEFAULT uuidv7() UNIQUE,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    site_id             BIGINT NOT NULL REFERENCES sites(id),
    target_display_ids  JSONB NOT NULL DEFAULT '["ALL"]'::jsonb,
    message_i18n        JSONB NOT NULL,
    play_audio          BOOLEAN NOT NULL DEFAULT TRUE,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    triggered_by        VARCHAR(128) NOT NULL,
    triggered_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    cleared_by          VARCHAR(128),
    cleared_at          TIMESTAMPTZ
);

CREATE TABLE chat_messages (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT NOT NULL REFERENCES tenants(id),
    site_id             BIGINT NOT NULL REFERENCES sites(id),
    room_id             VARCHAR(128) NOT NULL,
    sender_id           VARCHAR(128) NOT NULL,
    sender_role         VARCHAR(32) NOT NULL,
    body                TEXT NOT NULL,
    sent_at             TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE media_assets ENABLE ROW LEVEL SECURITY;
ALTER TABLE signage_playlists ENABLE ROW LEVEL SECURITY;
ALTER TABLE emergency_broadcasts ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_messages ENABLE ROW LEVEL SECURITY;

CREATE POLICY rls_media_assets ON media_assets USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_signage_playlists ON signage_playlists USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_emergency_broadcasts ON emergency_broadcasts USING (tenant_id = qms_current_tenant_id());
CREATE POLICY rls_chat_messages ON chat_messages USING (tenant_id = qms_current_tenant_id());
