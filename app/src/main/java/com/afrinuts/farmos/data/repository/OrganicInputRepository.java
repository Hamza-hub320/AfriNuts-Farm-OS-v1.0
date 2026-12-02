package com.afrinuts.farmos.data.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.lifecycle.LiveData;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.dao.OrganicInputDao;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.FirestoreSyncManager;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.CertificationIdUtils;
import com.afrinuts.farmos.utils.OrganicInputIdGenerator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OrganicInputRepository {
    private static final String TAG = "OrganicInputRepo";
    private final AppDatabase database;
    private final OrganicInputDao dao;
    private final SyncManager syncManager;
    private final FirestoreSyncManager firestoreSyncManager;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final long farmId;
    public interface InsertCallback { void onSuccess(String inputId); void onError(String error); }
    public interface RepositoryCallback<T> { void onSuccess(T result); void onError(String error); }

    public OrganicInputRepository(Context context, long farmId) {
        database = AppDatabase.getInstance(context);
        dao = database.organicInputDao();
        syncManager = SyncManager.getInstance(context);
        firestoreSyncManager = FirestoreSyncManager.getInstance(context);
        this.farmId = farmId;
    }
    public void insertOrganicInput(OrganicInputEntity input, InsertCallback callback) {
        executor.execute(() -> {
            try {
                String programme = CertificationIdUtils.programmeCodeFromCertificationId(input.getCertificationId());
                String prefix = OrganicInputIdGenerator.sequencePrefix(programme);
                int next = CertificationIdUtils.trailingSequence(dao.getMaxOrganicInputIdForPrefix(prefix), prefix) + 1;
                input.setInputId(OrganicInputIdGenerator.buildOrganicInputId(programme, next));
                input.setFarmId(farmId);
                try { dao.insertAbort(input); }
                catch (android.database.sqlite.SQLiteConstraintException e) {
                    mainHandler.post(() -> callback.onError(CertificationIdUtils.collisionMessage()));
                    return;
                }
                if (!firestoreSyncManager.isRemoteUpdate()) {
                    syncManager.queueForSync("organic_inputs", input.getInputId(), SyncEntity.SyncAction.CREATE);
                    syncManager.triggerAutoSync();
                }
                mainHandler.post(() -> callback.onSuccess(input.getInputId()));
            } catch (Exception e) {
                Log.e(TAG, "Error inserting organic input", e);
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }
    public void updateOrganicInput(OrganicInputEntity input, RepositoryCallback<Boolean> callback) {
        executor.execute(() -> {
            try {
                input.setUpdatedAt(System.currentTimeMillis());
                dao.update(input);
                if (!firestoreSyncManager.isRemoteUpdate()) {
                    syncManager.queueForSync("organic_inputs", input.getInputId(), SyncEntity.SyncAction.UPDATE);
                    syncManager.triggerAutoSync();
                }
                mainHandler.post(() -> callback.onSuccess(true));
            } catch (Exception e) {
                Log.e(TAG, "Error updating organic input", e);
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }
    public LiveData<List<OrganicInputEntity>> getInputsByCertificationIdLiveData(String id) { return dao.getInputsByCertificationIdLiveData(id); }
    public List<OrganicInputEntity> getInputsByCertificationIdSync(String id) { return dao.getInputsByCertificationId(id); }
    public OrganicInputEntity getInputByIdSync(String id) { return dao.getInputById(id); }
    public void shutdown() { executor.shutdown(); }
}
