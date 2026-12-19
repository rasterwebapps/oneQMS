-- Non-Production Testing Server Seed Script (Idempotent)
-- Seeds Tenant 1, Site 1, 4 Domain-Agnostic Services, 2 Active Service Points, and 1 Display Unit
-- matching the deterministic default UUIDs used across console-web, kiosk-web, and display-web.
-- Run once after Flyway V001..V013 completes on the testing server:
--   docker exec -i oneqms-postgres psql -v ON_ERROR_STOP=1 -U oneqms -d oneqms < qms-infra/scripts/seed-testing-data.sql

BEGIN;

INSERT INTO tenants (id, public_id, code, name, global_token_entitled, status)
OVERRIDING SYSTEM VALUE
VALUES (
    1,
    '00000000-0000-0000-0000-000000000000',
    'DEMO_TENANT',
    'oneQMS Testing Organization',
    TRUE,
    'ACTIVE'
)
ON CONFLICT (code) DO UPDATE SET global_token_entitled = TRUE, status = 'ACTIVE';

SELECT setval(pg_get_serial_sequence('tenants', 'id'), GREATEST((SELECT MAX(id) FROM tenants), 1));

SELECT set_config('app.tenant_id', '1', true);

INSERT INTO sites (public_id, tenant_id, code, name, iana_timezone, business_day_rollover_time, is_active)
VALUES (
    '00000000-0000-0000-0000-000000000001',
    1,
    'MAIN-SITE',
    'Main Service Center',
    'Asia/Kolkata',
    '00:00:00',
    TRUE
)
ON CONFLICT (public_id) DO NOTHING;

DO $$
DECLARE
    v_site_id BIGINT;
    v_svc_gen BIGINT;
    v_svc_exp BIGINT;
    v_svc_pri BIGINT;
    v_svc_spc BIGINT;
    v_sp_1    BIGINT;
    v_sp_2    BIGINT;
BEGIN
    SELECT id INTO v_site_id FROM sites WHERE public_id = '00000000-0000-0000-0000-000000000001';

    INSERT INTO services (public_id, tenant_id, site_id, code, names_i18n, token_prefix, sla_wait_sec, sla_service_sec, is_active)
    VALUES
        ('00000000-0000-0000-0000-000000000101', 1, v_site_id, 'GEN', '{"en":"General Service","ta":"பொது சேவை","hi":"सामान्य सेवा","ml":"പൊതു സേവനം","te":"సాధారణ సేవ","kn":"ಸಾಮಾನ್ಯ ಸೇವೆ"}'::jsonb, 'A', 600, 300, TRUE),
        ('00000000-0000-0000-0000-000000000102', 1, v_site_id, 'EXP', '{"en":"Express Counter","ta":"விரைவு கவுண்டர்","hi":"एक्सप्रेस काउंटर","ml":"എക്സ്പ്രസ് കൗണ്ടർ","te":"ఎక్స్‌ప్రెస్ కౌంటర్","kn":"ಎಕ್ಸ್‌ಪ್ರೆಸ್ ಕೌಂಟರ್"}'::jsonb, 'E', 300, 180, TRUE),
        ('00000000-0000-0000-0000-000000000103', 1, v_site_id, 'PRI', '{"en":"Priority / Accessibility","ta":"முன்னுரிமை சேவை","hi":"प्राथमिकता सेवा","ml":"മുൻഗണന സേവനം","te":"ప్రాధాన్యత సేవ","kn":"ಆದ್ಯತಾ ಸೇವೆ"}'::jsonb, 'P', 300, 300, TRUE),
        ('00000000-0000-0000-0000-000000000104', 1, v_site_id, 'SPC', '{"en":"Specialist Service","ta":"சிறப்பு சேவை","hi":"विशेषज्ञ सेवा","ml":"സ്പെഷ്യലിസ്റ്റ് സേവനം","te":"స్పెషలిస్ట్ సేవ","kn":"ವಿಶೇಷ ಸೇವೆ"}'::jsonb, 'S', 900, 600, TRUE)
    ON CONFLICT (public_id) DO NOTHING;

    SELECT id INTO v_svc_gen FROM services WHERE public_id = '00000000-0000-0000-0000-000000000101';
    SELECT id INTO v_svc_exp FROM services WHERE public_id = '00000000-0000-0000-0000-000000000102';
    SELECT id INTO v_svc_pri FROM services WHERE public_id = '00000000-0000-0000-0000-000000000103';
    SELECT id INTO v_svc_spc FROM services WHERE public_id = '00000000-0000-0000-0000-000000000104';

    INSERT INTO service_points (public_id, tenant_id, site_id, code, display_name_i18n, hardware_type, status)
    VALUES
        ('00000000-0000-0000-0000-000000000010', 1, v_site_id, 'SP-1', '{"en":"Counter 1","ta":"கவுண்டர் 1","hi":"काउंटर 1"}'::jsonb, 'WEB_CONSOLE', 'ACTIVE'),
        ('00000000-0000-0000-0000-000000000011', 1, v_site_id, 'CNT-1', '{"en":"Express Counter 1","ta":"விரைவு கவுண்டர் 1","hi":"एक्सप्रेस काउंटर 1"}'::jsonb, 'WEB_CONSOLE', 'ACTIVE')
    ON CONFLICT (public_id) DO NOTHING;

    SELECT id INTO v_sp_1 FROM service_points WHERE public_id = '00000000-0000-0000-0000-000000000010';
    SELECT id INTO v_sp_2 FROM service_points WHERE public_id = '00000000-0000-0000-0000-000000000011';

    INSERT INTO service_point_services (tenant_id, service_point_id, service_id)
    VALUES
        (1, v_sp_1, v_svc_gen),
        (1, v_sp_1, v_svc_pri),
        (1, v_sp_1, v_svc_spc),
        (1, v_sp_2, v_svc_exp),
        (1, v_sp_2, v_svc_gen)
    ON CONFLICT (service_point_id, service_id) DO NOTHING;

    INSERT INTO display_units (public_id, tenant_id, site_id, code, name, layout_preset, split_ratio, orientation, protocol_profile, languages_json)
    VALUES (
        '00000000-0000-0000-0000-000000000020',
        1,
        v_site_id,
        'TDU-F1',
        'Main Lobby Token Display',
        'SPLIT_LEFT_TOKENS_RIGHT_VIDEO',
        'RATIO_70_30',
        'LANDSCAPE_16_9',
        'FULL_WEB',
        '["en","ta","hi"]'::jsonb
    )
    ON CONFLICT (public_id) DO NOTHING;
END $$;

COMMIT;
