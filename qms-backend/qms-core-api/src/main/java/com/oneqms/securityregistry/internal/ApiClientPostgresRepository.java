package com.oneqms.securityregistry.internal;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneqms.securityregistry.ApplicationRegistryService.ApiClientView;
import com.oneqms.securityregistry.RegistryPolicy.ClientStatus;
import com.oneqms.shared.TenantRlsEnforcer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 repository for api_clients (V001 + V013) enforcing tenant RLS.
 */
@Repository
public class ApiClientPostgresRepository {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Set<String>> SET_TYPE = new TypeReference<>() {};

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public ApiClientPostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    @Transactional
    public void upsert(ApiClientView client) {
        rlsEnforcer.applyTenant(jdbcClient, client.tenantId());
        jdbcClient.sql("""
            INSERT INTO api_clients (
                public_id, tenant_id, client_key, name, owner_contact,
                environment, allowed_scopes, status,
                requester_id, first_approver_id, second_approver_id
            ) VALUES (
                :publicId, :tenantId, :clientKey, :name, :ownerContact,
                :environment, CAST(:allowedScopesJson AS jsonb), :status,
                :requesterId, :firstApproverId, :secondApproverId
            )
            ON CONFLICT (public_id)
            DO UPDATE SET
                status = EXCLUDED.status,
                allowed_scopes = EXCLUDED.allowed_scopes,
                first_approver_id = EXCLUDED.first_approver_id,
                second_approver_id = EXCLUDED.second_approver_id,
                updated_at = now(),
                version = api_clients.version + 1
            """)
            .param("publicId", client.publicId())
            .param("tenantId", client.tenantId())
            .param("clientKey", "cli_" + client.publicId())
            .param("name", client.name())
            .param("ownerContact", client.ownerContact())
            .param("environment", client.environment())
            .param("allowedScopesJson", toJsonArray(client.allowedScopes()))
            .param("status", client.status().name())
            .param("requesterId", client.requesterId())
            .param("firstApproverId", client.firstApproverId())
            .param("secondApproverId", client.secondApproverId())
            .update();
    }

    @Transactional(readOnly = true)
    public List<ApiClientView> findByTenant(long tenantId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, name, owner_contact, environment,
                   allowed_scopes::text AS allowed_scopes_json, status,
                   requester_id, first_approver_id, second_approver_id, created_at, updated_at
            FROM api_clients
            WHERE tenant_id = :tenantId
            ORDER BY id DESC
            LIMIT 200
            """)
            .param("tenantId", tenantId)
            .query((rs, rowNum) -> mapRow(rs))
            .list();
    }

    @Transactional(readOnly = true)
    public Optional<ApiClientView> findByPublicId(long tenantId, UUID publicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, name, owner_contact, environment,
                   allowed_scopes::text AS allowed_scopes_json, status,
                   requester_id, first_approver_id, second_approver_id, created_at, updated_at
            FROM api_clients
            WHERE tenant_id = :tenantId AND public_id = :publicId
            """)
            .param("tenantId", tenantId)
            .param("publicId", publicId)
            .query((rs, rowNum) -> mapRow(rs))
            .optional();
    }

    @Transactional(readOnly = true)
    public boolean isClientRevoked(long tenantId, String clientIdentifier) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        Integer count = jdbcClient.sql("""
            SELECT COUNT(*) FROM api_clients
            WHERE tenant_id = :tenantId
              AND status = 'REVOKED'
              AND (client_key = :ident OR name = :ident OR public_id::text = :ident)
            """)
            .param("tenantId", tenantId)
            .param("ident", clientIdentifier)
            .query(Integer.class)
            .single();
        return count != null && count > 0;
    }

    private static ApiClientView mapRow(ResultSet rs) throws SQLException {
        Set<String> scopes = parseJsonSet(rs.getString("allowed_scopes_json"));
        Timestamp created = rs.getTimestamp("created_at");
        Timestamp updated = rs.getTimestamp("updated_at");
        return new ApiClientView(
            rs.getLong("id"),
            rs.getObject("public_id", UUID.class),
            rs.getLong("tenant_id"),
            rs.getString("name"),
            rs.getString("owner_contact"),
            rs.getString("environment"),
            scopes,
            ClientStatus.valueOf(rs.getString("status")),
            rs.getString("requester_id"),
            rs.getString("first_approver_id"),
            rs.getString("second_approver_id"),
            created != null ? created.toInstant() : Instant.now(),
            updated != null ? updated.toInstant() : Instant.now()
        );
    }

    private static Set<String> parseJsonSet(String json) {
        if (json == null || json.isBlank()) {
            return Set.of();
        }
        try {
            return Set.copyOf(MAPPER.readValue(json, SET_TYPE));
        } catch (Exception e) {
            return Set.of();
        }
    }

    private static String toJsonArray(Set<String> items) {
        if (items == null || items.isEmpty()) {
            return "[]";
        }
        return items.stream()
            .map(s -> "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
            .collect(Collectors.joining(",", "[", "]"));
    }
}
