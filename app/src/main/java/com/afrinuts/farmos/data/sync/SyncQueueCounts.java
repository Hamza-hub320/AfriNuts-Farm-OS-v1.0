package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity;
import java.util.List;

public final class SyncQueueCounts {
    public final int waiting;
    public final int failed;

    public SyncQueueCounts(List<SyncEntity> items, String farmId) {
        int w = 0, f = 0;
        for (SyncEntity item : items) {
            if (!farmId.equals(item.getFarmId())) continue;
            if (isDeferredForAuthorizedAccount(item)) continue;
            if (item.getStatus() == SyncEntity.SyncStatus.FAILED) f++;
            else if (item.getStatus() == SyncEntity.SyncStatus.PENDING) w++;
        }
        waiting = w;
        failed = f;
    }

    public static boolean isDeferredForAuthorizedAccount(SyncEntity item) {
        return item != null && item.getErrorMessage() != null
                && item.getErrorMessage().startsWith("Waiting for an authorized account");
    }
}
