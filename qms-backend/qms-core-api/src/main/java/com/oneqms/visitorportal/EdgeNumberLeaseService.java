package com.oneqms.visitorportal;

import com.oneqms.shared.QmsException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;

/**
 * Hybrid Edge (DM-C) Leased Global Number Range Allocator (FR-GLB-014).
 * Grants non-overlapping sequence blocks (e.g. 1..1000, 1001..2000) to branch Edge Nodes
 * so offline branches survive WAN outages and reconcile into Cloud HQ with zero collisions.
 */
@Service
public class EdgeNumberLeaseService {

    public record NumberRangeLease(
        UUID leaseId,
        long tenantId,
        String edgeNodeId,
        LocalDate businessDate,
        long rangeStart,
        long rangeEnd,
        Instant leasedAtUtc
    ) {}

    private final Map<String, AtomicLong> watermarks = new ConcurrentHashMap<>();

    public NumberRangeLease allocateRange(
        long tenantId,
        String edgeNodeId,
        LocalDate businessDate,
        int blockSize
    ) {
        if (edgeNodeId == null || edgeNodeId.isBlank()) {
            throw QmsException.badRequest("EDGE_NODE_REQUIRED", "edgeNodeId is required");
        }
        int safeBlock = Math.max(50, Math.min(10_000, blockSize));
        String key = tenantId + ":" + businessDate;
        AtomicLong counter = watermarks.computeIfAbsent(key, k -> new AtomicLong(0));
        long end = counter.addAndGet(safeBlock);
        long start = end - safeBlock + 1;
        return new NumberRangeLease(
            UUID.randomUUID(), tenantId, edgeNodeId, businessDate, start, end, Instant.now()
        );
    }
}
