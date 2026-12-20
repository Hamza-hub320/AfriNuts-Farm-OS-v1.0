package com.afrinuts.farmos.data.repository;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import java.util.*;

/** Read model for live traces. Cancelled quality records remain available in Quality and audit. */
public final class TraceVisibility {
    private TraceVisibility() {}

    static boolean cancelledStatus(String status) {
        return "CANCELLED".equalsIgnoreCase(status) || "CANCEL_PENDING".equalsIgnoreCase(status);
    }

    static String number(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    static final class Selection {
        final List<BatchTraceabilityEntity> visible = new ArrayList<>();
        final Map<Long, Long> duplicates = new LinkedHashMap<>();
    }

    static Selection select(List<BatchTraceabilityEntity> traces, List<QualityBatchEntity> quality) {
        return select(traces, quality, false);
    }

    static Selection select(List<BatchTraceabilityEntity> traces, List<QualityBatchEntity> quality, boolean includeCancelled) {
        Map<Long, QualityBatchEntity> byId = new HashMap<>();
        Map<String, QualityBatchEntity> byNumber = new HashMap<>();
        for (QualityBatchEntity q : quality) {
            byId.put(q.getId(), q);
            String n = number(q.getBatchNumber());
            if (!n.isEmpty()) {
                QualityBatchEntity previous = byNumber.get(n);
                // An unlinked trace cannot safely resolve a number shared by a cancelled batch.
                if (previous == null || q.isCancelled()) byNumber.put(n, q);
            }
        }
        List<BatchTraceabilityEntity> ordered = new ArrayList<>();
        for (BatchTraceabilityEntity t : traces) {
            if (t == null || t.getDuplicateOfTraceId() != null || cancelledStatus(t.getStatus())) continue;
            QualityBatchEntity q = t.getQualityBatchId() == null
                    ? byNumber.get(number(t.getBatchNumber())) : byId.get(t.getQualityBatchId());
            if (q == null || !includeCancelled && q.isCancelled()) continue;
            ordered.add(t);
        }
        // Prefer the record that owns a bulk membership, then the linked quality record.
        ordered.sort(Comparator.<BatchTraceabilityEntity>comparingInt(t -> t.getMasterBatchId() == null ? 1 : 0)
                .thenComparingInt(t -> t.getQualityBatchId() == null ? 1 : 0)
                .thenComparingLong(BatchTraceabilityEntity::getCreatedAt)
                .thenComparingLong(BatchTraceabilityEntity::getId));
        Selection result = new Selection();
        int[] parent = new int[ordered.size()];
        Map<String, Integer> numbers = new HashMap<>();
        Map<Long, Integer> ids = new HashMap<>();
        for (int i = 0; i < ordered.size(); i++) {
            parent[i] = i;
            BatchTraceabilityEntity t = ordered.get(i);
            String n = number(t.getBatchNumber());
            if (!n.isEmpty()) {
                Integer other = numbers.putIfAbsent(n, i);
                if (other != null) join(parent, i, other);
            }
            if (t.getQualityBatchId() != null) {
                Integer other = ids.putIfAbsent(t.getQualityBatchId(), i);
                if (other != null) join(parent, i, other);
            }
        }
        for (int i = 0; i < ordered.size(); i++) {
            BatchTraceabilityEntity t = ordered.get(i);
            int canonical = root(parent, i);
            if (canonical == i) result.visible.add(t);
            else if (t.getMasterBatchId() == null) result.duplicates.put(t.getId(), ordered.get(canonical).getId());
        }
        result.visible.sort(Comparator.comparingLong(BatchTraceabilityEntity::getProcessingDate).reversed());
        return result;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) { parent[i] = parent[parent[i]]; i = parent[i]; }
        return i;
    }

    private static void join(int[] parent, int a, int b) {
        int x = root(parent, a), y = root(parent, b);
        if (x != y) parent[Math.max(x, y)] = Math.min(x, y);
    }

    /** Detached Room rows are adjusted for display only. No weight is written back. */
    public static List<BatchTraceabilityEntity> forDisplay(AppDatabase db, List<BatchTraceabilityEntity> traces) {
        if (traces == null || traces.isEmpty()) return new ArrayList<>();
        Map<Long, List<BatchTraceabilityEntity>> farms = new LinkedHashMap<>();
        for (BatchTraceabilityEntity t : traces) if (t != null)
            farms.computeIfAbsent(t.getFarmId(), k -> new ArrayList<>()).add(t);
        List<BatchTraceabilityEntity> visible = new ArrayList<>();
        for (Map.Entry<Long, List<BatchTraceabilityEntity>> farm : farms.entrySet()) {
            Selection selection = select(farm.getValue(), db.qualityBatchDao().getBatchesByFarmId(farm.getKey()));
            for (BatchTraceabilityEntity t : selection.visible) {
                if (t.getQualityBatchId() == null) {
                    for (QualityBatchEntity q : db.qualityBatchDao().getBatchesByFarmId(farm.getKey())) {
                        if (!number(t.getBatchNumber()).isEmpty() && number(t.getBatchNumber()).equals(number(q.getBatchNumber())) && !q.isCancelled()) {
                            t.setQualityBatchId(q.getId());
                            break;
                        }
                    }
                }
                t.setWeightKg(BulkWeightResolver.resolve(db, t));
                visible.add(t);
            }
        }
        return visible;
    }

    public static boolean isVisible(AppDatabase db, BatchTraceabilityEntity trace) {
        if (trace == null) return false;
        Selection s = select(db.batchTraceabilityDao().getByFarmId(trace.getFarmId()),
                db.qualityBatchDao().getBatchesByFarmId(trace.getFarmId()));
        for (BatchTraceabilityEntity t : s.visible) if (t.getId() == trace.getId()) return true;
        return false;
    }
}
