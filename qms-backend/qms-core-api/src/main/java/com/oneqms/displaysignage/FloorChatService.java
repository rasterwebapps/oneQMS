package com.oneqms.displaysignage;

import com.oneqms.displaysignage.internal.FloorChatPostgresRepository;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.TenantConfigService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Operator–Manager Floor Chat Service backed by V010 chat_messages (FR-OPR-010).
 */
@Service
public class FloorChatService {

    public record ChatMessageView(
        long id,
        long tenantId,
        long siteId,
        String roomId,
        String senderId,
        String senderRole,
        String body,
        Instant sentAt
    ) {}

    private final TenantConfigService configService;
    private final FloorChatPostgresRepository postgresRepository;
    private final AtomicLong seq = new AtomicLong(1);
    private final Map<String, List<ChatMessageView>> rooms = new ConcurrentHashMap<>();

    public FloorChatService(TenantConfigService configService) {
        this(configService, null);
    }

    @Autowired
    public FloorChatService(
        TenantConfigService configService,
        @Autowired(required = false) FloorChatPostgresRepository postgresRepository
    ) {
        this.configService = configService;
        this.postgresRepository = postgresRepository;
    }

    public ChatMessageView postMessage(
        long tenantId, UUID sitePublicId, String roomId, String senderId, String senderRole, String body
    ) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        String effectiveRoom = (roomId == null || roomId.isBlank()) ? "floor-general" : roomId.trim();
        ChatMessageView msg;
        if (postgresRepository != null) {
            FloorChatPostgresRepository.ChatMessageRow row = postgresRepository.insertMessage(
                tenantId, site.id(), effectiveRoom,
                senderId != null ? senderId : "operator",
                senderRole != null ? senderRole : "OPERATOR",
                body.trim()
            );
            msg = new ChatMessageView(
                row.id(), row.tenantId(), row.siteId(), row.roomId(),
                row.senderId(), row.senderRole(), row.body(), row.sentAt()
            );
        } else {
            msg = new ChatMessageView(
                seq.getAndIncrement(), tenantId, site.id(), effectiveRoom,
                senderId != null ? senderId : "operator",
                senderRole != null ? senderRole : "OPERATOR",
                body.trim(), Instant.now()
            );
        }
        String key = tenantId + ":" + site.id() + ":" + effectiveRoom;
        List<ChatMessageView> list = rooms.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
        list.add(msg);
        while (list.size() > 200) {
            list.remove(0);
        }
        return msg;
    }

    public List<ChatMessageView> listMessages(long tenantId, UUID sitePublicId, String roomId, int limit) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        String effectiveRoom = (roomId == null || roomId.isBlank()) ? "floor-general" : roomId.trim();
        if (postgresRepository != null) {
            List<ChatMessageView> rows = new ArrayList<>(
                postgresRepository.findRecentMessages(tenantId, site.id(), effectiveRoom, limit).stream()
                    .map(r -> new ChatMessageView(
                        r.id(), r.tenantId(), r.siteId(), r.roomId(),
                        r.senderId(), r.senderRole(), r.body(), r.sentAt()
                    ))
                    .toList()
            );
            Collections.reverse(rows);
            return rows;
        }
        List<ChatMessageView> inMem = rooms.getOrDefault(tenantId + ":" + site.id() + ":" + effectiveRoom, List.of());
        int start = Math.max(0, inMem.size() - Math.max(1, limit));
        return List.copyOf(inMem.subList(start, inMem.size()));
    }
}
