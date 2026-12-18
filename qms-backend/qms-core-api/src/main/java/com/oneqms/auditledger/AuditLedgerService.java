package com.oneqms.auditledger;

import com.oneqms.auditledger.internal.AuditLedgerPostgresRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Append-only security & configuration audit recorder (FR-AUD-001, AC-15).
 * Persists durably to PostgreSQL 18 partitioned audit_logs when wired and keeps a bounded
 * in-memory ring buffer (max 1,000 entries) so long-running processes never leak RAM.
 */
@Service
public class AuditLedgerService {

    private static final Logger log = LoggerFactory.getLogger(AuditLedgerService.class);
    private static final int MAX_BUFFER_ENTRIES = 1_000;

    public record AuditEntry(
        Long tenantId,
        String actorId,
        String clientId,
        String sourceIp,
        String action,
        String resourceType,
        String resourceId,
        String decision,
        String reason,
        String traceId,
        Instant occurredAt
    ) {}

    private final AuditLedgerPostgresRepository postgresRepository;
    private final Deque<AuditEntry> buffer = new ConcurrentLinkedDeque<>();
    private final AtomicInteger bufferSize = new AtomicInteger(0);

    public AuditLedgerService() {
        this(null);
    }

    @Autowired
    public AuditLedgerService(@Autowired(required = false) AuditLedgerPostgresRepository postgresRepository) {
        this.postgresRepository = postgresRepository;
    }

    public void record(AuditEntry entry) {
        buffer.addLast(entry);
        if (bufferSize.incrementAndGet() > MAX_BUFFER_ENTRIES) {
            if (buffer.pollFirst() != null) {
                bufferSize.decrementAndGet();
            }
        }
        if (postgresRepository != null && entry.tenantId() != null && entry.tenantId() > 0) {
            postgresRepository.append(entry);
        }
        log.info(
            "AUDIT tenantId={} actor={} client={} action={} resource={}:{} decision={} traceId={}",
            entry.tenantId(), entry.actorId(), entry.clientId(), entry.action(),
            entry.resourceType(), entry.resourceId(), entry.decision(), entry.traceId()
        );
    }

    public List<AuditEntry> recentEntries() {
        return List.copyOf(new ArrayList<>(buffer));
    }
}
