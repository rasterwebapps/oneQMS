-- PostgreSQL 18 Hybrid Primary Key + Strict Cross-Tenant RLS Proof (AC-10, DR-001)
-- Executes inside a rolled-back transaction using non-superuser NOBYPASSRLS role qms_app.

BEGIN;

-- 1. Verify PostgreSQL 18 native uuidv7() availability
SELECT uuidv7() IS NOT NULL AS pg18_uuidv7_ready;

-- 2. Insert two isolated tenants (matches V001 tenants schema)
INSERT INTO tenants (code, name, status)
VALUES ('SMOKE_A', 'Tenant Alpha', 'ACTIVE'),
       ('SMOKE_B', 'Tenant Beta', 'ACTIVE');

-- 3. Switch to non-superuser NOBYPASSRLS role qms_app so RLS is truly enforced
SET LOCAL ROLE qms_app;

-- 4. Insert one site per tenant using explicit tenant RLS contexts and verify isolation + WITH CHECK
DO $$
DECLARE
  t_a BIGINT;
  t_b BIGINT;
  visible_for_b INT;
  cross_insert_blocked BOOLEAN := FALSE;
BEGIN
  SELECT id INTO t_a FROM tenants WHERE code = 'SMOKE_A';
  SELECT id INTO t_b FROM tenants WHERE code = 'SMOKE_B';

  PERFORM set_config('app.tenant_id', t_a::text, true);
  INSERT INTO sites (tenant_id, code, name, iana_timezone)
  VALUES (t_a, 'SITE-A', 'Alpha Main Branch', 'Asia/Kolkata');

  -- Switch transaction context to Tenant B and verify Tenant A's site is completely invisible
  PERFORM set_config('app.tenant_id', t_b::text, true);
  SELECT COUNT(*) INTO visible_for_b FROM sites WHERE code = 'SITE-A';

  IF visible_for_b <> 0 THEN
    RAISE EXCEPTION 'CRITICAL RLS BREACH: Tenant B saw % rows belonging to Tenant A!', visible_for_b;
  END IF;

  -- Verify WITH CHECK blocks cross-tenant INSERT from Tenant B into Tenant A
  BEGIN
    INSERT INTO sites (tenant_id, code, name, iana_timezone)
    VALUES (t_a, 'BREACH-A', 'Forged Site', 'Asia/Kolkata');
  EXCEPTION WHEN insufficient_privilege THEN
    cross_insert_blocked := TRUE;
  END;

  IF NOT cross_insert_blocked THEN
    RAISE EXCEPTION 'CRITICAL RLS BREACH: Tenant B was allowed to insert a row for Tenant A!';
  END IF;
END $$;

ROLLBACK;
