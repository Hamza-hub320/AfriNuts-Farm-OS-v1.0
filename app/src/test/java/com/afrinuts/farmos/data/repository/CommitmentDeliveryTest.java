package com.afrinuts.farmos.data.repository;

import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.assertEquals;

public class CommitmentDeliveryTest {
    private QualityBatchEntity batch(long id, String status, double kg) {
        QualityBatchEntity batch = new QualityBatchEntity(1, null, 1L, null,
                "LOT-" + id, 1, 0, 0, 0, 0, kg, null, "");
        batch.setId(id);
        batch.setBatchStatus(status);
        return batch;
    }

    @Test public void cancelledAndDuplicateLinksDoNotCount() {
        QualityBatchEntity valid = batch(1, "ACTIVE", 2000);
        assertEquals(2000, CommitmentDelivery.sum(Arrays.asList(valid, valid,
                batch(2, "CANCELLED", 2000), batch(3, "CANCEL_PENDING", 2000), null)), 0);
    }
}
