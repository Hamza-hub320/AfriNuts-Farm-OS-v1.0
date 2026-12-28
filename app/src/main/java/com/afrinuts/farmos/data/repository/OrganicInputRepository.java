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
import com.afrinuts.farmos.data.model.OrganicInputDeletionAudit;
import com.afrinuts.farmos.data.sync.FirestoreSyncManager;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.CertificationIdUtils;
import com.afrinuts.farmos.utils.OrganicInputIdGenerator;
import com.afrinuts.farmos.utils.OrganicInputDeletionPolicy;
import com.afrinuts.farmos.utils.SessionManager;
import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OrganicInputRepository {
    private static final String TAG = "OrganicInputRepo";
    private final AppDatabase database;
    private final OrganicInputDao dao;
    private final SyncManager syncManager;
    private final FirestoreSyncManager firestoreSyncManager;
    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final long farmId;
    public interface InsertCallback { void onSuccess(String inputId); void onError(String error); }
    public interface RepositoryCallback<T> { void onSuccess(T result); void onError(String error); }

    public OrganicInputRepository(Context context, long farmId) {
        this.context = context.getApplicationContext();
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
    public void deleteOrganicInput(OrganicInputEntity input, String reason, RepositoryCallback<Boolean> callback) {
        executor.execute(() -> {
            SessionManager session = new SessionManager(context);
            UserEntity.UserRole role = session.getUserRole();
            if (!OrganicInputDeletionPolicy.canDelete(role)) {
                mainHandler.post(() -> callback.onError("Only the Owner or CEO can delete organic inputs."));
                return;
            }
            String deleterUid = session.getUserUid();
            if (deleterUid == null || deleterUid.trim().isEmpty()) {
                mainHandler.post(() -> callback.onError("Could not identify the current user. The input was not deleted."));
                return;
            }
            String reasonError = OrganicInputDeletionPolicy.reasonError(reason);
            if (reasonError != null) {
                mainHandler.post(() -> callback.onError(reasonError));
                return;
            }
            String typedReason = reason.trim();
            if (input == null || input.getInputId() == null || input.getInputId().trim().isEmpty()) {
                mainHandler.post(() -> callback.onError("Organic input not found."));
                return;
            }
            String inputId = input.getInputId();
            File auditFile = null;
            try {
                OrganicInputEntity current = dao.getInputById(inputId);
                if (current == null || current.getFarmId() != farmId) {
                    mainHandler.post(() -> callback.onError("Organic input not found."));
                    return;
                }
                OrganicInputDeletionAudit audit = new OrganicInputDeletionAudit();
                audit.inputId = current.getInputId();
                audit.certificationId = current.getCertificationId();
                audit.farmId = current.getFarmId();
                audit.inputName = current.getInputName();
                audit.inputType = current.getInputType() == null ? null : current.getInputType().name();
                audit.applicationDate = current.getApplicationDate();
                audit.quantity = current.getQuantity();
                audit.unit = current.getUnit();
                audit.blockId = current.getBlockId();
                audit.operator = current.getOperatorId();
                audit.certificationCompliance = current.isCertificationCompliance();
                audit.reason = typedReason;
                String deleterName = session.getUserName();
                audit.deletedByName = deleterName == null || deleterName.trim().isEmpty()
                        ? "User " + deleterUid : deleterName;
                audit.deletedByUid = deleterUid;
                audit.deletedByRole = role.name();
                audit.deletedAt = System.currentTimeMillis();

                // Persist the evidence first. A failure here leaves the input untouched.
                OrganicInputDeletionAuditStore.write(context, audit);
                auditFile = OrganicInputDeletionAuditStore.fileFor(context, inputId);
                boolean queueLocalSync = !firestoreSyncManager.isRemoteUpdate();
                database.runInTransaction(() -> {
                    OrganicInputEntity latest = dao.getInputById(inputId);
                    if (latest == null || latest.getFarmId() != farmId) {
                        throw new IllegalStateException("Organic input not found.");
                    }
                    if (queueLocalSync) {
                        queueSyncItem("organic_input_deletion_audits", inputId, SyncEntity.SyncAction.CREATE);
                        queueSyncItem("organic_inputs", inputId, SyncEntity.SyncAction.DELETE);
                    }
                    dao.deleteById(inputId);
                });
                if (queueLocalSync) syncManager.triggerAutoSync();
                mainHandler.post(() -> callback.onSuccess(true));
            } catch (Exception e) {
                if (auditFile != null && auditFile.exists()) auditFile.delete();
                Log.e(TAG, "Error deleting organic input", e);
                String error = e.getMessage() == null || e.getMessage().trim().isEmpty()
                        ? "Could not save the deletion audit. The input was not deleted." : e.getMessage();
                mainHandler.post(() -> callback.onError(error));
            }
        });
    }
    private void queueSyncItem(String entityType, String inputId, SyncEntity.SyncAction action) {
        SyncEntity existing = database.syncDao().getSyncItemByStringId(entityType, inputId);
        if (existing == null) {
            database.syncDao().insert(new SyncEntity(entityType, inputId, String.valueOf(farmId), action));
            return;
        }
        existing.setAction(action);
        existing.setStatus(SyncEntity.SyncStatus.PENDING);
        existing.setAttemptCount(0);
        existing.setLastAttemptAt(0);
        existing.setErrorMessage(null);
        database.syncDao().update(existing);
    }
    public LiveData<List<OrganicInputEntity>> getInputsByCertificationIdLiveData(String id) { return dao.getInputsByCertificationIdLiveData(id); }
    public List<OrganicInputEntity> getInputsByCertificationIdSync(String id) { return dao.getInputsByCertificationId(id); }
    public OrganicInputEntity getInputByIdSync(String id) { return dao.getInputById(id); }
    public void shutdown() { executor.shutdown(); }
}
