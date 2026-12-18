package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import com.google.firebase.firestore.DocumentSnapshot;
import java.util.Map;

/** Apply acknowledged server state even when device clocks disagree. */
public final class WarehouseLocationMerge {
    private WarehouseLocationMerge() {}

    static boolean shouldApply(boolean serverConfirmed, boolean localSynced, boolean queuedWrite) {
        return serverConfirmed && localSynced && !queuedWrite;
    }

    public static void apply(AppDatabase db, DocumentSnapshot doc, long farm) {
        if (doc.getMetadata().isFromCache() || doc.getMetadata().hasPendingWrites()) return;
        Map<String,Object> m = doc.getData();
        if (m == null) return;
        String code = doc.getId();
        db.runInTransaction(() -> {
            WarehouseLocationEntity local = db.warehouseDao().location(code);
            SyncEntity queue = db.syncDao().getSyncItemByStringId("warehouse_locations", code);
            boolean pending = queue != null && queue.getStatus() != SyncEntity.SyncStatus.COMPLETED;
            if (!shouldApply(true, local == null || local.isSynced(), pending)) return;
            Number level = (Number) m.get("level"), capacity = (Number) m.get("capacityKg");
            Number batch = (Number) m.get("currentBatchId"), updated = (Number) m.get("updatedAt");
            db.warehouseDao().putLocation(new WarehouseLocationEntity(code, farm,
                (String) m.get("zone"), (String) m.get("bay"), (String) m.get("rack"),
                level == null ? 1 : level.intValue(), capacity == null ? 0 : capacity.doubleValue(),
                (String) m.get("programmeRestriction"), (String) m.get("status"),
                batch == null ? null : batch.longValue(), updated == null ? 0 : updated.longValue(), true));
        });
    }
}
