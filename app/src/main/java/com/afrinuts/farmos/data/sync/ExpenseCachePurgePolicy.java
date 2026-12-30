package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity;
import java.util.List;

/** A shared-device cache row is purgeable only after server sync and queue completion. */
public final class ExpenseCachePurgePolicy {
    private ExpenseCachePurgePolicy() {}

    public static boolean mayPurge(boolean synced, List<SyncEntity> queueRows) {
        if (!synced) return false;
        if (queueRows == null) return true;
        for (SyncEntity row : queueRows) {
            if (row == null || row.getStatus() == null) return false;
            SyncEntity.SyncStatus status = row.getStatus();
            if (status == SyncEntity.SyncStatus.PENDING || status == SyncEntity.SyncStatus.SYNCING
                    || status == SyncEntity.SyncStatus.FAILED) return false;
        }
        return true;
    }

    public static String retentionReason(boolean synced, List<SyncEntity> queueRows) {
        if (!synced) return "synced=0";
        if (queueRows != null) for (SyncEntity row : queueRows) {
            if (row == null || row.getStatus() == null) return "corrupt sync queue row";
            SyncEntity.SyncStatus status = row.getStatus();
            if (status == SyncEntity.SyncStatus.PENDING || status == SyncEntity.SyncStatus.SYNCING
                    || status == SyncEntity.SyncStatus.FAILED) return "queue=" + status;
        }
        return "purgeable";
    }
}
