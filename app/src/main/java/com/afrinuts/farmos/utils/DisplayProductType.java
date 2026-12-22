package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;

/** Display classification only. Intake product type remains unchanged. */
public final class DisplayProductType {
    private DisplayProductType() {}
    public static boolean kernel(QualityBatchEntity batch, BatchTraceabilityEntity trace, boolean packed) {
        if (packed || (trace != null && trace.getKernelWeightKg() > 0)) return true;
        if (batch == null) return false;
        String location = batch.getLocationCode();
        return batch.isKernel() || batch.getKernelOutputKg() > 0
                || "PASS".equalsIgnoreCase(batch.getKernelQcVerdict())
                || (location != null && location.toUpperCase(java.util.Locale.ROOT).startsWith("FIN-"));
    }
}
