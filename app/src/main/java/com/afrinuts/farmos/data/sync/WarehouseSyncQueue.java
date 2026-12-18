package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.google.firebase.FirebaseApp;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Persist narrow warehouse writes before scheduling sync. */
public final class WarehouseSyncQueue {
    private static final ScheduledExecutorService WRITES = Executors.newSingleThreadScheduledExecutor();
    private static ScheduledFuture<?> scheduled;
    private WarehouseSyncQueue() {}

    public static void enqueue(String type, String id, long farmId) {
        if (farmId <= 0 || id == null) return;
        android.content.Context context = FirebaseApp.getInstance().getApplicationContext();
        WRITES.execute(() -> {
            AppDatabase db = AppDatabase.getInstance(context);
            db.runInTransaction(() -> {
                SyncEntity existing = db.syncDao().getSyncItemByStringId(type, id);
                if (existing == null) {
                    db.syncDao().insert(new SyncEntity(type, id, String.valueOf(farmId), SyncEntity.SyncAction.UPDATE));
                } else {
                    existing.setAction(SyncEntity.SyncAction.UPDATE);
                    existing.setStatus(SyncEntity.SyncStatus.PENDING);
                    existing.setAttemptCount(0);
                    existing.setErrorMessage(null);
                    db.syncDao().update(existing);
                }
            });
            if (scheduled != null) scheduled.cancel(false);
            scheduled = WRITES.schedule(() -> SyncManager.getInstance(context).triggerAutoSync(), 1, TimeUnit.SECONDS);
        });
    }
}
