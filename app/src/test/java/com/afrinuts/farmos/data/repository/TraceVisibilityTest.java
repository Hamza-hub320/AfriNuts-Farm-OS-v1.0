package com.afrinuts.farmos.data.repository;

import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class TraceVisibilityTest {
    private QualityBatchEntity quality(long id, String number, String status) {
        QualityBatchEntity q = new QualityBatchEntity(1, null, null, null, number, 1, 0, 0, 0, 0, 2000, null, "");
        q.setId(id); q.setBatchStatus(status); return q;
    }
    private BatchTraceabilityEntity trace(long id, long qualityId, String number) {
        BatchTraceabilityEntity t = new BatchTraceabilityEntity(1, number, 1, 2000, "", 0);
        t.setId(id); t.setQualityBatchId(qualityId); t.setCreatedAt(id); return t;
    }
    @Test public void cancelledAndPendingNeverAppear() {
        TraceVisibility.Selection s = TraceVisibility.select(
                Arrays.asList(trace(1, 10, "AE5BF2"), trace(2, 10, "AE5BF2"), trace(3, 11, "8238A4"),
                        trace(4, 12, "PENDING")),
                Arrays.asList(quality(10, "AE5BF2", "CANCELLED"), quality(11, "8238A4", "ACTIVE"),
                        quality(12, "PENDING", "CANCEL_PENDING")));
        assertEquals(1, s.visible.size());
        assertEquals("8238A4", s.visible.get(0).getBatchNumber());
    }
    @Test public void duplicateIdsAndNormalizedNumbersHaveOneRow() {
        TraceVisibility.Selection s = TraceVisibility.select(
                Arrays.asList(trace(1, 10, "LOT-X"), trace(2, 10, "LOT-X"), trace(3, 11, " lot-x ")),
                Arrays.asList(quality(10, "LOT-X", "ACTIVE"), quality(11, " lot-x ", "ACTIVE")));
        assertEquals(1, s.visible.size());
        assertEquals(Long.valueOf(1), s.duplicates.get(2L));
    }
    @Test public void withdrawnAndSupersededTraceDocumentsStayHidden() {
        BatchTraceabilityEntity withdrawn = trace(1, 10, "X"); withdrawn.setStatus("CANCELLED");
        BatchTraceabilityEntity duplicate = trace(2, 10, "X"); duplicate.setDuplicateOfTraceId(3L);
        assertTrue(TraceVisibility.select(Arrays.asList(withdrawn, duplicate),
                Arrays.asList(quality(10, "X", "ACTIVE"))).visible.isEmpty());
    }
    @Test public void linkedRecordWinsAndRepairIsIdempotent() {
        BatchTraceabilityEntity a = trace(1, 10, "X"), b = trace(2, 10, "X");
        b.setMasterBatchId("MB-1");
        TraceVisibility.Selection first = TraceVisibility.select(Arrays.asList(a, b), Arrays.asList(quality(10, "X", "ACTIVE")));
        assertEquals(Long.valueOf(2), first.duplicates.get(1L));
        a.setDuplicateOfTraceId(2L);
        TraceVisibility.Selection second = TraceVisibility.select(Arrays.asList(a, b), Arrays.asList(quality(10, "X", "ACTIVE")));
        assertEquals(1, second.visible.size());
        assertTrue(second.duplicates.isEmpty());
    }
    @Test public void overlappingIdAndNumberGroupsCollapseToOne() {
        TraceVisibility.Selection s = TraceVisibility.select(
                Arrays.asList(trace(1, 10, "A"), trace(2, 11, "B"), trace(3, 10, "B")),
                Arrays.asList(quality(10, "A", "ACTIVE"), quality(11, "B", "ACTIVE")));
        assertEquals(1, s.visible.size());
        assertEquals(Long.valueOf(1), s.duplicates.get(2L));
        assertEquals(Long.valueOf(1), s.duplicates.get(3L));
    }

}
