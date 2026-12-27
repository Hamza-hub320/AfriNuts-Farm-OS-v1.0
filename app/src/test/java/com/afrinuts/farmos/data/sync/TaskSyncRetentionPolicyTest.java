package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TaskSyncRetentionPolicyTest {
    @Test public void queuedCreateAndFailedUpdateSurviveFirestoreRollbackRemoval() {
        SyncEntity create = item(SyncEntity.SyncAction.CREATE, SyncEntity.SyncStatus.PENDING);
        SyncEntity failedUpdate = item(SyncEntity.SyncAction.UPDATE, SyncEntity.SyncStatus.FAILED);
        assertTrue(TaskSyncRetentionPolicy.shouldRetain(Arrays.asList(create, failedUpdate)));
    }

    @Test public void completedOrDeleteOnlyQueueDoesNotBlockRemoteRemoval() {
        assertFalse(TaskSyncRetentionPolicy.shouldRetain(Collections.singletonList(
                item(SyncEntity.SyncAction.CREATE, SyncEntity.SyncStatus.COMPLETED))));
        assertFalse(TaskSyncRetentionPolicy.shouldRetain(Collections.singletonList(
                item(SyncEntity.SyncAction.DELETE, SyncEntity.SyncStatus.PENDING))));
    }

    private static SyncEntity item(SyncEntity.SyncAction action, SyncEntity.SyncStatus status) {
        SyncEntity item = new SyncEntity("tasks", 32L, "1", action);
        item.setStatus(status);
        return item;
    }
}
