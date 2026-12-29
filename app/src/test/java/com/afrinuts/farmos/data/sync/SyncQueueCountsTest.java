package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SyncQueueCountsTest {
    @Test public void authorizedAccountDeferralsDoNotCountAsCurrentUserIssues() {
        SyncEntity deferred = new SyncEntity("accounting_journal", 1, "1", SyncEntity.SyncAction.CREATE);
        deferred.setStatus(SyncEntity.SyncStatus.PENDING);
        deferred.setErrorMessage("Waiting for an authorized account for accounting_journal.");
        SyncEntity failed = new SyncEntity("task", 31, "1", SyncEntity.SyncAction.CREATE);
        failed.setStatus(SyncEntity.SyncStatus.FAILED);
        failed.setErrorMessage("Local record not found");
        SyncQueueCounts counts = new SyncQueueCounts(Arrays.asList(deferred, failed), "1");
        assertEquals(0, counts.waiting);
        assertEquals(1, counts.failed);
    }
}
