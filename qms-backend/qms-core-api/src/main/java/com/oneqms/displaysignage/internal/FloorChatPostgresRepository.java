package com.oneqms.displaysignage.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL 18 RLS-enforced repository for Operator-Manager Floor Chat (V010 chat_messages).
 */
@Repository
public class FloorChatPostgresRepository {

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public FloorChatPostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    public record ChatMessageRow(
        long id,
        long tenantId,
        long siteId,
        String roomId,
        String senderId,
        String senderRole,
        String body,
        Instant sentAt
    ) {}

    @Transactional
    public ChatMessageRow insertMessage(
        long tenantId, long siteId, String roomId, String senderId, String senderRole, String body
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            INSERT INTO chat_messages (tenant_id, site_id, room_id, sender_id, sender_role, body)
            VALUES (:tenantId, :siteId, :roomId, :senderId, :senderRole, :body)
            RETURNING id, tenant_id, site_id, room_id, sender_id, sender_role, body, sent_at
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("roomId", roomId)
            .param("senderId", senderId)
            .param("senderRole", senderRole)
            .param("body", body)
            .query((rs, n) -> new ChatMessageRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("site_id"),
                rs.getString("room_id"),
                rs.getString("sender_id"),
                rs.getString("sender_role"),
                rs.getString("body"),
                rs.getTimestamp("sent_at").toInstant()
            ))
            .single();
    }

    @Transactional(readOnly = true)
    public List<ChatMessageRow> findRecentMessages(long tenantId, long siteId, String roomId, int limit) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, tenant_id, site_id, room_id, sender_id, sender_role, body, sent_at
            FROM chat_messages
            WHERE tenant_id = :tenantId AND site_id = :siteId AND room_id = :roomId
            ORDER BY id DESC
            LIMIT :limit
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("roomId", roomId)
            .param("limit", Math.min(200, Math.max(1, limit)))
            .query((rs, n) -> new ChatMessageRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("site_id"),
                rs.getString("room_id"),
                rs.getString("sender_id"),
                rs.getString("sender_role"),
                rs.getString("body"),
                rs.getTimestamp("sent_at").toInstant()
            ))
            .list();
    }
}
