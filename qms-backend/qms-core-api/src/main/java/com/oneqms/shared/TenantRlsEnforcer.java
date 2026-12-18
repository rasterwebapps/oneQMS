package com.oneqms.shared;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Sets PostgreSQL session variable `app.tenant_id` locally for the active transaction (AC-10).
 * Enforces defense-in-depth PostgreSQL 18 Row-Level Security on every tenant-owned table.
 */
@Component
public class TenantRlsEnforcer {

    public void applyCurrentTenant(JdbcClient jdbcClient) {
        applyTenant(jdbcClient, TenantContext.requireTenantId());
    }

    public void applyTenant(JdbcClient jdbcClient, long tenantId) {
        if (tenantId <= 0) {
            throw QmsException.unauthorized("TENANT_CONTEXT_MISSING", "Verified positive tenantId is required");
        }
        jdbcClient.sql("SELECT set_config('app.tenant_id', :tenantId, true)")
            .param("tenantId", String.valueOf(tenantId))
            .query(String.class)
            .single();
    }
}
