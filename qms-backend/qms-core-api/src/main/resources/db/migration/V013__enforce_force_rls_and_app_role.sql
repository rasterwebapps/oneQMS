-- V013__enforce_force_rls_and_app_role.sql
-- Expand-and-Contract Security Hardening Migration (AC-10, DR-003, FR-SEC-001):
--   1. Enforce FORCE ROW LEVEL SECURITY + explicit WITH CHECK across all 42 tenant-owned tables in V001..V011.
--   2. Add four-eyes approval audit columns to api_clients so approval workflows survive restarts.
--   3. Create non-superuser NOBYPASSRLS application role qms_app (when permitted) and grant least-privilege access.
--   4. Provide idempotent monthly partition helper for DR-003 partitioned tables.

-- 1. FORCE ROW LEVEL SECURITY + WITH CHECK on all V001..V011 tenant-owned tables
ALTER TABLE tenant_entitlements FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_tenant_entitlements_isolation ON tenant_entitlements
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE api_clients FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_api_clients_isolation ON api_clients
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE audit_logs FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_audit_logs_isolation ON audit_logs
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE sites FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_sites ON sites
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE zones FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_zones ON zones
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE services FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_services ON services
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE service_points FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_service_points ON service_points
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE service_point_services FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_sp_services ON service_point_services
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE visitor_categories FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_categories ON visitor_categories
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE scheduling_policies FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_policies ON scheduling_policies
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE numbering_counter FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_numbering_counter ON numbering_counter
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE token_journeys FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_token_journeys ON token_journeys
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE token_stages FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_token_stages ON token_stages
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE token_remarks FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_token_remarks ON token_remarks
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE idempotency_records FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_idempotency ON idempotency_records
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE token_events FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_token_events ON token_events
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE outbox_events FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_outbox_events ON outbox_events
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE operator_sessions FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_operator_sessions ON operator_sessions
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE operator_breaks FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_operator_breaks ON operator_breaks
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE global_token_policies FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_global_policies ON global_token_policies
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE scheduled_policy_changes FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_scheduled_changes ON scheduled_policy_changes
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE display_units FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_display_units ON display_units
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE display_unit_sections FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_display_sections ON display_unit_sections
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE display_language_requests FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_display_lang_req ON display_language_requests
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE devices FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_devices ON devices
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE device_telemetry FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_device_telemetry ON device_telemetry
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE audio_language_configs FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_audio_lang_cfg ON audio_language_configs
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE audio_cache_index FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_audio_cache ON audio_cache_index
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE ticket_templates FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_ticket_templates ON ticket_templates
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE kiosk_info_pages FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_kiosk_info ON kiosk_info_pages
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE appointments FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_appointments ON appointments
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE webhook_subscriptions FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_webhook_subs ON webhook_subscriptions
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE webhook_deliveries FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_webhook_deliveries ON webhook_deliveries
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE media_assets FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_media_assets ON media_assets
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE signage_playlists FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_signage_playlists ON signage_playlists
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE emergency_broadcasts FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_emergency_broadcasts ON emergency_broadcasts
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE chat_messages FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_chat_messages ON chat_messages
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE rollup_hourly_service_stats FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_rollup_hourly ON rollup_hourly_service_stats
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE rollup_daily_operator_stats FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_rollup_daily ON rollup_daily_operator_stats
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE notification_configs FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_ntf_cfg ON notification_configs
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE notification_templates FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_ntf_tpl ON notification_templates
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

ALTER TABLE notification_consents FORCE ROW LEVEL SECURITY;
ALTER POLICY rls_ntf_consent ON notification_consents
    USING (tenant_id = qms_current_tenant_id()) WITH CHECK (tenant_id = qms_current_tenant_id());

-- 2. Expand api_clients with four-eyes approval tracking columns (FR-SEC-001)
ALTER TABLE api_clients
    ADD COLUMN IF NOT EXISTS requester_id        VARCHAR(128),
    ADD COLUMN IF NOT EXISTS first_approver_id   VARCHAR(128),
    ADD COLUMN IF NOT EXISTS second_approver_id  VARCHAR(128),
    ADD COLUMN IF NOT EXISTS rejection_reason    VARCHAR(500);

-- 3. Create non-superuser NOBYPASSRLS application role qms_app if role creation privilege is available
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'qms_app') THEN
        CREATE ROLE qms_app NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;
    GRANT USAGE ON SCHEMA public TO qms_app;
    GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO qms_app;
    GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO qms_app;
    GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA public TO qms_app;
    ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO qms_app;
    ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO qms_app;
EXCEPTION
    WHEN insufficient_privilege THEN
        RAISE NOTICE 'Skipping qms_app role creation (insufficient privilege); ensure runtime DB user is non-superuser NOBYPASSRLS.';
END
$$;

-- 4. Monthly partition management helper for DR-003 range-partitioned tables
CREATE OR REPLACE FUNCTION qms_ensure_monthly_partition(
    p_parent_table TEXT,
    p_month_start  TIMESTAMPTZ
) RETURNS TEXT
LANGUAGE plpgsql
AS $$
DECLARE
    v_start TIMESTAMPTZ := date_trunc('month', p_month_start AT TIME ZONE 'UTC') AT TIME ZONE 'UTC';
    v_end   TIMESTAMPTZ := v_start + INTERVAL '1 month';
    v_part  TEXT := format('%s_%s', p_parent_table, to_char(v_start AT TIME ZONE 'UTC', 'YYYY_MM'));
BEGIN
    IF p_parent_table NOT IN ('audit_logs', 'token_journeys', 'token_stages', 'token_events', 'webhook_deliveries') THEN
        RAISE EXCEPTION 'Unsupported partitioned table: %', p_parent_table;
    END IF;
    IF to_regclass(format('public.%I', v_part)) IS NULL THEN
        EXECUTE format(
            'CREATE TABLE %I PARTITION OF %I FOR VALUES FROM (%L) TO (%L)',
            v_part, p_parent_table, v_start, v_end
        );
    END IF;
    RETURN v_part;
END;
$$;
