package com.oneqms.tenantconfig;

import com.oneqms.shared.QmsException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Phase 4 Visual Multi-Stage Journey Designer & DAG Validator (FR-SVC-005).
 * Validates multi-step service workflows using Kahn's topological sort to prevent circular routing loops.
 */
@Service
public class VisualJourneyDesignerService {

    public record JourneyEdge(String fromServiceCode, String toServiceCode, String condition) {}

    public record JourneyTemplate(
        UUID publicId,
        long tenantId,
        String name,
        List<String> orderedStages,
        List<JourneyEdge> edges
    ) {}

    private final Map<UUID, JourneyTemplate> templates = new ConcurrentHashMap<>();

    public JourneyTemplate saveValidatedTemplate(
        long tenantId, String name, List<String> stageCodes, List<JourneyEdge> edges
    ) {
        if (stageCodes == null || stageCodes.isEmpty()) {
            throw QmsException.badRequest("JOURNEY_STAGES_REQUIRED", "At least one stage is required");
        }
        List<String> topoOrder = validateAcyclicOrder(stageCodes, edges == null ? List.of() : edges);
        UUID id = UUID.randomUUID();
        JourneyTemplate template = new JourneyTemplate(
            id, tenantId, name, topoOrder, edges == null ? List.of() : List.copyOf(edges)
        );
        templates.put(id, template);
        return template;
    }

    public List<String> validateAcyclicOrder(List<String> nodes, List<JourneyEdge> edges) {
        Set<String> nodeSet = new HashSet<>(nodes);
        Map<String, Integer> inDegree = new HashMap<>();
        Map<String, List<String>> adj = new HashMap<>();
        for (String n : nodeSet) {
            inDegree.put(n, 0);
            adj.put(n, new ArrayList<>());
        }
        for (JourneyEdge e : edges) {
            if (!nodeSet.contains(e.fromServiceCode()) || !nodeSet.contains(e.toServiceCode())) {
                throw QmsException.badRequest("UNKNOWN_JOURNEY_STAGE", "Edge references unknown stage code");
            }
            adj.get(e.fromServiceCode()).add(e.toServiceCode());
            inDegree.merge(e.toServiceCode(), 1, Integer::sum);
        }

        Deque<String> queue = new ArrayDeque<>();
        for (Map.Entry<String, Integer> entry : inDegree.entrySet()) {
            if (entry.getValue() == 0) {
                queue.addLast(entry.getKey());
            }
        }
        List<String> ordered = new ArrayList<>();
        while (!queue.isEmpty()) {
            String cur = queue.removeFirst();
            ordered.add(cur);
            for (String next : adj.get(cur)) {
                int rem = inDegree.merge(next, -1, Integer::sum);
                if (rem == 0) {
                    queue.addLast(next);
                }
            }
        }
        if (ordered.size() != nodeSet.size()) {
            throw QmsException.unprocessable(
                "CYCLIC_JOURNEY_WORKFLOW",
                "Visual journey contains a circular routing loop — workflow must be a valid DAG"
            );
        }
        return ordered;
    }
}
