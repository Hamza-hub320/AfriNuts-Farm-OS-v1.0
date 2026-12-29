package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity.SyncStatus;
import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class ExplicitSyncRetryTest {
    private static final class Row {
        final String farmId;
        SyncStatus status;
        String error;
        int attempts;
        Row(String farmId, SyncStatus status, String error, int attempts) {
            this.farmId = farmId;
            this.status = status;
            this.error = error;
            this.attempts = attempts;
        }
    }

    private static final class FakeQueue implements ExplicitSyncRetry.Queue {
        final List<Row> rows = new ArrayList<>();
        @Override public int retryPermissionFailures(String farmId) {
            int count = 0;
            for (Row row : rows) {
                if (farmId.equals(row.farmId) && row.status == SyncStatus.FAILED
                        && SyncPermissionPolicy.isPermissionMessage(row.error)) {
                    row.status = SyncStatus.PENDING;
                    row.error = null;
                    row.attempts = 0;
                    count++;
                }
            }
            return count;
        }
        @Override public int getPendingCount() {
            int count = 0;
            for (Row row : rows) if (row.status == SyncStatus.PENDING || row.status == SyncStatus.FAILED) count++;
            return count;
        }
    }

    @Test public void explicitTapResetsOnlyCurrentFarmPermissionFailuresAndStartsSync() {
        FakeQueue queue = new FakeQueue();
        Row denied = new Row("1", SyncStatus.FAILED, "PERMISSION_DENIED: quality_batch/27EAE8", 4);
        Row otherFailure = new Row("1", SyncStatus.FAILED, "UNAVAILABLE", 2);
        Row otherFarm = new Row("2", SyncStatus.FAILED, "PERMISSION_DENIED: quality_batch/27EAE8", 5);
        queue.rows.add(denied);
        queue.rows.add(otherFailure);
        queue.rows.add(otherFarm);
        int[] syncCalls = {0};

        ExplicitSyncRetry.Result result = ExplicitSyncRetry.run(1, true, false, queue, () -> syncCalls[0]++);

        assertTrue(result.online);
        assertTrue(result.farmReady);
        assertEquals(3, result.pendingCount);
        assertEquals(SyncStatus.PENDING, denied.status);
        assertNull(denied.error);
        assertEquals(0, denied.attempts);
        assertEquals(SyncStatus.FAILED, otherFailure.status);
        assertEquals("UNAVAILABLE", otherFailure.error);
        assertEquals(2, otherFailure.attempts);
        assertEquals(SyncStatus.FAILED, otherFarm.status);
        assertEquals("PERMISSION_DENIED: quality_batch/27EAE8", otherFarm.error);
        assertEquals(5, otherFarm.attempts);
        assertEquals(1, syncCalls[0]);
    }

    @Test public void offlineOrMissingFarmDoesNotResetOrStartSync() {
        FakeQueue queue = new FakeQueue();
        Row denied = new Row("1", SyncStatus.FAILED, "PERMISSION_DENIED: quality_batch/27EAE8", 4);
        queue.rows.add(denied);
        int[] syncCalls = {0};

        ExplicitSyncRetry.Result offline = ExplicitSyncRetry.run(1, false, true, queue, () -> syncCalls[0]++);
        ExplicitSyncRetry.Result noFarm = ExplicitSyncRetry.run(0, true, true, queue, () -> syncCalls[0]++);

        assertFalse(offline.online);
        assertTrue(offline.farmReady);
        assertFalse(noFarm.farmReady);
        assertEquals(SyncStatus.FAILED, denied.status);
        assertEquals("PERMISSION_DENIED: quality_batch/27EAE8", denied.error);
        assertEquals(4, denied.attempts);
        assertEquals(0, syncCalls[0]);
    }

    @Test public void automaticWorkerStillDefersAnUnresetPermissionFailure() {
        Row denied = new Row("2", SyncStatus.FAILED, "PERMISSION_DENIED: quality_batch/27EAE8", 5);
        assertTrue(SyncPermissionPolicy.shouldDeferPermissionFailure(denied.status, denied.error));
        assertFalse(SyncPermissionPolicy.shouldDeferPermissionFailure(SyncStatus.PENDING, denied.error));
    }

    @Test public void permissionErrorCopyNamesOnlyAUsableRetryDoor() {
        assertEquals("Retry from Sync Center.", SyncPermissionPolicy.permissionRetryInstruction(UserRole.OWNER));
        assertEquals("Retry from Sync Center.", SyncPermissionPolicy.permissionRetryInstruction(UserRole.CEO));
        assertEquals("Retry from Sync Center.", SyncPermissionPolicy.permissionRetryInstruction(UserRole.MANAGER));
        assertEquals("Retry from Settings → Sync Now.", SyncPermissionPolicy.permissionRetryInstruction(UserRole.QC_OFFICER));
        assertEquals("Ask an authorized account to retry this item.",
                SyncPermissionPolicy.permissionRetryInstruction(UserRole.FIELD_OFFICER));
        String qcError = SyncPermissionPolicy.permissionError(UserRole.QC_OFFICER,
                "rcn_quality_batches", "27EAE8");
        assertEquals("PERMISSION_DENIED: rcn_quality_batches/27EAE8 · Retry from Settings → Sync Now.", qcError);
        assertTrue(SyncPermissionPolicy.isPermissionMessage(qcError));
        assertEquals("PERMISSION_DENIED: rcn_quality_batches/27EAE8 · Retry from Sync Center.",
                SyncPermissionPolicy.permissionError(UserRole.OWNER, "rcn_quality_batches", "27EAE8"));
    }
}
