package com.oneqms.securityregistry;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.securityregistry.RegistryPolicy.ClientStatus;
import com.oneqms.securityregistry.internal.ApiClientPostgresRepository;
import com.oneqms.shared.QmsException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Application Registry managing client onboarding, four-eyes approval, and fast revocation (FR-SEC-001..004, AC-13).
 */
@Service
public class ApplicationRegistryService {

    public record ApiClientView(
        long id,
        UUID publicId,
        long tenantId,
        String name,
        String ownerContact,
        String environment,
        Set<String> allowedScopes,
        ClientStatus status,
        String requesterId,
        String firstApproverId,
        String secondApproverId,
        Instant createdAt,
        Instant updatedAt
    ) {}

    public static final String REVOCATION_CHANNEL = "qms:revocations";
    private static final String REVOKED_SET_PREFIX = "qms:revoked-clients:";

    private final AuditLedgerService auditLedger;
    private final ApiClientPostgresRepository postgresRepository;
    private final StringRedisTemplate valkeyTemplate;
    private final WsTicketService wsTicketService;
    private final AtomicLong idSequence = new AtomicLong(1);
    private final Map<UUID, ApiClientView> store = new ConcurrentHashMap<>();
    private final Set<String> localRevokedClients = ConcurrentHashMap.newKeySet();

    public ApplicationRegistryService(AuditLedgerService auditLedger) {
        this(auditLedger, null, null, null);
    }

    @Autowired
    public ApplicationRegistryService(
        AuditLedgerService auditLedger,
        @Autowired(required = false) ApiClientPostgresRepository postgresRepository,
        @Autowired(required = false) StringRedisTemplate valkeyTemplate,
        @Autowired(required = false) WsTicketService wsTicketService
    ) {
        this.auditLedger = auditLedger;
        this.postgresRepository = postgresRepository;
        this.valkeyTemplate = valkeyTemplate;
        this.wsTicketService = wsTicketService;
    }

    public ApiClientView registerClient(
        long tenantId,
        String name,
        String ownerContact,
        String environment,
        Set<String> requestedScopes,
        String requesterId,
        String traceId
    ) {
        UUID publicId = UUID.randomUUID();
        Instant now = Instant.now();
        ApiClientView created = new ApiClientView(
            idSequence.getAndIncrement(),
            publicId,
            tenantId,
            name,
            ownerContact,
            environment,
            Set.copyOf(requestedScopes),
            ClientStatus.PENDING,
            requesterId,
            null,
            null,
            now,
            now
        );
        store.put(publicId, created);
        if (postgresRepository != null) {
            postgresRepository.upsert(created);
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, requesterId, publicId.toString(), "internal",
            "CLIENT_REGISTERED", "API_CLIENT", publicId.toString(),
            "ALLOW", "Client created in PENDING state", traceId, now
        ));
        return created;
    }

    public ApiClientView approveClient(long tenantId, UUID publicId, String approverId, String traceId) {
        ApiClientView existing = requireTenantClient(tenantId, publicId);
        if (existing.status() == ClientStatus.REVOKED) {
            throw QmsException.conflict("CLIENT_REVOKED", "Revoked client cannot be approved");
        }
        if (existing.status() == ClientStatus.ACTIVE) {
            return existing;
        }

        Instant now = Instant.now();
        // FR-SEC-002: Requester can never self-approve their own registration
        if (approverId != null && approverId.equals(existing.requesterId())) {
            auditLedger.record(new AuditLedgerService.AuditEntry(
                tenantId, approverId, publicId.toString(), "internal",
                "CLIENT_APPROVAL_SELF_VIOLATION", "API_CLIENT", publicId.toString(),
                "DENY", "Requester cannot approve their own API client registration", traceId, now
            ));
            throw QmsException.forbidden(
                "FOUR_EYES_REQUIRED",
                "Requester cannot self-approve an API client registration"
            );
        }

        boolean needsFourEyes = RegistryPolicy.requiresFourEyes(existing.allowedScopes());
        ApiClientView updated;

        if (!needsFourEyes) {
            updated = withApproval(existing, ClientStatus.ACTIVE, approverId, null, now);
        } else if (existing.status() == ClientStatus.PENDING) {
            updated = withApproval(existing, ClientStatus.AWAITING_SECOND_APPROVAL, approverId, null, now);
        } else if (existing.status() == ClientStatus.AWAITING_SECOND_APPROVAL) {
            if (approverId == null || approverId.equals(existing.firstApproverId()) || approverId.equals(existing.requesterId())) {
                auditLedger.record(new AuditLedgerService.AuditEntry(
                    tenantId, approverId, publicId.toString(), "internal",
                    "CLIENT_APPROVAL_FOUR_EYES_VIOLATION", "API_CLIENT", publicId.toString(),
                    "DENY", "Second approver must be distinct from requester and first approver", traceId, now
                ));
                throw QmsException.forbidden(
                    "FOUR_EYES_REQUIRED",
                    "High-risk scopes require approval by a second distinct administrator"
                );
            }
            updated = withApproval(existing, ClientStatus.ACTIVE, existing.firstApproverId(), approverId, now);
        } else {
            throw QmsException.conflict("INVALID_CLIENT_STATE", "Cannot approve client in state " + existing.status());
        }

        store.put(publicId, updated);
        if (postgresRepository != null) {
            postgresRepository.upsert(updated);
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, approverId, publicId.toString(), "internal",
            "CLIENT_APPROVED_" + updated.status(), "API_CLIENT", publicId.toString(),
            "ALLOW", "Client approval recorded", traceId, now
        ));
        return updated;
    }

    public ApiClientView revokeClient(long tenantId, UUID publicId, String actorId, String reason, String traceId) {
        ApiClientView existing = requireTenantClient(tenantId, publicId);
        Instant now = Instant.now();
        ApiClientView revoked = withApproval(
            existing, ClientStatus.REVOKED, existing.firstApproverId(), existing.secondApproverId(), now
        );
        store.put(publicId, revoked);
        if (postgresRepository != null) {
            postgresRepository.upsert(revoked);
        }

        // AC-13: Record revocation under both publicId and client name/key and tear down active WS tickets & sessions
        String idKey = publicId.toString();
        String nameKey = existing.name();
        localRevokedClients.add(tenantId + ":" + idKey);
        if (nameKey != null && !nameKey.isBlank()) {
            localRevokedClients.add(tenantId + ":" + nameKey);
        }
        if (wsTicketService != null) {
            wsTicketService.revokeAllForClient(tenantId, idKey);
            if (nameKey != null && !nameKey.isBlank()) {
                wsTicketService.revokeAllForClient(tenantId, nameKey);
            }
        }
        if (valkeyTemplate != null) {
            String revokedSetKey = REVOKED_SET_PREFIX + tenantId;
            valkeyTemplate.opsForSet().add(revokedSetKey, idKey);
            valkeyTemplate.convertAndSend(REVOCATION_CHANNEL, "CLIENT_REVOKED:" + tenantId + ":" + idKey);
            if (nameKey != null && !nameKey.isBlank()) {
                valkeyTemplate.opsForSet().add(revokedSetKey, nameKey);
                valkeyTemplate.convertAndSend(REVOCATION_CHANNEL, "CLIENT_REVOKED:" + tenantId + ":" + nameKey);
            }
        }

        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, actorId, idKey, "internal",
            "CLIENT_REVOKED", "API_CLIENT", idKey,
            "ALLOW", reason, traceId, now
        ));
        return revoked;
    }

    public boolean isClientRevoked(long tenantId, String clientIdentifier) {
        if (clientIdentifier == null || clientIdentifier.isBlank()) {
            return false;
        }
        if (localRevokedClients.contains(tenantId + ":" + clientIdentifier)) {
            return true;
        }
        if (valkeyTemplate != null) {
            try {
                Boolean member = valkeyTemplate.opsForSet().isMember(REVOKED_SET_PREFIX + tenantId, clientIdentifier);
                if (Boolean.TRUE.equals(member)) {
                    return true;
                }
            } catch (Exception ignored) {
                // Graceful fallback to DB / local cache if Valkey is unavailable (NFR-AVL-003)
            }
        }
        if (postgresRepository != null) {
            return postgresRepository.isClientRevoked(tenantId, clientIdentifier);
        }
        return false;
    }

    public List<ApiClientView> listByTenant(long tenantId) {
        if (postgresRepository != null) {
            List<ApiClientView> dbClients = postgresRepository.findByTenant(tenantId);
            if (!dbClients.isEmpty()) {
                dbClients.forEach(c -> store.put(c.publicId(), c));
                return dbClients;
            }
        }
        return store.values().stream()
            .filter(c -> c.tenantId() == tenantId)
            .toList();
    }

    /**
     * Automatically suspends ACTIVE API clients inactive beyond 90 days (FR-SEC-015).
     */
    public int suspendInactiveClients(Instant inactivityCutoffUtc, String traceId) {
        int suspendedCount = 0;
        Instant now = Instant.now();
        for (Map.Entry<UUID, ApiClientView> entry : store.entrySet()) {
            ApiClientView client = entry.getValue();
            if (client.status() == ClientStatus.ACTIVE && client.updatedAt().isBefore(inactivityCutoffUtc)) {
                ApiClientView suspended = withApproval(
                    client, ClientStatus.SUSPENDED, client.firstApproverId(), client.secondApproverId(), now
                );
                store.put(entry.getKey(), suspended);
                if (postgresRepository != null) {
                    postgresRepository.upsert(suspended);
                }
                auditLedger.record(new AuditLedgerService.AuditEntry(
                    client.tenantId(), "system-inactivity-guard", client.publicId().toString(), "internal",
                    "CLIENT_AUTO_SUSPENDED_90D", "API_CLIENT", client.publicId().toString(),
                    "ALLOW", "Suspended after 90 days of inactivity (FR-SEC-015)", traceId, now
                ));
                suspendedCount++;
            }
        }
        return suspendedCount;
    }

    private ApiClientView requireTenantClient(long tenantId, UUID publicId) {
        ApiClientView client = store.get(publicId);
        if (client == null && postgresRepository != null) {
            client = postgresRepository.findByPublicId(tenantId, publicId).orElse(null);
            if (client != null) {
                store.put(publicId, client);
            }
        }
        if (client == null || client.tenantId() != tenantId) {
            throw QmsException.notFound("CLIENT_NOT_FOUND", "API client not found");
        }
        return client;
    }

    private ApiClientView withApproval(
        ApiClientView src, ClientStatus newStatus, String firstApprover, String secondApprover, Instant now
    ) {
        return new ApiClientView(
            src.id(), src.publicId(), src.tenantId(), src.name(), src.ownerContact(),
            src.environment(), src.allowedScopes(), newStatus, src.requesterId(),
            firstApprover, secondApprover, src.createdAt(), now
        );
    }
}
