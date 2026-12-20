package com.afrinuts.farmos.data.repository;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import java.util.Collections;
import java.util.List;

/** Bulk contribution weight. Shared by creation, membership, recovery, integrity and bulk UI. */
public final class BulkWeightResolver {
    private BulkWeightResolver() {}

    public static double resolve(AppDatabase db, BatchTraceabilityEntity trace) {
        Long id = trace.getQualityBatchId();
        QualityBatchEntity quality = id == null ? null : db.qualityBatchDao().getBatchById(id);
        List<StageRecordEntity> stages = id == null ? Collections.emptyList()
                : db.stageRecordDao().getByBatchId(String.valueOf(id));
        return resolve(stages, quality == null ? 0 : quality.getKernelOutputKg(), trace.getWeightKg());
    }

    static double resolve(List<StageRecordEntity> stages, double kernel, double trace) {
        StageRecordEntity latest = null;
        if (stages != null) for (StageRecordEntity stage : stages) {
            if (stage.getStage() == 9 && (latest == null
                    || stage.getUpdatedAt() > latest.getUpdatedAt()
                    || stage.getUpdatedAt() == latest.getUpdatedAt() && stage.getDate() > latest.getDate())) {
                latest = stage;
            }
        }
        return resolve(latest == null ? 0 : latest.getOutputWeightKg(), kernel, trace);
    }

    static final class Totals {
        final double weight;
        final int count;
        Totals(double weight, int count) { this.weight = weight; this.count = count; }
    }

    static Totals totals(java.util.Map<Long, Double> children) {
        return new Totals(children.values().stream().mapToDouble(Double::doubleValue).sum(), children.size());
    }

    static List<Long> uniqueMatch(List<Long> ids, java.util.Map<Long, Double> weights, int count, double target) {
        Match result = new Match();
        match(ids, weights, 0, count, target, 0, new java.util.ArrayList<>(), result);
        return result.count == 1 ? result.ids : null;
    }

    private static final class Match { int count; List<Long> ids; }

    private static void match(List<Long> ids, java.util.Map<Long, Double> weights, int start,
            int remaining, double target, double current, List<Long> selected, Match result) {
        if (result.count > 1) return;
        if (remaining == 0) {
            if (Math.abs(current - target) <= 0.5) {
                result.count++;
                if (result.count == 1) result.ids = new java.util.ArrayList<>(selected);
            }
            return;
        }
        for (int i = start; i <= ids.size() - remaining && result.count <= 1; i++) {
            Long id = ids.get(i);
            double weight = weights.getOrDefault(id, 0.0);
            if (weight <= 0) continue;
            selected.add(id);
            match(ids, weights, i + 1, remaining - 1, target, current + weight, selected, result);
            selected.remove(selected.size() - 1);
        }
    }

    static double resolve(double packed, double kernel, double trace) {
        if (positive(packed)) return packed;
        if (positive(kernel)) return kernel;
        return positive(trace) ? trace : 0;
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
