package com.afrinuts.farmos.data.sync;

import android.content.Context;
import android.util.Log;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.Observer;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.integrity.IntegrityScanWorker;
import com.afrinuts.farmos.utils.NetworkUtils;
import com.afrinuts.farmos.utils.SessionManager;

import java.util.concurrent.TimeUnit;

public class SyncManager {
    private static final String TAG = "SyncManager";
    private static final String UNIQUE_SYNC_WORK = "auto_sync_work";
    private static final String PERIODIC_SYNC_WORK = "periodic_sync_work";

    private static SyncManager instance;
    private Context context;
    private AppDatabase database;
    private NetworkUtils networkUtils;
    private long currentFarmId;
    private SyncListener listener;
    private SyncListener syncCenterListener;

    private boolean isSyncing = false;
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    private boolean isInitialized = false;
    private boolean isPeriodicSyncScheduled = false;

    private Handler syncHandler = new Handler(Looper.getMainLooper());
    private final long SYNC_DEBOUNCE_MS = 500;
    private Runnable pendingSyncRunnable;

    // ✅ Track the current work ID to prevent duplicate observers
    private String currentWorkId = null;

    public interface SyncListener {
        void onSyncStarted();
        void onSyncCompleted(int syncedItems);
        void onSyncFailed(String error);
        void onOfflineMode();
        void onOnlineMode();
    }

    private SyncManager(Context context) {
        this.context = context.getApplicationContext();
        this.database = AppDatabase.getInstance(context);
        this.networkUtils = new NetworkUtils(context);
    }

    public static synchronized SyncManager getInstance(Context context) {
        if (instance == null) {
            instance = new SyncManager(context);
        }
        return instance;
    }

    public void init(LifecycleOwner lifecycleOwner, long farmId, SyncListener listener) {
        if (isInitialized) {
            Log.d(TAG, "Sync already initialized, skipping");
            return;
        }

        this.currentFarmId = farmId;
        this.listener = listener;

        if (networkUtils != null) {
            networkUtils.removeObservers(null);
        }

        networkUtils.observe(lifecycleOwner, new Observer<Boolean>() {
            @Override
            public void onChanged(Boolean isConnected) {
                if (isConnected) {
                    Log.d(TAG, "Network connected - debounced triggering sync");
                    if (listener != null) listener.onOnlineMode();
                    debouncedTriggerSync();
                } else {
                    Log.d(TAG, "Network disconnected");
                    if (listener != null) listener.onOfflineMode();
                }
            }
        });

        schedulePeriodicSync();

        isInitialized = true;
        Log.d(TAG, "SyncManager initialized for farm: " + farmId);
    }

    /** Refresh the farm context on account switch and drain retained uploads. */
    public void onAuthorizedSession(long farmId) {
        com.afrinuts.farmos.utils.SessionManager session=new com.afrinuts.farmos.utils.SessionManager(context);
        if(!session.isLoggedIn()||!SyncRoles.traceCreator(session.getUserRole()))return;
        currentFarmId=farmId;
        // Each authorized sign-in or Sync Center opening permits a fresh recovery.
        context.getSharedPreferences("journey_permission_recovery",Context.MODE_PRIVATE)
                .edit().putString("session_generation",java.util.UUID.randomUUID().toString()).commit();
        triggerAutoSync();
    }

    /** Supplies the active farm and a screen-scoped observer without replacing hub callbacks. */
    public void setSyncCenterContext(long farmId, SyncListener observer) {
        this.currentFarmId = farmId;
        this.syncCenterListener = observer;
    }

    public void clearSyncCenterListener(SyncListener observer) {
        if (syncCenterListener == observer) syncCenterListener = null;
    }

    private void notifyStarted() {
        mainHandler.post(() -> {
            if (listener != null) listener.onSyncStarted();
            if (syncCenterListener != null) syncCenterListener.onSyncStarted();
        });
    }

    private void notifyCompleted(int count) {
        if (listener != null) listener.onSyncCompleted(count);
        if (syncCenterListener != null) syncCenterListener.onSyncCompleted(count);
    }

    private void notifyFailed(String message) {
        if (listener != null) listener.onSyncFailed(message);
        if (syncCenterListener != null) syncCenterListener.onSyncFailed(message);
    }

    private void debouncedTriggerSync() {
        if (pendingSyncRunnable != null) {
            syncHandler.removeCallbacks(pendingSyncRunnable);
        }
        pendingSyncRunnable = () -> {
            triggerAutoSync();
        };
        syncHandler.postDelayed(pendingSyncRunnable, SYNC_DEBOUNCE_MS);
    }

    public void queueForSync(String entityType, long entityId, SyncEntity.SyncAction action) {
        if ("users".equalsIgnoreCase(entityType)) {
            Log.w(TAG, "⛔ Blocking user sync to prevent duplicates. entityId: " + entityId);
            return;
        }
        if (currentFarmId <= 0) {
            Log.e(TAG, "No farm ID set, cannot queue sync");
            return;
        }

        if ("certifications".equals(entityType) || "certification".equals(entityType)) {
            Log.w(TAG, "Certification sync should use String ID, not Long. Please use the String version.");
        }

        new Thread(() -> {
            synchronized ("integrity_finding".equals(entityType) ? database.syncDao() : new Object()) {
            SyncEntity existing = database.syncDao().getSyncItem(entityType, entityId);

            if (existing != null) {
                existing.setAction(action);
                existing.setStatus(SyncEntity.SyncStatus.PENDING);
                existing.setAttemptCount(0);
                if ("integrity_finding".equals(entityType)) existing.setErrorMessage(null);
                database.syncDao().update(existing);
                Log.d(TAG, "Updated sync item for entityType: " + entityType + ", entityId: " + entityId);
            } else {
                SyncEntity syncItem = new SyncEntity(
                        entityType,
                        entityId,
                        String.valueOf(currentFarmId),
                        action
                );
                database.syncDao().insert(syncItem);
                Log.d(TAG, "Created new sync item for entityType: " + entityType + ", entityId: " + entityId);
            }
            }

            if (NetworkUtils.isConnected(context)) {
                debouncedTriggerSync();
            }
        }).start();
    }

    // In SyncManager.java - add new method

    public void queueForSync(String entityType, String entityStringId, SyncEntity.SyncAction action) {
        if (currentFarmId <= 0) {
            Log.e(TAG, "No farm ID set, cannot queue sync");
            return;
        }

        new Thread(() -> {
            // Check if already queued
            SyncEntity existing = database.syncDao().getSyncItemByStringId(entityType, entityStringId);

            if (existing != null) {
                // Update existing
                existing.setAction(action);
                existing.setStatus(SyncEntity.SyncStatus.PENDING);
                existing.setAttemptCount(0);
                database.syncDao().update(existing);
                Log.d(TAG, "Updated sync item for entityType: " + entityType + ", entityStringId: " + entityStringId);
            } else {
                // Create new with string ID
                SyncEntity syncItem = new SyncEntity(entityType, entityStringId, String.valueOf(currentFarmId), action);
                database.syncDao().insert(syncItem);
                Log.d(TAG, "Created new sync item for entityType: " + entityType + ", entityStringId: " + entityStringId);
            }

            if (NetworkUtils.isConnected(context)) {
                debouncedTriggerSync();
            }
        }).start();
    }

    public boolean isSyncing() {
        return isSyncing;
    }

    public void triggerAutoSync() {
        triggerAutoSync(null);
    }

    private void triggerAutoSync(String explicitReceiptExpenseId) {
        Log.d(TAG, "triggerAutoSync called");
        if (currentFarmId <= 0) {
            Log.e(TAG, "No farm ID set, cannot sync");
            return;
        }

        if (isSyncing) {
            Log.d(TAG, "Sync already in progress, skipping trigger");
            return;
        }

        new Thread(() -> {
            int pendingCount = database.syncDao().getPendingCount();
            Log.d(TAG, "Pending items to sync: " + pendingCount);

            if (pendingCount == 0) {
                Log.d(TAG, "No pending items to sync");
                return;
            }

            Log.d(TAG, "Triggering auto-sync for " + pendingCount + " items");

            Constraints constraints = new Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build();

            Data.Builder input = new Data.Builder().putLong("farmId", currentFarmId);
            if (explicitReceiptExpenseId != null) input.putString("explicit_receipt_retry_id", explicitReceiptExpenseId);
            Data inputData = input.build();

            OneTimeWorkRequest syncWork = new OneTimeWorkRequest.Builder(AutoSyncWorker.class)
                    .setConstraints(constraints)
                    .setInputData(inputData)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .build();

            isSyncing = true;
            notifyStarted();

            // ✅ Cancel any existing work
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_SYNC_WORK);

            // ✅ Store the work ID
            String workId = syncWork.getId().toString();
            currentWorkId = workId;

            WorkManager.getInstance(context)
                    .beginUniqueWork(UNIQUE_SYNC_WORK, ExistingWorkPolicy.REPLACE, syncWork)
                    .enqueue();

            // ✅ Use a more reliable way to observe work completion
            mainHandler.post(() -> {
                WorkManager.getInstance(context).getWorkInfoByIdLiveData(syncWork.getId())
                        .observeForever(new Observer<WorkInfo>() {
                            @Override
                            public void onChanged(WorkInfo workInfo) {
                                if (workInfo == null) return;

                                Log.d(TAG, "WorkInfo state: " + workInfo.getState());

                                if (workInfo.getState() == WorkInfo.State.SUCCEEDED) {
                                    Log.d(TAG, "✅ Sync work SUCCEEDED");
                                    isSyncing = false;
                                    currentWorkId = null;
                                    int failed = workInfo.getOutputData().getInt("failed_count", 0);
                                    int completed = workInfo.getOutputData().getInt("synced_count", Math.max(0, pendingCount - failed));
                                    if (failed > 0) notifyFailed(workInfo.getOutputData().getString("failure_reason") != null
                                            ? workInfo.getOutputData().getString("failure_reason") : "Some records could not be synced");
                                    else notifyCompleted(completed);
                                    WorkManager.getInstance(context)
                                            .getWorkInfoByIdLiveData(syncWork.getId())
                                            .removeObserver(this);
                                } else if (workInfo.getState() == WorkInfo.State.FAILED) {
                                    Log.e(TAG, "❌ Sync work FAILED");
                                    isSyncing = false;
                                    currentWorkId = null;
                                    String reason = workInfo.getOutputData().getString("failure_reason");
                                    notifyFailed(reason == null ? "Sync failed" : reason);
                                    WorkManager.getInstance(context)
                                            .getWorkInfoByIdLiveData(syncWork.getId())
                                            .removeObserver(this);
                                } else if (workInfo.getState() == WorkInfo.State.CANCELLED) {
                                    Log.d(TAG, "⚠️ Sync work CANCELLED");
                                    isSyncing = false;
                                    currentWorkId = null;
                                    WorkManager.getInstance(context)
                                            .getWorkInfoByIdLiveData(syncWork.getId())
                                            .removeObserver(this);
                                }
                            }
                        });
            });

            // ✅ Add a timeout to prevent infinite sync
            mainHandler.postDelayed(() -> {
                if (isSyncing) {
                    Log.e(TAG, "⚠️ Sync timed out after 60 seconds - forcing reset");
                    isSyncing = false;
                    currentWorkId = null;
                    notifyFailed("Sync timeout");
                    // Cancel the work
                    WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_SYNC_WORK);
                }
            }, 60000); // 60 second timeout

        }).start();
    }

    private void schedulePeriodicSync() {
        scheduleCertificationDueCheck();
        if (isPeriodicSyncScheduled) {
            Log.d(TAG, "Periodic sync already scheduled");
            return;
        }

        if (currentFarmId <= 0) {
            Log.d(TAG, "No farm ID, skipping periodic sync");
            return;
        }

        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build();

        Data inputData = new Data.Builder()
                .putLong("farmId", currentFarmId)
                .build();

        PeriodicWorkRequest periodicSyncWork =
                new PeriodicWorkRequest.Builder(AutoSyncWorker.class, 6, TimeUnit.HOURS)
                        .setConstraints(constraints)
                        .setInputData(inputData)
                        .build();

        WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(
                        PERIODIC_SYNC_WORK,
                        ExistingPeriodicWorkPolicy.KEEP,
                        periodicSyncWork
                );

        Log.d(TAG, "Periodic sync scheduled every 6 hours");
        isPeriodicSyncScheduled = true;
    }

    private void scheduleCertificationDueCheck() {
        if (currentFarmId <= 0) {
            Log.d(TAG, "No farm ID, skipping certification due check scheduling");
            return;
        }

        Constraints constraints = new Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build();
        Data inputData = new Data.Builder()
                .putLong("farmId", currentFarmId)
                .build();
        PeriodicWorkRequest dueCheckWork =
                new PeriodicWorkRequest.Builder(CertificationDueCheckWorker.class, 24, TimeUnit.HOURS)
                        .setConstraints(constraints)
                        .setInputData(inputData)
                        .build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                CertificationDueCheckWorker.PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                dueCheckWork);
        Log.d(TAG, "Certification due check scheduled every 24 hours");

        Data assignmentInput = new Data.Builder()
                .putLong(IntegrityAssignmentCheckWorker.KEY_FARM_ID, currentFarmId)
                .build();
        PeriodicWorkRequest assignmentCheckWork = new PeriodicWorkRequest.Builder(
                IntegrityAssignmentCheckWorker.class, 24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInputData(assignmentInput)
                .build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                IntegrityAssignmentCheckWorker.PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                assignmentCheckWork);
        Log.d(TAG, "Integrity assignment check scheduled every 24 hours");

        Data integrityInput = new Data.Builder()
                .putLong(IntegrityScanWorker.KEY_FARM_ID, currentFarmId)
                .putString(IntegrityScanWorker.KEY_TRIGGER, "scheduled")
                .build();
        PeriodicWorkRequest integrityWork = new PeriodicWorkRequest.Builder(
                IntegrityScanWorker.class, 24, TimeUnit.HOURS)
                .setInputData(integrityInput)
                .build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                IntegrityScanWorker.PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                integrityWork);
        Log.d(TAG, "Integrity scan scheduled every 24 hours");
    }

    public void forceSyncNow() {
        forceSyncNowForReceipt(null);
    }

    private void forceSyncNowForReceipt(String explicitReceiptExpenseId) {
        Log.d(TAG, "forceSyncNow called");
        isSyncing = false;
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_SYNC_WORK);
        triggerAutoSync(explicitReceiptExpenseId);

        if (currentFarmId > 0) {
            FirestoreSyncManager firestoreSyncManager = FirestoreSyncManager.getInstance(context);
            firestoreSyncManager.stopListening();
            SessionManager sessionManager = new SessionManager(context);
            firestoreSyncManager.startListening(String.valueOf(currentFarmId),
                    sessionManager.isOwner(), sessionManager.getUserUid(), sessionManager.isSupervisor());
        } else {
            Log.w(TAG, "No farm ID set; skipped Firestore pull listener refresh");
        }
    }

    public interface ExplicitSyncCallback {
        void onPrepared(int pendingCount, boolean online, boolean farmReady);
    }

    /** Explicit taps retry parked permission failures; automatic worker runs still leave them parked. */
    public void retryPermissionFailuresAndSync() {
        retryPermissionFailuresAndSync(true, null);
    }

    /** Resets only this recorder-owned expense queue item before an explicit receipt retry. */
    public void retryExpenseRecord(String expenseId) {
        new Thread(() -> {
            java.util.List<SyncEntity> rows=database.syncDao().getByStringEntity("expense_record",expenseId);
            SyncEntity item=null;
            for(SyncEntity row:rows)if(row.getStatus()!=SyncEntity.SyncStatus.COMPLETED){item=row;break;}
            if(item==null){
                item=new SyncEntity("expense_record",expenseId,String.valueOf(currentFarmId),SyncEntity.SyncAction.UPDATE);
                database.syncDao().insert(item);
            }else{
                item.setAction(SyncEntity.SyncAction.UPDATE);item.setStatus(SyncEntity.SyncStatus.PENDING);
                item.setErrorMessage(null);item.setAttemptCount(0);item.setLastAttemptAt(0);database.syncDao().update(item);
            }
            // A historical queue row may have been duplicated by earlier attach/retry taps.
            // Keep one active update for this expense and settle any extras.
            for(SyncEntity duplicate:rows)if(duplicate.getId()!=item.getId()&&duplicate.getStatus()!=SyncEntity.SyncStatus.COMPLETED){
                duplicate.setStatus(SyncEntity.SyncStatus.COMPLETED);duplicate.setErrorMessage(null);database.syncDao().update(duplicate);
            }
            forceSyncNowForReceipt(expenseId);
        },"expense-receipt-retry").start();
    }

    /** Retry the existing payment queue row without creating a second payment. */
    public void retryExpensePayment(String paymentId) {
        new Thread(() -> {
            java.util.List<SyncEntity> rows=database.syncDao().getByStringEntity("expense_payment",paymentId);
            SyncEntity item=null;
            for(SyncEntity row:rows)if(row.getStatus()!=SyncEntity.SyncStatus.COMPLETED){item=row;break;}
            if(item==null)return;
            item.setStatus(SyncEntity.SyncStatus.PENDING);item.setErrorMessage(null);item.setAttemptCount(0);item.setLastAttemptAt(0);
            database.syncDao().update(item);
            for(SyncEntity duplicate:rows)if(duplicate.getId()!=item.getId()&&duplicate.getStatus()!=SyncEntity.SyncStatus.COMPLETED){duplicate.setStatus(SyncEntity.SyncStatus.COMPLETED);duplicate.setErrorMessage(null);database.syncDao().update(duplicate);}
            forceSyncNow();
        },"expense-payment-retry").start();
    }

    /** Sync Center uses the same reset path while retaining its pending/offline toast decisions. */
    public void retryPermissionFailuresAndSync(ExplicitSyncCallback callback) {
        retryPermissionFailuresAndSync(false, callback);
    }

    private void retryPermissionFailuresAndSync(boolean syncWhenEmpty, ExplicitSyncCallback callback) {
        new Thread(() -> {
            long farmId = currentFarmId;
            boolean online = NetworkUtils.isConnected(context);
            ExplicitSyncRetry.Result result = ExplicitSyncRetry.run(farmId, online, syncWhenEmpty,
                    new ExplicitSyncRetry.Queue() {
                        @Override public int retryPermissionFailures(String id) {
                            return retryPermissionFailuresForCurrentRole(id);
                        }
                        @Override public int getPendingCount() {
                            return database.syncDao().getPendingCount();
                        }
                    }, this::forceSyncNow);
            if (callback != null) {
                mainHandler.post(() -> callback.onPrepared(result.pendingCount,
                        result.online, result.farmReady));
            }
        }, "explicit-sync-retry").start();
    }

    private int retryPermissionFailuresForCurrentRole(String farmId) {
        SessionManager session = new SessionManager(context);
        int retried = 0;
        for (SyncEntity item : database.syncDao().getPendingSyncItems()) {
            if (!farmId.equals(item.getFarmId()) || item.getStatus() != SyncEntity.SyncStatus.FAILED
                    || !SyncPermissionPolicy.isPermissionMessage(item.getErrorMessage())
                    || !canCurrentRoleWrite(item, session)) continue;
            item.setStatus(SyncEntity.SyncStatus.PENDING);
            item.setErrorMessage(null);
            item.setAttemptCount(0);
            database.syncDao().update(item);
            retried++;
        }
        return retried;
    }

    private boolean canCurrentRoleWrite(SyncEntity item, SessionManager session) {
        com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role = session.getUserRole();
        if (role == null) return false;
        String type = item.getEntityType();
        if("expense_record".equals(type)){
            com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity row=database.expenseRecordDao().get(Long.parseLong(item.getFarmId()),item.getEntityStringId());
            if(row==null)return false;
            String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(role,session.getBusinessRoles());
            return ("CEO".equals(capacity)||"CFO".equals(capacity)) || (session.getUserUid().equals(row.recorderUid)
                && com.afrinuts.farmos.ui.finance.ExpensePolicy.forCapacity(capacity).stream().anyMatch(c->c.key.equals(row.categoryKey)));
        }
        if("expense_payment".equals(type)){
            String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(role,session.getBusinessRoles());
            return "CEO".equals(capacity)||"CFO".equals(capacity);
        }
        if ("accounting_journal".equals(type) || "accounting_account".equals(type)
                || "revenues".equals(type) || "expenses".equals(type)) {
            String capacity = com.afrinuts.farmos.utils.AccessMap.financeCapacity(role, session.getBusinessRoles());
            return "CEO".equals(capacity) || "CFO".equals(capacity);
        }
        if ("integrity_finding".equals(type)) {
            com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity finding = database.integrityFindingDao().getById(item.getEntityId());
            return SyncPermissionPolicy.canSyncIntegrityFinding(role, item.getAction(),
                    finding == null ? null : finding.getOwnerId(), session.getUserUid(), session.getBusinessRoles());
        }
        if ("task".equals(type) || "tasks".equals(type)) {
            com.afrinuts.farmos.data.local.entity.TaskEntity task = database.taskDao().getTaskById(item.getEntityId());
            return task != null && SyncPermissionPolicy.taskTypeMatchesArea(task.getWorkArea(),
                    task.getType() == null ? null : task.getType().name())
                    && SyncPermissionPolicy.canSyncTask(role, item.getAction(), task.getWorkArea(),
                    task.getType().name(), task.getCreatedByUid(), session.getUserUid(), session.getBusinessRoles());
        }
        if ("quality_batch".equals(type) || "batch_traceability".equals(type) || "master_traceability".equals(type)) {
            com.afrinuts.farmos.data.local.entity.QualityBatchEntity batch = null;
            if ("quality_batch".equals(type)) batch = database.qualityBatchDao().getBatchById(item.getEntityId());
            else if ("batch_traceability".equals(type)) {
                com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity trace = database.batchTraceabilityDao().getById(item.getEntityId());
                if (trace != null && trace.getQualityBatchId() != null) batch = database.qualityBatchDao().getBatchById(trace.getQualityBatchId());
            }
            return SyncPermissionPolicy.canSyncJourneyRecord(role, type, item.getAction(),
                    batch != null && batch.isRcn(), batch != null && batch.isSaleable(), session.getBusinessRoles());
        }
        if ("suppliers".equals(type)) {
            if (SyncPermissionPolicy.canSyncSupplier(role, item.getAction())) return true;
            com.afrinuts.farmos.data.local.entity.SupplierEntity supplier = database.supplierDao().getSupplierById(item.getEntityId());
            return SyncPermissionPolicy.canSyncFieldActivation(role, item.getAction(),
                    supplier != null && supplier.getStatus() == com.afrinuts.farmos.data.local.entity.SupplierEntity.SupplierStatus.ACTIVE && supplier.isActive());
        }
        // Unknown or role-scoped types stay parked until an explicit policy grants this role.
        return role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OWNER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.CEO;
    }

    public interface SyncCountCallback {
        void onCountReceived(int count);
    }

    public void getPendingCount(SyncCountCallback callback) {
        new Thread(() -> {
            int count = database.syncDao().getPendingCount();
            mainHandler.post(() -> callback.onCountReceived(count));
        }).start();
    }

    public void shutdown() {
        if (networkUtils != null) {
            networkUtils.removeObservers(null);
        }
    }

    public void markAsSynced(long syncItemId) {
        new Thread(() -> {
            SyncEntity syncItem = database.syncDao().getSyncItemById(syncItemId);
            if (syncItem != null) {
                syncItem.setStatus(SyncEntity.SyncStatus.COMPLETED);
                database.syncDao().update(syncItem);
                Log.d(TAG, "Marked sync item as synced: " + syncItemId);
            }
        }).start();
    }

    public void markAsFailed(long syncItemId) {
        new Thread(() -> {
            SyncEntity syncItem = database.syncDao().getSyncItemById(syncItemId);
            if (syncItem != null) {
                syncItem.setStatus(SyncEntity.SyncStatus.FAILED);
                syncItem.setAttemptCount(syncItem.getAttemptCount() + 1);
                database.syncDao().update(syncItem);
                Log.d(TAG, "Marked sync item as failed: " + syncItemId +
                        " (attempt " + syncItem.getAttemptCount() + ")");
            }
        }).start();
    }

    public SyncEntity getSyncItem(String entityType, long entityId) {
        return database.syncDao().getSyncItem(entityType, entityId);
    }
}
