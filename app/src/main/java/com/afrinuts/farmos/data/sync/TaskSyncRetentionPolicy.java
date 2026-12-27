package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity;

import java.util.List;

/** Keeps a locally-created or edited task when Firestore rolls back a denied local write. */
final class TaskSyncRetentionPolicy {
    static boolean shouldRetain(List<SyncEntity> records) {
        if (records == null) return false;
        for (SyncEntity record : records) {
            if (record != null && record.getAction() != SyncEntity.SyncAction.DELETE
                    && record.getStatus() != SyncEntity.SyncStatus.COMPLETED) return true;
        }
        return false;
    }

    private TaskSyncRetentionPolicy() { }
}
