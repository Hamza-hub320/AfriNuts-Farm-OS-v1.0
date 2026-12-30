package com.afrinuts.farmos.data.sync;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import java.util.Collections;
import org.junit.Test;

public class ExpenseCachePurgePolicyTest {
    private SyncEntity row(SyncEntity.SyncStatus status) {
        SyncEntity row = new SyncEntity("expense_record", "expense-1", "1", SyncEntity.SyncAction.UPDATE);
        row.setStatus(status);
        return row;
    }
    @Test public void keepsUnsyncedRowWithoutQueue() { assertFalse(ExpenseCachePurgePolicy.mayPurge(false, Collections.emptyList())); }
    @Test public void keepsPendingQueue() { assertFalse(ExpenseCachePurgePolicy.mayPurge(true, Collections.singletonList(row(SyncEntity.SyncStatus.PENDING)))); }
    @Test public void keepsSyncingQueue() { assertFalse(ExpenseCachePurgePolicy.mayPurge(true, Collections.singletonList(row(SyncEntity.SyncStatus.SYNCING)))); }
    @Test public void keepsFailedQueue() { assertFalse(ExpenseCachePurgePolicy.mayPurge(true, Collections.singletonList(row(SyncEntity.SyncStatus.FAILED)))); }
    @Test public void purgesCompletedOrAbsentQueue() {
        assertTrue(ExpenseCachePurgePolicy.mayPurge(true, Collections.singletonList(row(SyncEntity.SyncStatus.COMPLETED))));
        assertTrue(ExpenseCachePurgePolicy.mayPurge(true, Collections.emptyList()));
    }
}
