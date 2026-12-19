package com.afrinuts.farmos.data.repository;

import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import java.util.HashSet;
import java.util.Set;

/** Derives delivered weight from active, distinct linked batches. */
final class CommitmentDelivery {
    private CommitmentDelivery() {}

    static double sum(Iterable<QualityBatchEntity> batches) {
        double total = 0;
        Set<Long> seen = new HashSet<>();
        for (QualityBatchEntity batch : batches) {
            if (batch != null && !batch.isCancelled() && seen.add(batch.getId())) {
                total += batch.getWeightKg();
            }
        }
        return total;
    }
}
