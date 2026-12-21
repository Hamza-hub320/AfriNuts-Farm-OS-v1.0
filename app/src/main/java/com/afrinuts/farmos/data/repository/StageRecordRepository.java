package com.afrinuts.farmos.data.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.FirestoreSyncManager;
import com.afrinuts.farmos.data.sync.SyncManager;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StageRecordRepository {
    private final AppDatabase db;
    private final SyncManager sync;
    private final FirestoreSyncManager firestoreSync;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final long farmId;
    public interface Callback { void onSuccess(); void onError(String error); }
    public StageRecordRepository(Context context, long farmId) {
        db = AppDatabase.getInstance(context); sync = SyncManager.getInstance(context);
        firestoreSync = FirestoreSyncManager.getInstance(context); this.farmId = farmId;
    }
    public void insertStageRecord(StageRecordEntity item, Callback callback) {
        executor.execute(() -> save(item, SyncEntity.SyncAction.CREATE, callback));
    }
    public void updateStageRecord(StageRecordEntity item, Callback callback) {
        executor.execute(() -> save(item, SyncEntity.SyncAction.UPDATE, callback));
    }
    private void save(StageRecordEntity item, SyncEntity.SyncAction action, Callback callback) {
        try {
            if (farmId <= 0) throw new IllegalStateException("No active farm is selected");
            long now = System.currentTimeMillis();
            if (item.getCreatedAt() == 0) item.setCreatedAt(now);
            item.setUpdatedAt(now);
            db.runInTransaction(()->{
                if(action==SyncEntity.SyncAction.CREATE && item.getStage()==1){
                    java.util.List<com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity> picks=
                            db.processingPickDao().all(farmId);
                    com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity latest=null;
                    long batch=Long.parseLong(item.getBatchId());
                    for(com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity p:picks)
                        if(p.batchId==batch&&(latest==null||p.createdAt>latest.createdAt))latest=p;
                    if(latest!=null){
                        java.util.Set<Integer> confirmed=new java.util.HashSet<>();
                        for(com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity p:picks)
                            if(latest.requestId.equals(p.requestId)&&"CONFIRMED".equals(p.status))confirmed.add(p.partIndex);
                        if(confirmed.size()!=latest.totalParts)
                            throw new IllegalStateException("Confirm all staging parts before recording Stage 1.");
                    }
                }
                if(action==SyncEntity.SyncAction.CREATE && item.getStage()==2
                        && !com.afrinuts.farmos.ui.plant.StagingReleases.occupied(db,farmId,Long.parseLong(item.getBatchId())).isEmpty()){
                    boolean reason=false;
                    try{
                        com.google.gson.JsonObject data=com.google.gson.JsonParser.parseString(item.getStageDataJson()).getAsJsonObject();
                        reason=data.has("Staging release override")&&!data.getAsJsonObject("Staging release override")
                                .get("reason").getAsString().trim().isEmpty();
                    }catch(Exception ignored){}
                    if(!reason)throw new IllegalStateException("Release staging pallets first or provide an override reason.");
                }
                if(action==SyncEntity.SyncAction.CREATE) db.stageRecordDao().insert(item);
                else db.stageRecordDao().update(item);
            });
            if (!firestoreSync.isRemoteUpdate()) {
                sync.queueForSync("processing_stage_records", item.getId(), action);
                sync.triggerAutoSync();
            }
            main.post(callback::onSuccess);
        } catch (Exception e) {
            Log.e("StageRecordRepository", "Could not save stage record", e);
            main.post(() -> callback.onError(e.getMessage() == null ? "Could not save stage record" : e.getMessage()));
        }
    }
    public void deleteStageRecord(String id, Callback callback) {
        executor.execute(() -> {
            try {
                db.stageRecordDao().deleteById(id);
                if (!firestoreSync.isRemoteUpdate()) {
                    sync.queueForSync("processing_stage_records", id, SyncEntity.SyncAction.DELETE);
                    sync.triggerAutoSync();
                }
                main.post(callback::onSuccess);
            } catch (Exception e) { main.post(() -> callback.onError(e.getMessage())); }
        });
    }
    public List<StageRecordEntity> getByBatchIdSync(String id) { return db.stageRecordDao().getByBatchId(id); }
}
