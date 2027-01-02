package com.afrinuts.farmos.data.sync;

import static com.afrinuts.farmos.data.remote.FirebaseManager.COLLECTION_FARMS;
import static com.afrinuts.farmos.data.remote.FirebaseManager.SUBCOLLECTION_TASKS;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import androidx.work.Data;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.AuditEntity;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import com.afrinuts.farmos.data.model.OrganicInputDeletionAudit;
import com.afrinuts.farmos.data.repository.OrganicInputDeletionAuditStore;
import com.afrinuts.farmos.data.local.entity.AttendanceEntity;
import com.afrinuts.farmos.data.local.entity.AccountEntity;
import com.afrinuts.farmos.data.local.entity.JournalEntryEntity;
import com.afrinuts.farmos.data.local.entity.JournalLineEntity;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.BlockEntity;
import com.afrinuts.farmos.data.local.entity.CertificationEntity;
import com.afrinuts.farmos.data.local.entity.DocumentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.InspectionEntity;
import com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity;
import com.afrinuts.farmos.data.local.entity.PhotoEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.RevenueEntity;
import com.afrinuts.farmos.data.local.entity.SupplierCommitmentEntity;
import com.afrinuts.farmos.data.local.entity.SupplierDisputeEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.SupplierInspectionEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.TaskAssignmentHistoryEntity;
import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.local.entity.VerificationEntity;
import com.afrinuts.farmos.data.remote.EntityMapper;
import com.afrinuts.farmos.data.remote.FirebaseManager;
import com.afrinuts.farmos.utils.NetworkUtils;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.SetOptions;
import com.afrinuts.farmos.data.local.entity.MasterBatchTraceabilityEntity;

import java.io.File;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

public class AutoSyncWorker extends Worker {
    private static final String TAG = "AutoSyncWorker";

    private AppDatabase database;
    private FirebaseManager firebaseManager;
    private String farmId;

    public AutoSyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
        database = AppDatabase.getInstance(context);
        firebaseManager = FirebaseManager.getInstance();
        farmId = String.valueOf(getInputData().getLong("farmId", -1));
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d(TAG, "========== AUTO SYNC WORKER STARTED ==========");
        Log.d(TAG, "Farm ID: " + farmId);

        // A process death can leave an item stuck in SYNCING. Make it eligible again.
        database.syncDao().reclaimStaleSyncing(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1));

        // Check if we have internet
        if (!NetworkUtils.isConnected(getApplicationContext())) {
            Log.e(TAG, "No internet connection, rescheduling...");
            return Result.retry();
        }

        if (farmId == null) {
            Log.e(TAG, "No farmId provided");
            return Result.failure();
        }

        try {
            recoverStagePermissionFailuresOnce();
            recoverExpensePaymentPermissionFailuresForChiefSync();
            java.util.Set<Long> recovered = recoverJourneyPermissionFailures();
            // Get all pending sync items
            List<SyncEntity> pendingItems = database.syncDao().getPendingSyncItems();
            if (pendingItems.stream().anyMatch(item -> item.getFarmId() != null && item.getFarmId().equals(farmId)
                    && SyncPermissionPolicy.shouldDeferPermissionFailure(item.getStatus(), item.getErrorMessage())))
                logCurrentSessionProfileDiagnosis(pendingItems, farmId);
            Log.d(TAG, "Found " + pendingItems.size() + " pending items");

            if (pendingItems.isEmpty()) {
                Log.d(TAG, "No pending items to sync");
                return Result.success(new Data.Builder().putInt("failed_count", 0).build());
            }

            int successCount = 0;
            SyncRunResults results = new SyncRunResults();


            // Process each item
            for (SyncEntity syncItem : pendingItems) {
                if (syncItem.getFarmId() != null && !syncItem.getFarmId().equals(farmId)) {
                    results.deferred();
                    continue;
                }
                // A permission denial needs an authorized session or an explicit retry.
                // Keep the failed row visible in Sync Center while continuing the queue.
                if (SyncPermissionPolicy.shouldDeferPermissionFailure(
                        syncItem.getStatus(), syncItem.getErrorMessage())) {
                    if (deferForCurrentRole(syncItem)) {
                        syncItem.setStatus(SyncEntity.SyncStatus.PENDING);
                        syncItem.setErrorMessage(deferredReason(syncItem));
                        database.syncDao().update(syncItem);
                    }
                    results.deferred();
                    continue;
                }
                if (syncItem.getStatus() == SyncEntity.SyncStatus.FAILED
                        && "Local record not found".equals(syncItem.getErrorMessage())) {
                    results.deferred();
                    continue;
                }
                if (deferForCurrentRole(syncItem)) {
                    results.deferred();
                    if (syncItem.getStatus() == SyncEntity.SyncStatus.PENDING) {
                        String reason = deferredReason(syncItem);
                        if (!reason.equals(syncItem.getErrorMessage())) {
                            syncItem.setErrorMessage(reason);
                            database.syncDao().update(syncItem);
                        }
                    }
                    Log.d(TAG, "Retaining sync item for an authorized session: " + syncItem.getEntityType());
                    continue;
                }
                Log.d(TAG, "Processing sync item: " + syncItem.getEntityType() +
                        ":" + syncItem.getEntityId() + " action: " + syncItem.getAction());

                boolean success = processSyncItem(syncItem);
                if (success) successCount++;
                if ("expense_payment".equals(syncItem.getEntityType())) logPaymentSyncOutcome(syncItem, success);
                results.attempted(success,syncItem.getErrorMessage());
                if(recovered.contains(syncItem.getId())) logJourneyRecovery(syncItem, success);
            }

            Log.d(TAG, "Sync completed - Success: " + successCount + ", Failed: " + results.failedCount() + ", Deferred: " + results.deferredCount());

            // Clean up old completed items (older than 7 days)
            long weekAgo = System.currentTimeMillis() - (7 * 24 * 60 * 60 * 1000);
            int deleted = database.syncDao().deleteOldCompleted(weekAgo);
            Log.d(TAG, "Cleaned up " + deleted + " old completed items");

            Log.d(TAG, "========== AUTO SYNC WORKER FINISHED ==========");

            if (results.failedCount() > 0) {
                return Result.success(new Data.Builder()
                        .putInt("synced_count", successCount)
                        .putInt("failed_count", results.failedCount())
                        .putInt("deferred_count", results.deferredCount())
                        .putString("failure_reason", results.failureReason())
                        .build());
            }
            if (successCount > 0) {
                getApplicationContext().getSharedPreferences("sync_center", Context.MODE_PRIVATE)
                        .edit().putLong("last_sync_success_" + farmId, System.currentTimeMillis()).apply();
            }
            return Result.success(new Data.Builder().putInt("synced_count", successCount).putInt("failed_count", 0).putInt("deferred_count", results.deferredCount()).build());

        } catch (Exception e) {
            Log.e(TAG, "Sync failed with exception", e);
            return Result.retry();
        }
    }

    private String deferredReason(SyncEntity item) {
        if ("batch_traceability".equals(item.getEntityType())) {
            BatchTraceabilityEntity trace = database.batchTraceabilityDao().getById(item.getEntityId());
            if (trace != null && trace.getQualityBatchId() != null)
                for (SyncEntity parent : database.syncDao().getByEntity("quality_batch", trace.getQualityBatchId()))
                    if (parent.getStatus() != SyncEntity.SyncStatus.COMPLETED)
                        return "Waiting for linked quality batch " + trace.getQualityBatchId() + " to sync.";
        }
        return "Waiting for an authorized account for " + item.getEntityType() + ".";
    }

    private void recoverIntegrityPermissionFailuresOnce() {
        com.afrinuts.farmos.utils.SessionManager session =
                new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        UserEntity.UserRole role = session.getUserRole();
        if (!session.isLoggedIn() || session.getUserUid() == null
                || (role != UserEntity.UserRole.OWNER && role != UserEntity.UserRole.CEO)) return;
        com.google.firebase.auth.FirebaseUser user = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !session.getUserUid().equals(user.getUid())) return;
        android.content.SharedPreferences prefs = getApplicationContext()
                .getSharedPreferences("integrity_permission_recovery", Context.MODE_PRIVATE);
        String key = "fix63_" + farmId + "_" + user.getUid() + "_";
        for (SyncEntity item : database.syncDao().getPendingSyncItems()) {
            if (!farmId.equals(item.getFarmId()) || !"integrity_finding".equals(item.getEntityType())
                    || item.getStatus() != SyncEntity.SyncStatus.FAILED
                    || item.getAction() == SyncEntity.SyncAction.DELETE
                    || !SyncPermissionPolicy.isPermissionMessage(item.getErrorMessage())
                    || prefs.getBoolean(key + item.getId(), false)) continue;
            item.setStatus(SyncEntity.SyncStatus.PENDING);
            item.setErrorMessage(null);
            item.setAttemptCount(0);
            database.syncDao().update(item);
            prefs.edit().putBoolean(key + item.getId(), true).apply();
        }
    }

    // A shared local queue can contain work created by a different signed-in role.
    // Keep those records pending for an authorized session instead of attempting a
    // forbidden write during a Supervisor's warehouse confirmation.
    // Retry previously denied stage writes once after installing the stage-rule fix.
    private void recoverStagePermissionFailuresOnce() {
        com.afrinuts.farmos.utils.SessionManager session =
                new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        UserEntity.UserRole role = session.getUserRole();
        if (role != UserEntity.UserRole.OPERATOR && !session.isNdcSupervisor()) return;
        if (session.getUserUid() == null) return;
        android.content.SharedPreferences prefs = getApplicationContext()
                .getSharedPreferences("stage_permission_recovery", Context.MODE_PRIVATE);
        String key = "fix48_" + farmId + "_" + session.getUserUid();
        for (SyncEntity item : database.syncDao().getPendingSyncItems()) {
            if (!farmId.equals(item.getFarmId()) || item.getStatus() != SyncEntity.SyncStatus.FAILED
                    || !("stage_record".equals(item.getEntityType()) || "processing_stage_records".equals(item.getEntityType()))
                    || !SyncPermissionPolicy.isPermissionMessage(item.getErrorMessage())
                    || item.getAction() == SyncEntity.SyncAction.DELETE
                    || prefs.getBoolean(key + "_" + item.getId(), false)) continue;
            item.setStatus(SyncEntity.SyncStatus.PENDING);
            item.setErrorMessage(null);
            item.setAttemptCount(0);
            database.syncDao().update(item);
            prefs.edit().putBoolean(key + "_" + item.getId(), true).apply();
        }
    }

    private java.util.Set<Long> recoverJourneyPermissionFailures() {
        java.util.Set<Long> recovered=new java.util.HashSet<>();
        com.afrinuts.farmos.utils.SessionManager session =
                new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        if(!session.isLoggedIn()||!SyncRoles.traceCreator(session.getUserRole()))return recovered;
        com.google.firebase.auth.FirebaseUser user=com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        if(user==null||!user.getUid().equals(session.getUserUid()))return recovered;
        android.content.SharedPreferences prefs=getApplicationContext()
            .getSharedPreferences("journey_permission_recovery",Context.MODE_PRIVATE);
        String generation=prefs.getString("session_generation",null);
        if(generation==null)return recovered;
        String key="fix70_"+farmId+"_"+user.getUid()+"_";
        for(SyncEntity item:database.syncDao().getPendingSyncItems()){
            String type=item.getEntityType();
            if(!farmId.equals(item.getFarmId())||!("suppliers".equals(type)||"batch_traceability".equals(type))
                ||item.getStatus()!=SyncEntity.SyncStatus.FAILED||item.getAction()==SyncEntity.SyncAction.DELETE
                ||!SyncPermissionPolicy.isPermissionMessage(item.getErrorMessage())||deferForCurrentRole(item))continue;
            synchronized(JourneyRecoveryPolicy.class) {
                if(!JourneyRecoveryPolicy.canClaim(generation,prefs.getString(key+item.getId(),null)))continue;
                if(!prefs.edit().putString(key+item.getId(),generation).commit())continue;
            }
            Log.i(TAG,"Journey recovery attempt type="+type+" action="+item.getAction()
                    +" entityId="+item.getEntityId()+" attemptCount="+item.getAttemptCount());
            item.setStatus(SyncEntity.SyncStatus.PENDING);item.setErrorMessage(null);item.setAttemptCount(0);
            database.syncDao().update(item);recovered.add(item.getId());
        }
        return recovered;
    }

    /** A chief sync run is itself the retry door; never burn a one-time recovery flag. */
    private void recoverExpensePaymentPermissionFailuresForChiefSync(){
        com.afrinuts.farmos.utils.SessionManager session=new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
        com.google.firebase.auth.FirebaseUser user=com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        boolean matches=user!=null&&user.getUid().equals(session.getUserUid());
        boolean chief="CEO".equals(capacity)||"CFO".equals(capacity);
        for(SyncEntity item:database.syncDao().getPendingSyncItems()){
            if(!farmId.equals(item.getFarmId())||!"expense_payment".equals(item.getEntityType())||item.getStatus()!=SyncEntity.SyncStatus.FAILED
                    ||item.getAction()==SyncEntity.SyncAction.DELETE||!SyncPermissionPolicy.isPermissionMessage(item.getErrorMessage()))continue;
            if(!chief||!matches){Log.i(TAG,"Expense payment sync queue="+item.getId()+" outcome="+(!chief?"SESSION_NOT_CHIEF":"AUTH_MISMATCH")+" capacity="+capacity+" authMatchesSession="+matches);continue;}
            item.setStatus(SyncEntity.SyncStatus.PENDING);item.setErrorMessage(null);item.setAttemptCount(0);database.syncDao().update(item);
            Log.i(TAG,"Expense payment sync queue="+item.getId()+" outcome=RETRY_QUEUED capacity="+capacity+" authMatchesSession=true");
        }
    }

    private void logPaymentSyncOutcome(SyncEntity item,boolean success){
        com.afrinuts.farmos.utils.SessionManager session=new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        com.google.firebase.auth.FirebaseUser user=com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        boolean matches=user!=null&&user.getUid().equals(session.getUserUid());
        String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
        String outcome=success?"UPLOADED":SyncPermissionPolicy.isPermissionMessage(item.getErrorMessage())?"PERMISSION_DENIED":"UPLOAD_FAILED";
        Log.i(TAG,"Expense payment sync queue="+item.getId()+" outcome="+outcome+" capacity="+capacity+" authMatchesSession="+matches);
    }

    private void logJourneyRecovery(SyncEntity item,boolean uploaded) {
        com.afrinuts.farmos.utils.SessionManager session=new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        com.google.firebase.auth.FirebaseUser user=com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        boolean matches=user!=null&&user.getUid().equals(session.getUserUid());
        String code=uploaded?"UPLOADED":SyncPermissionPolicy.isPermissionMessage(item.getErrorMessage())
                ?"PERMISSION_DENIED":"UPLOAD_FAILED";
        Log.i(TAG,"Journey recovery type="+item.getEntityType()+" action="+item.getAction()
            +" entityId="+item.getEntityId()+" attemptCount="+Math.max(1,item.getAttemptCount())
            +" outcome="+code+" collection="+syncCollection(item)+" document="+syncDocumentId(item)
            +" queue="+item.getId()+" role="+session.getUserRole()+" authMatchesSession="+matches);
    }

    private boolean deferForCurrentRole(SyncEntity item) {
        com.afrinuts.farmos.utils.SessionManager session =
                new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        if (!session.isLoggedIn() || session.getUserRole() == null) return true;
        String type = item.getEntityType();
        if ("expense_record".equals(type)) {
            ExpenseRecordEntity row=database.expenseRecordDao().get(Long.parseLong(item.getFarmId()),item.getEntityStringId());
            if(row==null)return false;
            String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
            // Only the explicit detail-screen retry bypasses the local category gate. The
            // server still enforces recorder ownership and the receipt-only SUBMITTED branch.
            String explicitRetry=getInputData().getString("explicit_receipt_retry_id");
            if (row.id.equals(explicitRetry) && session.getUserUid()!=null && session.getUserUid().equals(row.recorderUid)
                    && "SUBMITTED".equals(row.state)) {
                Log.i(TAG,"Explicit receipt retry scope capacity="+capacity+" category="+row.categoryKey+" recorderMatch=true");
                return false;
            }
            return !("CEO".equals(capacity)||"CFO".equals(capacity)||
                (session.getUserUid()!=null&&session.getUserUid().equals(row.recorderUid)&&com.afrinuts.farmos.ui.finance.ExpensePolicy.forCapacity(capacity).stream().anyMatch(c->c.key.equals(row.categoryKey))));
        }
        if ("expense_payment".equals(type)) {
            String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
            return !"CEO".equals(capacity)&&!"CFO".equals(capacity);
        }
        if ("revenues".equals(type) || "expenses".equals(type) || "accounting_account".equals(type) || "accounting_journal".equals(type)) {
            String capacity = com.afrinuts.farmos.utils.AccessMap.financeCapacity(
                    session.getUserRole(), session.getBusinessRoles());
            if (!"CEO".equals(capacity) && !"CFO".equals(capacity)) return true;
        }
        if ("finance_record".equals(type)) {
            com.afrinuts.farmos.data.local.entity.FinanceRecordEntity row =
                database.financeRecordDao().get(item.getEntityStringId());
            if (row == null) return false;
            com.google.gson.JsonObject payload=com.google.gson.JsonParser.parseString(row.payloadJson).getAsJsonObject();
            return !java.util.Objects.equals(session.getUserUid(),com.afrinuts.farmos.utils.FinanceState.str(payload,"actorUid"));
        }
        if ("warehouse_setup".equals(type)) {
            UserEntity user = database.userDao().getUserByUid(session.getUserUid());
            return !com.afrinuts.farmos.utils.AccessMap.canUseFab("WAREHOUSE_SETUP",
                    session.getUserRole(), user == null ? "" : user.getBusinessRoles());
        }
        if ("suppliers".equals(type)) {
            if (SyncPermissionPolicy.canSyncSupplier(session.getUserRole(), item.getAction())) return false;
            com.afrinuts.farmos.data.local.entity.SupplierEntity supplier = database.supplierDao().getSupplierById(item.getEntityId());
            return !SyncPermissionPolicy.canSyncFieldActivation(session.getUserRole(), item.getAction(),
                    supplier != null && supplier.getStatus() == com.afrinuts.farmos.data.local.entity.SupplierEntity.SupplierStatus.ACTIVE && supplier.isActive());
        }
        if ("quality_batch".equals(type) || "batch_traceability".equals(type) || "master_traceability".equals(type)) {
            QualityBatchEntity batch = null;
            if ("quality_batch".equals(type)) {
                batch = database.qualityBatchDao().getBatchById(item.getEntityId());
            } else if ("batch_traceability".equals(type)) {
                BatchTraceabilityEntity trace = database.batchTraceabilityDao().getById(item.getEntityId());
                if (trace != null && trace.getQualityBatchId() != null)
                    batch = database.qualityBatchDao().getBatchById(trace.getQualityBatchId());
                if (session.getUserRole() == UserEntity.UserRole.QC_OFFICER && batch != null) {
                    // The linked intake must reach the server before its create-only trace.
                    for (SyncEntity pending : database.syncDao().getByEntity("quality_batch", batch.getId()))
                        if (pending.getStatus() != SyncEntity.SyncStatus.COMPLETED) return true;
                }
            }
            return !SyncPermissionPolicy.canSyncJourneyRecord(session.getUserRole(), type, item.getAction(),
                    batch != null && batch.isRcn(), batch != null && batch.isSaleable(), session.getBusinessRoles());
        }
        if ("integrity_finding".equals(type)) {
            IntegrityFindingEntity finding = database.integrityFindingDao().getById(item.getEntityId());
            return !SyncPermissionPolicy.canSyncIntegrityFinding(session.getUserRole(), item.getAction(),
                    finding == null ? null : finding.getOwnerId(), session.getUserUid(), session.getBusinessRoles());
        }
        if ("task".equals(type) || "tasks".equals(type)) {
            TaskEntity task = database.taskDao().getTaskById(item.getEntityId());
            if (task == null) return false; // Preserve the exact stale-local-row failure; no server write is attempted.
            String taskType = task.getType() == null ? null : task.getType().name();
            if (!SyncPermissionPolicy.taskTypeMatchesArea(task.getWorkArea(), taskType)) return false;
            return !SyncPermissionPolicy.canSyncTask(session.getUserRole(), item.getAction(), task.getWorkArea(),
                    taskType, task.getCreatedByUid(),
                    session.getUserUid(), session.getBusinessRoles());
        }
        if (!session.isNdcSupervisor() && !session.isFieldSupervisor()) return false;
        if (session.isFieldSupervisor()) {
            if ("suppliers".equals(type)) return false;
            return true;
        }
        if ("batch_traceability".equals(type)
                || "master_traceability".equals(type) || "quality_batch".equals(type)) return true;
        if ("integrity_finding".equals(type)) {
            IntegrityFindingEntity finding = database.integrityFindingDao().getById(item.getEntityId());
            return item.getAction() != SyncEntity.SyncAction.UPDATE || finding == null
                    || session.getUserUid() == null || !session.getUserUid().equals(finding.getOwnerId());
        }
        return false;
    }

    private boolean processSyncItem(SyncEntity syncItem) {
        syncItem.setStatus(SyncEntity.SyncStatus.SYNCING);
        syncItem.setLastAttemptAt(System.currentTimeMillis());
        database.syncDao().update(syncItem);

        try {
            Log.d(TAG, "EntityType received: " + syncItem.getEntityType());
                switch (syncItem.getEntityType()) {
                case "block":
                case "blocks":
                    syncBlock(syncItem);
                    break;
                case "expense":
                case "expenses":
                    syncExpense(syncItem);
                    break;
                case "expense_record":
                    syncExpenseRecord(syncItem);
                    break;
                case "expense_withdraw":
                    syncWithdrawnExpenseRecord(syncItem);
                    break;
                case "expense_payment":
                    syncExpensePayment(syncItem);
                    break;
                case "revenue":
                case "revenues":
                    syncRevenue(syncItem);
                    break;
                case "task":
                case "tasks":
                    syncTask(syncItem);
                    break;
                case "photo":
                case "photos":
                    syncPhoto(syncItem);
                    break;
                case "users":
                    syncUser(syncItem);
                    break;
                case "assignment":
                case "assignments":
                    syncAssignment(syncItem);
                    break;
                case "suppliers":
                    syncSupplier(syncItem);
                    break;
                case "quality_batch":
                    syncQualityBatch(syncItem);
                    break;
                case "batch_traceability":
                    syncBatchTraceability(syncItem);
                    break;
                case "master_traceability":
                    syncMasterTraceability(syncItem);
                    break;
                case "certification":
                case "certifications":
                    syncCertification(syncItem);
                    break;
                    case "audit":
                    case "audits":
                        syncAudit(syncItem);
                        break;
                    case "organic_input":
                    case "organic_inputs":
                        syncOrganicInput(syncItem);
                        break;
                    case "organic_input_deletion_audits":
                        syncOrganicInputDeletionAudit(syncItem);
                        break;
                    case "warehouse_processing_picks":
                    case "warehouse_parts":
                    case "warehouse_locations":
                    case "warehouse_setup":
                    case "location_moves":
                    case "warehouse_batch_location":
                        syncWarehouseRecord(syncItem);
                        break;
                    case "plant_machines":
                    case "machine_downtimes":
                        syncMachineRecord(syncItem);
                        break;
                    case "stage_record":
                    case "processing_stage_records":
                        syncStageRecord(syncItem);
                        break;
                    case "attendance":
                        syncAttendance(syncItem);
                        break;
                    case "inspection":
                    case "inspections":
                        syncInspection(syncItem);
                        break;
                    case "verifications":
                    case "compliance_verifications":
                        syncVerification(syncItem);
                        break;
                    case "document":
                    case "documents":
                        syncDocument(syncItem);
                        break;
                    case "supplier_commitments":
                        syncSupplierCommitment(syncItem);
                        break;
                    case "supplier_inspections":
                        syncSupplierInspection(syncItem);
                        break;
                    case "supplier_disputes":
                        syncSupplierDispute(syncItem);
                        break;
                    case "finance_record":
                        syncFinanceRecord(syncItem);
                        break;
                    case "accounting_account":
                        syncAccountingAccount(syncItem);
                        break;
                    case "accounting_journal":
                        syncAccountingJournal(syncItem);
                        break;
                    case "integrity_finding":
                        syncIntegrityFinding(syncItem);
                        break;
                default:
                    Log.e(TAG, "Unknown entity type: " + syncItem.getEntityType());
                    throw new RuntimeException("Unknown entity type: " + syncItem.getEntityType());
            }

            // Mark as completed
            syncItem.setStatus(SyncEntity.SyncStatus.COMPLETED);
            syncItem.setErrorMessage(null);
            database.syncDao().update(syncItem);
            Log.d(TAG, "Successfully synced: " + syncItem.getEntityType() + ":" + syncItem.getEntityId());
            return true;

        } catch (Exception e) {
            boolean denied = isPermissionFailure(e);
            if (denied) {
                // Document identifiers only. Never log document contents or user details.
                Log.w(TAG, "PERMISSION_DENIED collection=" + syncCollection(syncItem)
                        + " document=" + syncDocumentId(syncItem) + " queue=" + syncItem.getId());
                if ("integrity_finding".equals(syncItem.getEntityType()) || "quality_batch".equals(syncItem.getEntityType()))
                    logWriteAuthDiagnosis(syncItem);
            } else {
                Log.e(TAG, "Failed to sync " + syncItem.getEntityType() + " queue item: " + syncItem.getId(), e);
            }

            syncItem.setStatus(SyncEntity.SyncStatus.FAILED);
            syncItem.setAttemptCount(syncItem.getAttemptCount() + 1);
            String reason = e.getMessage();
            if ("expense_record".equals(syncItem.getEntityType()) && hasReceiptReference(syncItem)) {
                String receiptCause = ExpenseReceiptFailures.classify(e);
                String expenseName = receiptExpenseName(syncItem);
                String explanation = ExpenseReceiptFailures.userMessage(receiptCause, expenseName);
                syncItem.setErrorMessage(ExpenseReceiptFailures.encode(receiptCause, explanation));
                Log.e(TAG, "Receipt sync failed cause=" + receiptCause + " queue=" + syncItem.getId(), e);
                database.syncDao().update(syncItem);
                return false;
            }
            com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role =
                    new com.afrinuts.farmos.utils.SessionManager(getApplicationContext()).getUserRole();
            syncItem.setErrorMessage(denied ? SyncPermissionPolicy.permissionError(role,
                    syncCollection(syncItem), syncDocumentId(syncItem))
                    : (reason == null || reason.trim().isEmpty() ? e.getClass().getSimpleName() : reason.trim()));
            database.syncDao().update(syncItem);
            return false;
        }
    }

    private void logWriteAuthDiagnosis(SyncEntity item) {
        com.google.firebase.auth.FirebaseUser user = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        com.afrinuts.farmos.utils.SessionManager session =
                new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        if (user == null) {
            Log.w(TAG, "Write denial: type=" + item.getEntityType() + " localRole=" + session.getUserRole()
                    + " localBusinessRoles=" + session.getBusinessRoles() + " farmId=" + item.getFarmId()
                    + " authMatchesSession=false serverProfile=unavailable");
            return;
        }
        try {
            com.google.firebase.firestore.DocumentSnapshot profile = Tasks.await(
                    FirebaseFirestore.getInstance().collection("users").document(user.getUid())
                            .get(com.google.firebase.firestore.Source.SERVER), 10, TimeUnit.SECONDS);
            Log.w(TAG, "Write denial: type=" + item.getEntityType() + " collection=" + syncCollection(item)
                    + " document=" + syncDocumentId(item) + " sessionMatchesAuth=" + user.getUid().equals(session.getUserUid())
                    + " localRole=" + session.getUserRole() + " localBusinessRoles=" + session.getBusinessRoles()
                    + " localFarmId=" + item.getFarmId() + " profileExists=" + profile.exists()
                    + " serverRole=" + profile.get("role") + " serverBusinessRoles=" + profile.get("businessRoles")
                    + " serverFarmId=" + profile.get("farmId") + " serverIsActive=" + profile.get("isActive"));
        } catch (Exception e) {
            Log.w(TAG, "Write denial: type=" + item.getEntityType() + " server profile unavailable ("
                    + e.getClass().getSimpleName() + ")");
        }
    }

    /** Read-only profile comparison used when parked permission failures exist on a shared device. */
    private void logCurrentSessionProfileDiagnosis(List<SyncEntity> items, String farmId) {
        com.google.firebase.auth.FirebaseUser user = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        com.afrinuts.farmos.utils.SessionManager session =
                new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
        if (user == null) {
            Log.w(TAG, "Queue profile diagnosis: authMatchesSession=false serverProfile=unavailable localRole="
                    + session.getUserRole() + " localBusinessRoles=" + session.getBusinessRoles() + " localFarmId=" + farmId);
            return;
        }
        int parked = 0;
        for (SyncEntity item : items) if (farmId.equals(item.getFarmId())
                && SyncPermissionPolicy.shouldDeferPermissionFailure(item.getStatus(), item.getErrorMessage())) parked++;
        try {
            com.google.firebase.firestore.DocumentSnapshot profile = Tasks.await(
                    FirebaseFirestore.getInstance().collection("users").document(user.getUid())
                            .get(com.google.firebase.firestore.Source.SERVER), 10, TimeUnit.SECONDS);
            Log.i(TAG, "Queue profile diagnosis: permissionFailedRows=" + parked
                    + " authMatchesSession=" + user.getUid().equals(session.getUserUid())
                    + " localRole=" + session.getUserRole() + " localBusinessRoles=" + session.getBusinessRoles()
                    + " localFarmId=" + farmId + " profileExists=" + profile.exists()
                    + " serverRole=" + profile.get("role") + " serverBusinessRoles=" + profile.get("businessRoles")
                    + " serverFarmId=" + profile.get("farmId") + " serverIsActive=" + profile.get("isActive"));
        } catch (Exception e) {
            Log.w(TAG, "Queue profile diagnosis: permissionFailedRows=" + parked
                    + " authMatchesSession=" + user.getUid().equals(session.getUserUid())
                    + " localRole=" + session.getUserRole() + " localBusinessRoles=" + session.getBusinessRoles()
                    + " localFarmId=" + farmId + " serverProfile=unavailable (" + e.getClass().getSimpleName() + ")");
        }
    }

    static boolean isPermissionFailure(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof FirebaseFirestoreException
                    && ((FirebaseFirestoreException) cause).getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                return true;
            if (cause instanceof com.google.firebase.storage.StorageException) {
                int code = ((com.google.firebase.storage.StorageException) cause).getErrorCode();
                if (code == com.google.firebase.storage.StorageException.ERROR_NOT_AUTHORIZED
                        || code == com.google.firebase.storage.StorageException.ERROR_NOT_AUTHENTICATED) return true;
            }
            if (cause == cause.getCause()) break;
        }
        return false;
    }

    private String syncCollection(SyncEntity item) {
        if ("warehouse_batch_location".equals(item.getEntityType()) || "quality_batch".equals(item.getEntityType())) {
            QualityBatchEntity batch = database.qualityBatchDao().getBatchById(item.getEntityId());
            return batch != null && batch.isKernel() ? "kernel_quality_batches" : "rcn_quality_batches";
        }
        switch (item.getEntityType()) {
            case "expense_record": return hasPendingExpenseAttachment(item) ? "expense_attachments" : "expense_records";
            case "expense_payment": return "expense_payments";
            case "tasks": return "tasks";
            case "task": return "tasks";
            case "assignment":
            case "assignments":
            case "task_assignments": return "task_assignments";
            case "finance_record": return "finance_records";
            case "accounting_account": return "accounts";
            case "accounting_journal": return "journal_entries";
            case "integrity_finding":
                return SyncCollectionNames.integrity();
            case "suppliers":
            case "batch_traceability":
            case "master_traceability":
            case "warehouse_parts":
            case "warehouse_locations":
            case "warehouse_setup":
            case "location_moves":
            case "warehouse_processing_picks":
            case "plant_machines":
            case "machine_downtimes":
                return item.getEntityType();
            default:
                return "unmapped:" + item.getEntityType();
        }
    }

    private boolean hasPendingExpenseAttachment(SyncEntity item) {
        try {
            ExpenseRecordEntity row = database.expenseRecordDao().get(Long.parseLong(item.getFarmId()), item.getEntityStringId());
            if (row == null || row.attachmentRefsJson == null) return false;
            for (com.google.gson.JsonElement value : jsonArray(row.attachmentRefsJson)) {
                if (value.isJsonObject()) {
                    com.google.gson.JsonObject ref = value.getAsJsonObject();
                    if (ref.has("localPath") || !ref.has("uploadedAt")) return true;
                }
            }
        } catch (Exception ignored) { }
        return false;
    }

    private String syncDocumentId(SyncEntity item) {
        return item.getEntityStringId() != null ? item.getEntityStringId() : String.valueOf(item.getEntityId());
    }

    private void syncDocument(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncDocument called: ID=" + syncItem.getEntityStringId() + " action=" + syncItem.getAction());

        String documentId = syncItem.getEntityStringId();

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                DocumentEntity document = database.documentDao().getDocumentById(documentId);
                if (document == null) {
                    Log.e(TAG, "Document not found in local DB: " + documentId);
                    throw new IllegalStateException("Local record not found");
                }
                firebaseManager.saveDocument(document, farmId);
                Log.d(TAG, "Document saved to Firestore: " + document.getDocumentId());
                break;

            case DELETE:
                Log.d(TAG, "Deleting document from Firestore: ID=" + documentId);
                try {
                    firebaseManager.deleteDocument(farmId, documentId);
                    Log.d(TAG, "Document deleted from Firestore: ID=" + documentId);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to delete document from Firestore", e);
                    throw e;
                }
                break;
        }
    }

    private void syncVerification(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncVerification called: ID=" + syncItem.getEntityStringId() + " action=" + syncItem.getAction());

        String verificationId = syncItem.getEntityStringId();

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                VerificationEntity verification = database.verificationDao()
                        .getVerificationById(verificationId);
                if (verification == null) {
                    Log.e(TAG, "Verification not found in local DB: " + verificationId);
                    throw new IllegalStateException("Local record not found");
                }
                firebaseManager.saveVerification(verification, farmId);
                Log.d(TAG, "Verification saved to Firestore: " + verification.getVerificationId());
                break;

            case DELETE:
                Log.d(TAG, "Deleting verification from Firestore: ID=" + verificationId);
                try {
                    firebaseManager.deleteVerification(farmId, verificationId);
                    Log.d(TAG, "Verification deleted from Firestore: ID=" + verificationId);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to delete verification from Firestore", e);
                    throw e;
                }
                break;
        }
    }

    private void syncInspection(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncInspection called: ID=" + syncItem.getEntityStringId() + " action=" + syncItem.getAction());

        String inspectionId = syncItem.getEntityStringId();

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                InspectionEntity inspection = database.inspectionDao().getInspectionById(inspectionId);
                if (inspection == null) {
                    Log.e(TAG, "Inspection not found in local DB: " + inspectionId);
                    throw new IllegalStateException("Local record not found");
                }
                firebaseManager.saveInspection(inspection, farmId);
                Log.d(TAG, "Inspection saved to Firestore: " + inspection.getInspectionId());
                break;

            case DELETE:
                Log.d(TAG, "Deleting inspection from Firestore: ID=" + inspectionId);
                try {
                    firebaseManager.deleteInspection(farmId, inspectionId);
                    Log.d(TAG, "Inspection deleted from Firestore: ID=" + inspectionId);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to delete inspection from Firestore", e);
                    throw e;
                }
                break;
        }
    }

    // Add audit sync method
    private void syncAudit(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncAudit called: ID=" + syncItem.getEntityStringId() + " action=" + syncItem.getAction());

        String auditId = syncItem.getEntityStringId();

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                AuditEntity audit = database.auditDao().getAuditById(auditId);
                if (audit == null) {
                    Log.e(TAG, "Audit not found in local DB: " + auditId);
                    throw new IllegalStateException("Local record not found");
                }
                firebaseManager.saveAudit(audit, farmId);
                Log.d(TAG, "Audit saved to Firestore: " + audit.getAuditId());
                break;

            case DELETE:
                Log.d(TAG, "Deleting audit from Firestore: ID=" + auditId);
                try {
                    firebaseManager.deleteAudit(farmId, auditId);
                    Log.d(TAG, "Audit deleted from Firestore: ID=" + auditId);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to delete audit from Firestore", e);
                    throw e;
                }
                break;
        }
    }

    private void syncOrganicInput(SyncEntity syncItem) throws Exception {
        String inputId = syncItem.getEntityStringId();
        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                OrganicInputEntity input = database.organicInputDao().getInputById(inputId);
                if (input == null) throw new IllegalStateException("Local record not found");
                firebaseManager.saveOrganicInput(input, farmId);
                break;
            case DELETE:
                firebaseManager.deleteOrganicInput(farmId, inputId);
                break;
        }
    }

    private void syncOrganicInputDeletionAudit(SyncEntity syncItem) throws Exception {
        OrganicInputDeletionAudit audit = OrganicInputDeletionAuditStore.read(
                getApplicationContext(), syncItem.getEntityStringId());
        firebaseManager.saveOrganicInputDeletionAudit(audit, syncItem.getFarmId());
    }

    private void syncMachineRecord(SyncEntity item) throws Exception {
        String id=item.getEntityStringId();
        com.google.firebase.firestore.DocumentReference ref=FirebaseFirestore.getInstance()
                .collection("farms").document(item.getFarmId()).collection(item.getEntityType()).document(id);
        if("plant_machines".equals(item.getEntityType())){
            com.afrinuts.farmos.data.local.entity.PlantMachineEntity machine=database.plantMachineDao().machine(id);
            if(machine==null)throw new IllegalStateException("Machine missing");
            Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
                DocumentSnapshot old=tx.get(ref);
                Long updated=old.exists()?old.getLong("updatedAt"):null;
                if(!old.exists() || updated==null || updated<machine.updatedAt)tx.set(ref,machine);
                else if(updated>machine.updatedAt)throw new IllegalStateException("Machine changed on another device");
                return null;
            }));
        }else{
            com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity record=database.plantMachineDao().downtime(id);
            if(record==null)throw new IllegalStateException("Downtime missing");
            Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
                DocumentSnapshot old=tx.get(ref);
                Long revision=old.exists()?old.getLong("revision"):null;
                if(old.exists() && revision!=null && revision>=record.revision && !java.util.Objects.equals(old.getLong("updatedAt"),record.updatedAt))
                    throw new IllegalStateException("Downtime changed on another device");
                if(!old.exists() || revision==null || revision<record.revision){
                    if(old.exists() && (revision==null || old.getLong("updatedAt")==null
                        || !com.afrinuts.farmos.data.repository.MachineStore.containsRevision(record,revision,old.getLong("updatedAt"))))
                        throw new IllegalStateException("Downtime changed on another device");
                    tx.set(ref,record);
                }
                return null;
            }));
        }
    }

    private void syncWarehouseRecord(SyncEntity item) throws Exception {
        String id=item.getEntityStringId(), farm=item.getFarmId();
        com.google.firebase.firestore.FirebaseFirestore fs=FirebaseFirestore.getInstance();
        com.google.firebase.firestore.DocumentReference base=fs.collection("farms").document(farm);
        switch(item.getEntityType()){
            case "warehouse_setup": {
                com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity audit=null;
                for(com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity m:database.warehouseDao().moves(Long.parseLong(farm)))
                    if(id.equals(m.getId())){audit=m;break;}
                if(audit==null||audit.getReason()==null)throw new IllegalStateException("Warehouse setup audit missing");
                final com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity saved=audit;
                if(saved.getReason().startsWith("Warehouse setup · Delete bay")){
                    java.util.List<String> codes=new java.util.ArrayList<>();
                    for(String line:saved.getReason().split("\n"))if(line.startsWith("Codes: "))codes.add(line.substring(7));
                    if(codes.isEmpty()||codes.size()>499)throw new IllegalStateException("Invalid bay deletion");
                    java.util.Set<String> targets=com.afrinuts.farmos.data.warehouse.WarehouseBaySafety.remoteTargets(base,codes);
                    if(!targets.isEmpty())throw new IllegalStateException("Bay has an open task or part: "+targets.iterator().next());
                    com.google.firebase.firestore.DocumentReference auditRef=base.collection("location_moves").document(id);
                    Tasks.await(fs.runTransaction(tx->{
                        if(tx.get(auditRef).exists())return null;
                        java.util.List<com.google.firebase.firestore.DocumentReference> refs=new java.util.ArrayList<>();
                        for(String code:codes){
                            com.google.firebase.firestore.DocumentReference ref=base.collection("warehouse_locations").document(code);
                            com.google.firebase.firestore.DocumentSnapshot snap=tx.get(ref);
                            if(!snap.exists()||snap.get("currentBatchId")!=null)throw new IllegalStateException("Location changed: "+code);
                            refs.add(ref);
                        }
                        for(com.google.firebase.firestore.DocumentReference ref:refs)tx.delete(ref);
                        java.util.Map<String,Object> fields=new java.util.HashMap<>();
                        fields.put("batchId",0);fields.put("fromCode",null);fields.put("toCode",saved.getToCode());
                        fields.put("reason",saved.getReason());fields.put("movedBy",saved.getMovedBy());
                        fields.put("shift",saved.getShift());fields.put("movedAt",saved.getMovedAt());
                        tx.set(auditRef,fields);return null;
                    }));
                    database.warehouseDao().markMoveSynced(id);
                    break;
                }
                if(saved.getReason().startsWith("Warehouse setup · Delete location")){
                    String code=saved.getToCode();
                    com.google.firebase.firestore.DocumentReference ref=base.collection("warehouse_locations").document(code);
                    com.google.firebase.firestore.DocumentReference auditRef=base.collection("location_moves").document(id);
                    Tasks.await(fs.runTransaction(tx->{
                        if(tx.get(auditRef).exists())return null;
                        com.google.firebase.firestore.DocumentSnapshot snapshot=tx.get(ref);
                        if(!snapshot.exists()||snapshot.get("currentBatchId")!=null)
                            throw new IllegalStateException("Location is no longer empty");
                        tx.delete(ref);
                        java.util.Map<String,Object> fields=new java.util.HashMap<>();
                        fields.put("batchId",0);fields.put("fromCode",code);fields.put("toCode",code);
                        fields.put("reason",saved.getReason());fields.put("movedBy",saved.getMovedBy());
                        fields.put("shift",saved.getShift());fields.put("movedAt",saved.getMovedAt());
                        tx.set(auditRef,fields);return null;
                    }));
                    database.warehouseDao().markMoveSynced(id);
                    break;
                }
                if(saved.getReason().startsWith("Warehouse setup · Set status")){
                    String code=saved.getToCode();
                    com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity bin=database.warehouseDao().location(code);
                    if(bin==null)throw new IllegalStateException("Location missing");
                    com.google.firebase.firestore.DocumentReference ref=base.collection("warehouse_locations").document(code);
                    com.google.firebase.firestore.DocumentReference auditRef=base.collection("location_moves").document(id);
                    Tasks.await(fs.runTransaction(tx->{
                        if(tx.get(auditRef).exists())return null;
                        com.google.firebase.firestore.DocumentSnapshot snapshot=tx.get(ref);
                        if(!snapshot.exists()||snapshot.get("currentBatchId")!=null)
                            throw new IllegalStateException("Location is no longer empty");
                        tx.update(ref,"status",bin.getStatus(),"updatedAt",saved.getMovedAt());
                        java.util.Map<String,Object> fields=new java.util.HashMap<>();
                        fields.put("batchId",0);fields.put("fromCode",code);fields.put("toCode",code);
                        fields.put("reason",saved.getReason());fields.put("movedBy",saved.getMovedBy());
                        fields.put("shift",saved.getShift());fields.put("movedAt",saved.getMovedAt());
                        tx.set(auditRef,fields);return null;
                    }));
                    database.warehouseDao().markMoveSynced(id);
                    database.warehouseDao().markLocationSynced(code);
                    break;
                }
                if(saved.getReason().startsWith("Warehouse setup · Change programme")){
                    java.util.List<String> codes=new java.util.ArrayList<>();
                    for(String line:saved.getReason().split("\n"))if(line.startsWith("Codes: "))codes.add(line.substring(7));
                    if(codes.isEmpty()||codes.size()>499)throw new IllegalStateException("Invalid bay change");
                    com.google.firebase.firestore.DocumentReference auditRef=base.collection("location_moves").document(id);
                    Tasks.await(fs.runTransaction(tx->{
                        if(tx.get(auditRef).exists())return null;
                        java.util.List<com.google.firebase.firestore.DocumentReference> refs=new java.util.ArrayList<>();
                        String programme=null;
                        for(String code:codes){
                            com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity bin=database.warehouseDao().location(code);
                            if(bin==null)throw new IllegalStateException("Bay location missing");
                            programme=bin.getProgrammeRestriction();
                            com.google.firebase.firestore.DocumentReference ref=base.collection("warehouse_locations").document(code);
                            com.google.firebase.firestore.DocumentSnapshot snapshot=tx.get(ref);
                            if(!snapshot.exists()||snapshot.get("currentBatchId")!=null)throw new IllegalStateException("Bay is no longer empty");
                            refs.add(ref);
                        }
                        for(com.google.firebase.firestore.DocumentReference ref:refs)
                            tx.update(ref,"programmeRestriction",programme,"updatedAt",saved.getMovedAt());
                        java.util.Map<String,Object> fields=new java.util.HashMap<>();
                        fields.put("batchId",0);fields.put("fromCode",null);fields.put("toCode",saved.getToCode());
                        fields.put("reason",saved.getReason());fields.put("movedBy",saved.getMovedBy());
                        fields.put("shift",saved.getShift());fields.put("movedAt",saved.getMovedAt());
                        tx.set(auditRef,fields);return null;
                    }));
                    database.warehouseDao().markMoveSynced(id);
                    for(String code:codes)database.warehouseDao().markLocationSynced(code);
                    break;
                }
                if(saved.getReason().startsWith("Warehouse setup · Edit location")){
                    String oldCode=saved.getFromCode(),newCode=saved.getToCode();
                    com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity bin=database.warehouseDao().location(newCode);
                    if(bin==null)throw new IllegalStateException("Edited location missing");
                    com.google.firebase.firestore.DocumentReference oldRef=base.collection("warehouse_locations").document(oldCode);
                    com.google.firebase.firestore.DocumentReference newRef=base.collection("warehouse_locations").document(newCode);
                    com.google.firebase.firestore.DocumentReference auditRef=base.collection("location_moves").document(id);
                    Tasks.await(fs.runTransaction(tx->{
                        if(tx.get(auditRef).exists())return null;
                        com.google.firebase.firestore.DocumentSnapshot previous=tx.get(oldRef);
                        boolean rename=!oldCode.equals(newCode);
                        if(rename){
                            if(!previous.exists()||previous.get("currentBatchId")!=null||tx.get(newRef).exists())
                                throw new IllegalStateException("Location changed or destination already exists");
                            java.util.Map<String,Object> fields=new java.util.HashMap<>();
                            fields.put("code",newCode);fields.put("zone",bin.getZone());fields.put("bay",bin.getBay());
                            fields.put("rack",bin.getRack());fields.put("level",bin.getLevel());fields.put("capacityKg",bin.getCapacityKg());
                            fields.put("programmeRestriction",bin.getProgrammeRestriction());fields.put("status",previous.get("status"));
                            fields.put("currentBatchId",null);fields.put("updatedAt",saved.getMovedAt());
                            tx.set(newRef,fields);tx.delete(oldRef);
                        }else{
                            if(!previous.exists())throw new IllegalStateException("Location missing");
                            tx.update(oldRef,"capacityKg",bin.getCapacityKg(),"updatedAt",saved.getMovedAt());
                        }
                        java.util.Map<String,Object> fields=new java.util.HashMap<>();
                        fields.put("batchId",0);fields.put("fromCode",oldCode);fields.put("toCode",newCode);
                        fields.put("reason",saved.getReason());fields.put("movedBy",saved.getMovedBy());
                        fields.put("shift",saved.getShift());fields.put("movedAt",saved.getMovedAt());
                        tx.set(auditRef,fields);return null;
                    }));
                    database.warehouseDao().markMoveSynced(id);
                    database.warehouseDao().markLocationSynced(newCode);
                    break;
                }
                java.util.List<String> codes=new java.util.ArrayList<>();
                for(String line:saved.getReason().split("\n"))if(line.startsWith("Codes: "))codes.add(line.substring(7));
                if(codes.isEmpty()||codes.size()>499)throw new IllegalStateException("Invalid warehouse setup");
                com.google.firebase.firestore.DocumentReference auditRef=base.collection("location_moves").document(id);
                Tasks.await(fs.runTransaction(tx->{
                    if(tx.get(auditRef).exists())return null;
                    java.util.List<com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity> bins=new java.util.ArrayList<>();
                    for(String code:codes){
                        com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity bin=database.warehouseDao().location(code);
                        if(bin==null||tx.get(base.collection("warehouse_locations").document(code)).exists())
                            throw new IllegalStateException("Warehouse code already exists: "+code);
                        bins.add(bin);
                    }
                    for(com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity bin:bins){
                        java.util.Map<String,Object> fields=new java.util.HashMap<>();
                        fields.put("code",bin.getCode());fields.put("zone",bin.getZone());fields.put("bay",bin.getBay());
                        fields.put("rack",bin.getRack());fields.put("level",bin.getLevel());fields.put("capacityKg",bin.getCapacityKg());
                        fields.put("programmeRestriction",bin.getProgrammeRestriction());fields.put("status","HELD".equals(bin.getZone())?"held":"available");
                        fields.put("currentBatchId",null);fields.put("updatedAt",saved.getMovedAt());
                        tx.set(base.collection("warehouse_locations").document(bin.getCode()),fields);
                    }
                    java.util.Map<String,Object> fields=new java.util.HashMap<>();
                    fields.put("batchId",0);fields.put("fromCode",null);fields.put("toCode",saved.getToCode());
                    fields.put("reason",saved.getReason());fields.put("movedBy",saved.getMovedBy());
                    fields.put("shift",saved.getShift());fields.put("movedAt",saved.getMovedAt());
                    tx.set(auditRef,fields);return null;
                }));
                database.warehouseDao().markMoveSynced(id);
                for(String code:codes){
                    com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity bin=database.warehouseDao().location(code);
                    if(bin!=null&&bin.getUpdatedAt()==saved.getMovedAt()&&bin.getCurrentBatchId()==null)
                        database.warehouseDao().markLocationSynced(code);
                }
                break;
            }
            case "warehouse_processing_picks": {
                com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity p=database.processingPickDao().get(id);
                if(p==null)throw new IllegalStateException("Processing pick missing");
                com.google.firebase.firestore.DocumentReference ref=base.collection("warehouse_processing_picks").document(id);
                // A device may have confirmed a locally queued pick before its first upload.
                // Publish the original pending order first; rules reserve creation for its requester.
                if("CONFIRMED".equals(p.status)){
                    com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity initial=
                        new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(p),
                            com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity.class);
                    initial.status="PENDING";initial.confirmedAt=0;initial.confirmedBy=null;
                    initial.confirmedById=null;initial.confirmedShift=null;initial.updatedAt=initial.createdAt;
                    Tasks.await(fs.runTransaction(tx->{if(!tx.get(ref).exists())tx.set(ref,initial);return null;}));
                }
                Tasks.await(fs.runTransaction(tx->{
                    com.google.firebase.firestore.DocumentSnapshot old=tx.get(ref);
                    Number stamp=old.getLong("updatedAt");
                    if(stamp==null||stamp.longValue()<p.updatedAt)tx.set(ref,p);
                    return null;
                }));
                break;
            }
            case "warehouse_parts": {
                if(item.getAction()==SyncEntity.SyncAction.DELETE){
                    Tasks.await(base.collection("warehouse_parts").document(id).delete());break;
                }
                com.afrinuts.farmos.data.local.entity.WarehousePartEntity part=null;
                for(com.afrinuts.farmos.data.local.entity.WarehousePartEntity p:database.warehouseDao().parts(Long.parseLong(farm)))
                    if(p.id.equals(id)){part=p;break;}
                if(part==null){
                    // A newer local plan removed this queued part.
                    Tasks.await(base.collection("warehouse_parts").document(id).delete());
                    break;
                }
                Tasks.await(base.collection("warehouse_parts").document(id).set(part));
                break;
            }
            case "warehouse_locations": {
                com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity l=database.warehouseDao().location(id);
                if(l==null)throw new IllegalStateException("Warehouse location missing");
                java.util.Map<String,Object> fields=new java.util.HashMap<>();
                fields.put("currentBatchId",l.getCurrentBatchId());fields.put("status",l.getStatus());fields.put("updatedAt",l.getUpdatedAt());
                Tasks.await(base.collection("warehouse_locations").document(id).update(fields));
                database.warehouseDao().markLocationSynced(id);
                break;
            }
            case "location_moves": {
                com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity move=null;
                for(com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity m:database.warehouseDao().moves(Long.parseLong(farm)))
                    if(m.getId().equals(id)){move=m;break;}
                if(move==null)throw new IllegalStateException("Warehouse movement missing");
                com.google.firebase.firestore.DocumentReference ref=base.collection("location_moves").document(id);
                final com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity saved=move;
                java.util.Map<String,Object> fields=new java.util.HashMap<>();
                fields.put("batchId",saved.getBatchId()); fields.put("fromCode",saved.getFromCode());
                fields.put("toCode",saved.getToCode()); fields.put("reason",saved.getReason());
                fields.put("movedBy",saved.getMovedBy()); fields.put("shift",saved.getShift());
                fields.put("movedAt",saved.getMovedAt());
                Tasks.await(fs.runTransaction(tx->{if(!tx.get(ref).exists())tx.set(ref,fields);return null;}));
                database.warehouseDao().markMoveSynced(id);
                break;
            }
            case "warehouse_batch_location": {
                QualityBatchEntity b=database.qualityBatchDao().getBatchById(Long.parseLong(id));
                if(b==null)throw new IllegalStateException("Batch missing");
                String collection=b.isKernel()?"kernel_quality_batches":"rcn_quality_batches";
                Tasks.await(base.collection(collection).document(id).update("locationCode",b.getLocationCode()));
                break;
            }
        }
    }

    private void syncStageRecord(SyncEntity syncItem) throws Exception {
        String id = syncItem.getEntityStringId();
        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                com.afrinuts.farmos.data.local.entity.StageRecordEntity record = database.stageRecordDao().getById(id);
                if (record == null) throw new IllegalStateException("Local stage record not found");
                firebaseManager.saveStageRecord(record, farmId);
                break;
            case DELETE:
                firebaseManager.deleteStageRecord(farmId, id);
                break;
        }
    }

    private void syncAttendance(SyncEntity syncItem) throws Exception {
        String attendanceId = syncItem.getEntityStringId();
        if (syncItem.getAction() == SyncEntity.SyncAction.DELETE) {
            throw new IllegalStateException("Attendance records are retained for audit; deletion is not supported");
        }
        AttendanceEntity attendance = database.attendanceDao().getById(attendanceId);
        if (attendance == null) throw new IllegalStateException("Attendance record not found in local DB");
        firebaseManager.saveAttendance(attendance, farmId);
    }

    private void syncCertification(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncCertification called: ID=" + syncItem.getEntityStringId() + " action=" + syncItem.getAction());

        // ✅ Use the string ID directly
        String certificationId = syncItem.getEntityStringId();

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                CertificationEntity certification = database.certificationDao()
                        .getCertificationById(certificationId);
                if (certification == null) {
                    Log.e(TAG, "Certification not found in local DB: " + certificationId);
                    // Try to get by numeric ID as fallback
                    certification = database.certificationDao()
                            .getCertificationById(String.valueOf(syncItem.getEntityId()));
                    if (certification == null) {
                        Log.e(TAG, "Certification not found by numeric ID either: " + syncItem.getEntityId());
                        throw new IllegalStateException("Local record not found");
                    }
                }
                firebaseManager.saveCertification(certification, farmId);
                Log.d(TAG, "Certification saved to Firestore: " + certification.getCertificationId());
                break;

            case DELETE:
                Log.d(TAG, "Deleting certification from Firestore: ID=" + certificationId);
                try {
                    firebaseManager.deleteCertification(farmId, certificationId);
                    Log.d(TAG, "Certification deleted from Firestore: ID=" + certificationId);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to delete certification from Firestore", e);
                    throw e;
                }
                break;
        }
    }
    private void syncBatchTraceability(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncBatchTraceability called: ID=" + syncItem.getEntityId() +
                " action=" + syncItem.getAction());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                BatchTraceabilityEntity traceability = database.batchTraceabilityDao()
                        .getById(syncItem.getEntityId());
                if (traceability == null) {
                    Log.e(TAG, "Traceability not found in local DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }
                if (new com.afrinuts.farmos.utils.SessionManager(getApplicationContext()).getUserRole() == UserEntity.UserRole.QC_OFFICER) {
                    if (syncItem.getAction() != SyncEntity.SyncAction.CREATE) throw new SecurityException("Trace creation only");
                    firebaseManager.createQcTrace(traceability, farmId);
                } else {
                    firebaseManager.saveBatchTraceability(traceability, farmId);
                }
                Log.d(TAG, "Traceability saved to Firestore: " + traceability.getBatchNumber());
                break;

            case DELETE:
                Log.d(TAG, "Deleting traceability from Firestore: ID=" + syncItem.getEntityId());
                try {
                    firebaseManager.deleteBatchTraceability(farmId, syncItem.getEntityId());
                    Log.d(TAG, "Traceability deleted from Firestore: " + syncItem.getEntityId());
                } catch (Exception e) {
                    Log.e(TAG, "Failed to delete traceability from Firestore", e);
                    throw e;
                }
                break;
        }
    }

    private void syncMasterTraceability(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncMasterTraceability called: ID=" + syncItem.getEntityId() +
                " action=" + syncItem.getAction());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                MasterBatchTraceabilityEntity master = database.masterTraceabilityDao()
                        .getById(syncItem.getEntityId());
                if (master == null) {
                    Log.e(TAG, "Master traceability not found in local DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }
                firebaseManager.saveMasterTraceability(master, farmId);
                Log.d(TAG, "Master traceability saved to Firestore: " + master.getMasterBatchNumber());
                break;

            case DELETE:
                Log.d(TAG, "Deleting master traceability from Firestore: ID=" + syncItem.getEntityId());
                try {
                    firebaseManager.deleteMasterTraceability(farmId, syncItem.getEntityId());
                    Log.d(TAG, "Master traceability deleted from Firestore: " + syncItem.getEntityId());
                } catch (Exception e) {
                    Log.e(TAG, "Failed to delete master traceability from Firestore", e);
                    throw e;
                }
                break;
        }
    }

    private void syncAssignment(SyncEntity syncItem) throws Exception {
        TaskAssignmentHistoryEntity assignment = database.taskAssignmentDao().getAssignmentById(syncItem.getEntityId());
        if (assignment == null) {
            Log.e(TAG, "Assignment not found in local DB: " + syncItem.getEntityId());
            throw new IllegalStateException("Local record not found");
        }

        Log.d(TAG, "Syncing assignment ID: " + syncItem.getEntityId() +
                " action: " + syncItem.getAction() +
                " taskId: " + assignment.getTaskId());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                firebaseManager.saveTaskAssignment(assignment, farmId);
                Log.d(TAG, "Assignment saved to Firestore: " + assignment.getId());
                break;
            case DELETE:
                // Delete from Firestore
                firebaseManager.deleteAssignment(farmId, assignment.getId());
                Log.d(TAG, "Assignment deleted from Firestore: " + assignment.getId());
                break;
        }
    }

    private void syncUser(SyncEntity syncItem) throws Exception {
        UserEntity user = database.userDao().getUserById(syncItem.getEntityId());
        if (user == null) {
            Log.e(TAG, "User not found in local DB: " + syncItem.getEntityId());
            throw new IllegalStateException("Local record not found");
        }

        Log.d(TAG, "Syncing user ID: " + syncItem.getEntityId());

        CountDownLatch latch = new CountDownLatch(1);
        final boolean[] success = {false};
        final String[] errorMessage = {null};

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:

                firebaseManager.saveUser(user, farmId);

                success[0] = true;
                latch.countDown();

                break;

            case DELETE:
                Log.d(TAG, "User delete not implemented yet");
                success[0] = true;
                latch.countDown();
                break;
        }

        // WAIT for Firebase
        if (!latch.await(60, TimeUnit.SECONDS)) {
            throw new RuntimeException("User sync timeout");
        }

        if (!success[0]) {
            throw new RuntimeException("User sync failed: " +
                    (errorMessage[0] != null ? errorMessage[0] : "Unknown error"));
        }
    }

    private void syncBlock(SyncEntity syncItem) throws Exception {
        BlockEntity block = database.blockDao().getBlockById(syncItem.getEntityId());
        if (block == null) {
            Log.e(TAG, "Block not found in local DB: " + syncItem.getEntityId());
            throw new IllegalStateException("Local record not found");
        }

        Log.d(TAG, "Syncing block: " + block.getBlockName() + " action: " + syncItem.getAction());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                try {
                    Tasks.await(firebaseManager.saveBlockMap(
                            EntityMapper.blockToMap(block), String.valueOf(farmId), block.getId()));
                    Log.d(TAG, "Block saved to Firestore: " + block.getBlockName());
                } catch (Exception e) {
                    Log.e(TAG, "Firestore saveBlock failed", e);
                    throw e;
                }
                break;
            case DELETE:
                try {
                    firebaseManager.deleteBlock(farmId, block.getId());
                    Log.d(TAG, "Block deleted from Firestore: " + block.getBlockName());
                } catch (Exception e) {
                    Log.e(TAG, "Firestore deleteBlock failed", e);
                    throw e;
                }
                break;
        }
    }

    private void syncExpense(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncExpense called: ID=" + syncItem.getEntityId() + " action=" + syncItem.getAction());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                ExpenseEntity expense = database.expenseDao().getExpenseById(syncItem.getEntityId());
                if (expense == null) {
                    Log.e(TAG, "Expense not found in local DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }
                Log.d(TAG, "Syncing expense: " + expense.getId() + " amount: " + expense.getAmount());
                firebaseManager.saveExpense(expense, farmId);
                Log.d(TAG, "Expense saved to Firestore: " + expense.getId());
                break;

            case DELETE:
                Log.d(TAG, "Deleting expense from Firestore: ID=" + syncItem.getEntityId());
                firebaseManager.deleteExpense(farmId, syncItem.getEntityId());
                Log.d(TAG, "Expense deleted from Firestore: " + syncItem.getEntityId());
                break;
        }
    }

    private void syncExpenseRecord(SyncEntity item) throws Exception {
        long farm=Long.parseLong(item.getFarmId());
        ExpenseRecordEntity e=database.expenseRecordDao().get(farm,item.getEntityStringId());
        if(e==null)throw new IllegalStateException("Expense record not found locally");
        if(item.getAction()==SyncEntity.SyncAction.DELETE)throw new SecurityException("Expense records cannot be deleted; reverse them instead.");
        if("DISCARDED".equals(e.state)){syncDiscardedExpenseRecord(item,e,farm);return;}
        com.google.gson.JsonObject p=new com.google.gson.JsonObject();
        p.addProperty("id",e.id);p.addProperty("reference",e.reference.isEmpty()?null:e.reference);p.addProperty("farmId",e.farmId);
        p.addProperty("categoryKey",e.categoryKey);p.addProperty("accountCode",e.accountCode);p.addProperty("supplierId",e.supplierId.isEmpty()?null:e.supplierId);p.addProperty("payeeName",e.payeeName);
        p.addProperty("amountHt",e.amountHt);p.addProperty("vatAmount",e.vatAmount);p.addProperty("amountTtc",e.amountTtc);p.addProperty("currency",e.currency);p.addProperty("originalAmount",e.originalAmount);p.addProperty("exchangeRate",e.exchangeRateMicros);
        p.addProperty("incurredDate",e.incurredDate);p.addProperty("dueDate",e.dueDate);p.addProperty("description",e.description);com.google.gson.JsonArray refs=uploadExpenseAttachments(farm,e);p.addProperty("noReceiptDeclared",e.noReceiptDeclared);
        p.addProperty("allocationKind",e.allocationKind);p.addProperty("allocationLotRef",e.allocationLotRef.isEmpty()?null:e.allocationLotRef);p.addProperty("allocationBlockId",e.allocationBlockId.isEmpty()?null:e.allocationBlockId);p.addProperty("allocationProgramme",e.allocationProgramme.isEmpty()?null:e.allocationProgramme);p.add("allocationSplits",jsonArray(e.allocationSplitsJson));
        p.addProperty("state",e.state);p.addProperty("recorderUid",e.recorderUid);p.addProperty("recorderCapacity",e.recorderCapacity);p.addProperty("submittedAt",e.submittedAt);p.add("approvals",jsonArray(e.approvalsJson));p.addProperty("autoApproved",e.autoApproved);p.addProperty("autoApprovalRuleVersion",e.autoApprovalRuleVersion);p.addProperty("autoReviewReviewedAt",e.autoReviewReviewedAt);p.addProperty("autoReviewReviewedBy",e.autoReviewReviewedBy);
        p.addProperty("payOnApproval",e.payOnApproval);p.addProperty("paymentMethod",e.paymentMethod);p.addProperty("paymentReference",e.paymentReference);p.addProperty("paymentValueDate",e.paymentValueDate);p.addProperty("capitalTreatment",e.capitalTreatment);
        p.addProperty("rejectionReason",e.rejectionReason);p.addProperty("returnNote",e.returnNote);p.addProperty("journalEntryId",e.journalEntryId);p.addProperty("reversalOfId",e.reversalOfId);p.addProperty("reversedById",e.reversedById);p.addProperty("correctionOfId",e.correctionOfId);p.add("history",jsonArray(e.historyJson));p.addProperty("reversalReason",e.reversalReason);p.addProperty("reversedByUid",e.reversedByUid);p.addProperty("reversedAt",e.reversedAt);p.addProperty("simulation",e.simulation);
        p.addProperty("recurringTemplateId",e.recurringTemplateId.isEmpty()?null:e.recurringTemplateId);p.addProperty("capitalAssetId",e.capitalAssetId.isEmpty()?null:e.capitalAssetId);p.addProperty("createdAt",e.createdAt);p.addProperty("updatedAt",e.updatedAt);
        p.add("attachmentRefs",expenseAttachmentRefsForServer(refs));
        // Persist the stable path locally before Firestore or Storage can be attempted.
        e.attachmentRefsJson=refs.toString();database.expenseRecordDao().save(e);
        com.google.firebase.firestore.DocumentReference recordRef=FirebaseFirestore.getInstance().collection(COLLECTION_FARMS).document(item.getFarmId()).collection("expense_records").document(e.id);
        boolean matchingRemote=false;
        try{com.google.firebase.firestore.DocumentSnapshot remote=com.google.android.gms.tasks.Tasks.await(recordRef.get(),30,TimeUnit.SECONDS);if(remote.exists()){
            if(!e.recorderUid.equals(remote.getString("recorderUid")))throw new SecurityException("Existing expense id belongs to another recorder; refusing to overwrite it.");
            ExpenseRecordEntity serverRecord=com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper.record(remote,farm);
            if(ExpenseRecordReconciler.serverAdvanced(e,serverRecord)){
                ExpenseRecordEntity adopted=ExpenseRecordReconciler.adopt(e,serverRecord);database.expenseRecordDao().save(adopted);
                for(SyncEntity queued:database.syncDao().getByStringEntity("expense_record",e.id)){if(queued.getStatus()!=SyncEntity.SyncStatus.COMPLETED){queued.setStatus(SyncEntity.SyncStatus.COMPLETED);queued.setErrorMessage(null);database.syncDao().update(queued);}}
                Log.i(TAG,"Adopted advanced server expense state="+serverRecord.state+" and closed stale sync rows id="+e.id);return;
            }
            String mismatch=remoteExpenseContentMismatch(remote,p);
            matchingRemote=mismatch.isEmpty();
            if(!matchingRemote)Log.w(TAG,"Submitted expense receipt retry blocked by content field="+mismatch+" expenseId="+e.id);
            if(!matchingRemote&&"SUBMITTED".equals(remote.getString("state")))throw new SecurityException("Submitted expense content changed locally; recorder update was not sent.");
            if("SUBMITTED".equals(remote.getString("state"))){
                // Submitted records only accept this receipt-only patch. Never write the
                // full local document over a submitted server record.
                if(writeSubmittedReceiptPatch(recordRef,e,refs))return;
                matchingRemote=true;
            }
        }}
        catch(Exception readFailure){Throwable cause=readFailure.getCause();if(!(cause instanceof com.google.firebase.firestore.FirebaseFirestoreException)||((com.google.firebase.firestore.FirebaseFirestoreException)cause).getCode()!=com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED)throw readFailure;}
        if(!matchingRemote)com.google.android.gms.tasks.Tasks.await(recordRef.set(firestoreMap(p),SetOptions.merge()),30,TimeUnit.SECONDS);
        if(item.getAction()==SyncEntity.SyncAction.CREATE){item.setAction(SyncEntity.SyncAction.UPDATE);database.syncDao().update(item);}
        // Storage rules read the expense record, so write its path references first.
        uploadPendingExpenseAttachments(farm,e,refs);
        e.attachmentRefsJson=refs.toString();
        database.expenseRecordDao().save(e);
        // Store the verified marker too, so a clean-device download sees the same receipt state.
        if(writeSubmittedReceiptPatch(recordRef,e,refs))return;
        database.expenseRecordDao().markSynced(e.id);
    }

    /** A queued discard is deliberately a three-field server transition, never a full-record upload. */
    private void syncDiscardedExpenseRecord(SyncEntity item,ExpenseRecordEntity local,long farm)throws Exception{
        com.google.firebase.firestore.DocumentReference ref=FirebaseFirestore.getInstance().collection(COLLECTION_FARMS)
                .document(item.getFarmId()).collection("expense_records").document(local.id);
        com.google.gson.JsonArray history=jsonArray(local.historyJson);
        com.google.gson.JsonObject event=history.size()==0?null:history.get(history.size()-1).isJsonObject()?history.get(history.size()-1).getAsJsonObject():null;
        if(event==null||!"DISCARDED".equals(event.has("type")?event.get("type").getAsString():""))
            throw new IllegalStateException("This draft could not be discarded — it may have been submitted. Nothing was changed.");
        try{
            com.google.android.gms.tasks.Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
                com.google.firebase.firestore.DocumentSnapshot remote=tx.get(ref);
                if(!remote.exists())throw new IllegalStateException("This draft could not be discarded — it may have been submitted. Nothing was changed.");
                if("DISCARDED".equals(remote.getString("state")))return true;
                Object approvals=remote.get("approvals");String journal=remote.getString("journalEntryId");
                if(!"DRAFT".equals(remote.getString("state"))||remote.getLong("submittedAt")==null||remote.getLong("submittedAt")!=0
                        ||!(approvals instanceof java.util.List)||!((java.util.List<?>)approvals).isEmpty()
                        ||journal==null||!journal.trim().isEmpty())
                    throw new IllegalStateException("This draft could not be discarded — it may have been submitted. Nothing was changed.");
                java.util.Map<String,Object> update=new java.util.HashMap<>();update.put("state","DISCARDED");update.put("updatedAt",local.updatedAt);
                update.put("history",new com.google.gson.Gson().fromJson(local.historyJson,java.util.List.class));tx.update(ref,update);return true;
            }),30,TimeUnit.SECONDS);
            com.google.firebase.firestore.DocumentSnapshot server=com.google.android.gms.tasks.Tasks.await(ref.get(com.google.firebase.firestore.Source.SERVER),30,TimeUnit.SECONDS);
            ExpenseRecordEntity confirmed=com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper.record(server,farm);confirmed.synced=true;
            database.expenseRecordDao().save(confirmed);
            for(SyncEntity queued:database.syncDao().getByStringEntity("expense_record",local.id))if(queued.getStatus()!=SyncEntity.SyncStatus.COMPLETED){queued.setStatus(SyncEntity.SyncStatus.COMPLETED);queued.setErrorMessage(null);database.syncDao().update(queued);}
        }catch(Exception failure){
            try{com.google.firebase.firestore.DocumentSnapshot server=com.google.android.gms.tasks.Tasks.await(ref.get(com.google.firebase.firestore.Source.SERVER),15,TimeUnit.SECONDS);if(server.exists()){ExpenseRecordEntity authoritative=com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper.record(server,farm);authoritative.synced=true;database.expenseRecordDao().save(authoritative);}}
            catch(Exception ignored){}
            new android.os.Handler(android.os.Looper.getMainLooper()).post(()->android.widget.Toast.makeText(getApplicationContext(),
                    "This draft could not be discarded — it may have been submitted. Nothing was changed.",android.widget.Toast.LENGTH_LONG).show());
            if(failure instanceof IllegalStateException&&failure.getMessage()!=null&&failure.getMessage().contains("could not be discarded"))throw failure;
            throw new IllegalStateException("This draft could not be discarded — it may have been submitted. Nothing was changed.",failure);
        }
    }

    /** A queued withdraw changes only lifecycle fields and never makes the local row look withdrawn early. */
    private void syncWithdrawnExpenseRecord(SyncEntity item)throws Exception{
        long farm=Long.parseLong(item.getFarmId());
        ExpenseRecordEntity local=database.expenseRecordDao().get(farm,item.getEntityStringId());
        if(local==null)throw new IllegalStateException("This expense can no longer be withdrawn — reload its status and try again.");
        String uid=new com.afrinuts.farmos.utils.SessionManager(getApplicationContext()).getUserUid();
        String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(new com.afrinuts.farmos.utils.SessionManager(getApplicationContext()).getUserRole(),new com.afrinuts.farmos.utils.SessionManager(getApplicationContext()).getBusinessRoles());
        com.google.firebase.firestore.DocumentReference ref=FirebaseFirestore.getInstance().collection(COLLECTION_FARMS).document(item.getFarmId()).collection("expense_records").document(local.id);
        long at=System.currentTimeMillis();String eventId="withdraw-queue-"+item.getId();
        try{
            com.google.android.gms.tasks.Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
                com.google.firebase.firestore.DocumentSnapshot remote=tx.get(ref);
                if(!remote.exists())throw new IllegalStateException("This expense can no longer be withdrawn — a chief has already acted on it.");
                if("DRAFT".equals(remote.getString("state"))){
                    Object history=remote.get("history");if(history instanceof java.util.List)for(Object raw:(java.util.List<?>)history)if(raw instanceof java.util.Map&&eventId.equals(((java.util.Map<?,?>)raw).get("id")))return true;
                }
                Object approvals=remote.get("approvals");String journal=remote.getString("journalEntryId");
                if(!"SUBMITTED".equals(remote.getString("state"))||!uid.equals(remote.getString("recorderUid"))||Boolean.TRUE.equals(remote.getBoolean("autoApproved"))
                        ||journal!=null&&!journal.trim().isEmpty()||!(approvals instanceof java.util.List)||!((java.util.List<?>)approvals).isEmpty())
                    throw new IllegalStateException("This expense can no longer be withdrawn — a chief has already acted on it.");
                java.util.List<java.util.Map<String,Object>> history=new java.util.ArrayList<>();Object old=remote.get("history");if(old instanceof java.util.List)for(Object raw:(java.util.List<?>)old)if(raw instanceof java.util.Map)history.add(new java.util.HashMap<>((java.util.Map<String,Object>)raw));
                java.util.Map<String,Object> event=new java.util.HashMap<>();event.put("id",eventId);event.put("type","WITHDRAWN");event.put("uid",uid);event.put("capacity",capacity);event.put("at",at);event.put("text","Withdrawn to draft");event.put("reason","");event.put("changes",java.util.Collections.emptyMap());history.add(event);
                java.util.Map<String,Object> update=new java.util.HashMap<>();update.put("state","DRAFT");update.put("updatedAt",at);update.put("history",history);tx.update(ref,update);return true;
            }),30,TimeUnit.SECONDS);
            com.google.firebase.firestore.DocumentSnapshot confirmed=com.google.android.gms.tasks.Tasks.await(ref.get(com.google.firebase.firestore.Source.SERVER),30,TimeUnit.SECONDS);
            ExpenseRecordEntity server=com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper.record(confirmed,farm);server.synced=true;database.expenseRecordDao().save(server);
            for(SyncEntity queued:database.syncDao().getByStringEntity("expense_withdraw",local.id)){queued.setStatus(SyncEntity.SyncStatus.COMPLETED);queued.setErrorMessage(null);database.syncDao().update(queued);}
            database.syncDao().deleteCompletedByStringId("expense_withdraw",local.id);
        }catch(Exception error){
            Throwable root=error;while(root.getCause()!=null&&root.getCause()!=root)root=root.getCause();
            if(root instanceof IllegalStateException&&root.getMessage()!=null&&root.getMessage().contains("can no longer be withdrawn"))throw (IllegalStateException)root;
            throw new IllegalStateException("The server could not confirm this withdrawal. The expense is still submitted; sync and try again.",root);
        }
    }

    private com.google.gson.JsonArray uploadExpenseAttachments(long farm,ExpenseRecordEntity e){
        com.google.gson.JsonArray output=new com.google.gson.JsonArray();
        for(com.google.gson.JsonElement element:jsonArray(e.attachmentRefsJson)){
            if(!element.isJsonObject()){output.add(element.deepCopy());continue;}
            com.google.gson.JsonObject source=element.getAsJsonObject();String local=source.has("localPath")?source.get("localPath").getAsString():"";
            String name=source.has("name")?source.get("name").getAsString():"receipt";
            String safe=name.replaceAll("[^A-Za-z0-9._-]","_");if(safe.isEmpty())safe="receipt";
            String path=ExpenseAttachmentPaths.forRef(farm,e.id,source);
            if(!source.has("path")||source.get("path").isJsonNull()||source.get("path").getAsString().trim().isEmpty())source.addProperty("path",path);
            com.google.gson.JsonObject ref=source.deepCopy();ref.addProperty("path",path);ref.addProperty("name",name);if(!local.isEmpty())ref.addProperty("localPath",local);output.add(ref);
        }
        return output;
    }
    private void uploadPendingExpenseAttachments(long farm,ExpenseRecordEntity e,com.google.gson.JsonArray refs)throws Exception{
        for(com.google.gson.JsonElement element:refs){if(!element.isJsonObject())continue;com.google.gson.JsonObject ref=element.getAsJsonObject();
            if(ref.has("supersededAt")&&!ref.get("supersededAt").isJsonNull())continue;
            String local=ref.has("localPath")?ref.get("localPath").getAsString():"";
            java.io.File file=local.isEmpty()?null:new java.io.File(local);
            if(file!=null&&!file.isFile())throw new java.io.IOException("Expense receipt file is missing: "+(ref.has("name")?ref.get("name").getAsString():"receipt"));
            String path=ref.get("path").getAsString();com.google.firebase.storage.StorageReference target=com.google.firebase.storage.FirebaseStorage.getInstance().getReference().child(path);
            com.google.firebase.storage.StorageMetadata existing=null;
            try{existing=com.google.android.gms.tasks.Tasks.await(target.getMetadata(),12,TimeUnit.SECONDS);}
            catch(Exception failure){
                com.google.firebase.storage.StorageException storage=storageException(failure);
                if(storage!=null&&storage.getErrorCode()==com.google.firebase.storage.StorageException.ERROR_OBJECT_NOT_FOUND){existing=null;}
                else if(storage!=null&&(storage.getErrorCode()==com.google.firebase.storage.StorageException.ERROR_NOT_AUTHORIZED
                        ||storage.getErrorCode()==com.google.firebase.storage.StorageException.ERROR_NOT_AUTHENTICATED))
                    throw new java.io.IOException("PERMISSION_DENIED: expense_attachments path: "+path,failure);
                else throw new java.io.IOException("Receipt metadata check failed at expense_attachments path: "+path
                        +(storage==null?"":" · Storage error "+storage.getErrorCode()),failure);
            }
            if(existing!=null){if(file!=null&&existing.getSizeBytes()!=file.length())throw new java.io.IOException("Receipt object exists with a different size at expense_attachments path: "+path);}
            else {
                if(file==null)throw new java.io.IOException("Receipt upload is pending but the local file is unavailable for expense_attachments path: "+path);
                String name=ref.has("name")?ref.get("name").getAsString().toLowerCase(java.util.Locale.ROOT):file.getName().toLowerCase(java.util.Locale.ROOT);String mime=name.endsWith(".pdf")?"application/pdf":name.endsWith(".png")?"image/png":name.endsWith(".webp")?"image/webp":"image/jpeg";
                com.google.firebase.storage.StorageMetadata metadata=new com.google.firebase.storage.StorageMetadata.Builder().setContentType(mime).build();
                com.google.android.gms.tasks.Tasks.await(target.putFile(android.net.Uri.fromFile(file),metadata),60,TimeUnit.SECONDS);
                com.google.firebase.storage.StorageMetadata verified=com.google.android.gms.tasks.Tasks.await(target.getMetadata(),12,TimeUnit.SECONDS);
                if(file!=null&&verified.getSizeBytes()!=file.length())throw new java.io.IOException("Uploaded receipt verification failed at expense_attachments path: "+path);
            }
            ref.remove("localPath");ref.addProperty("uploadedAt",System.currentTimeMillis());
        }
        e.attachmentRefsJson=refs.toString();database.expenseRecordDao().save(e);
    }

    private String remoteExpenseContentMismatch(com.google.firebase.firestore.DocumentSnapshot remote,com.google.gson.JsonObject local){
        return ExpenseSubmittedContent.firstMismatch(local,remote.getData()==null?java.util.Collections.emptyMap():remote.getData());
    }

    private boolean writeSubmittedReceiptPatch(com.google.firebase.firestore.DocumentReference recordRef,ExpenseRecordEntity e,com.google.gson.JsonArray refs)throws Exception{
        com.google.firebase.firestore.DocumentSnapshot current=com.google.android.gms.tasks.Tasks.await(recordRef.get(),30,TimeUnit.SECONDS);
        if(!current.exists())throw new java.io.IOException("The receipt is still waiting to sync. Open the expense and retry.");
        String serverState=current.getString("state");
        if(serverState!=null&&!"SUBMITTED".equals(serverState)&&remoteHasReceiptPaths(current,refs)){
            ExpenseRecordEntity serverRecord=com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper.record(current,e.farmId);
            ExpenseRecordEntity adopted=ExpenseRecordReconciler.adopt(e,serverRecord);database.expenseRecordDao().save(adopted);
            for(SyncEntity queued:database.syncDao().getByStringEntity("expense_record",e.id))if(queued.getStatus()!=SyncEntity.SyncStatus.COMPLETED){queued.setStatus(SyncEntity.SyncStatus.COMPLETED);queued.setErrorMessage(null);database.syncDao().update(queued);}
            Log.i(TAG,"Receipt race adopted advanced expense state="+serverState+" queueRowsClosed=true");return true;
        }
        if(!"SUBMITTED".equals(serverState))throw new java.io.IOException("The receipt is still waiting to sync. Open the expense and retry.");
        com.google.gson.JsonObject patch=new com.google.gson.JsonObject();
        patch.add("attachmentRefs",expenseAttachmentRefsForServer(refs));
        patch.addProperty("noReceiptDeclared",e.noReceiptDeclared);
        patch.addProperty("updatedAt",e.updatedAt);
        patch.add("history",jsonArray(e.historyJson));
        com.google.android.gms.tasks.Tasks.await(recordRef.set(firestoreMap(patch),SetOptions.merge()),30,TimeUnit.SECONDS);
        return false;
    }

    private boolean remoteHasReceiptPaths(com.google.firebase.firestore.DocumentSnapshot remote,com.google.gson.JsonArray localRefs){
        java.util.Set<String> expected=new java.util.HashSet<>();for(com.google.gson.JsonElement item:localRefs)if(item.isJsonObject()){String path=item.getAsJsonObject().has("path")?item.getAsJsonObject().get("path").getAsString():"";if(!path.isEmpty())expected.add(path);}
        Object raw=remote.get("attachmentRefs");if(!(raw instanceof java.util.List))return false;for(Object item:(java.util.List<?>)raw)if(item instanceof java.util.Map){Object path=((java.util.Map<?,?>)item).get("path");if(path!=null&&expected.contains(String.valueOf(path)))return true;}return false;
    }

    private boolean hasReceiptReference(SyncEntity item){
        try{ExpenseRecordEntity e=database.expenseRecordDao().get(Long.parseLong(item.getFarmId()),item.getEntityStringId());return e!=null&&com.google.gson.JsonParser.parseString(e.attachmentRefsJson==null?"[]":e.attachmentRefsJson).isJsonArray()&&!com.google.gson.JsonParser.parseString(e.attachmentRefsJson==null?"[]":e.attachmentRefsJson).getAsJsonArray().isEmpty();}
        catch(Exception ignored){return false;}
    }

    private String receiptExpenseName(SyncEntity item){
        try{ExpenseRecordEntity e=database.expenseRecordDao().get(Long.parseLong(item.getFarmId()),item.getEntityStringId());if(e==null)return "This expense";com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity category=database.expenseCategoryDao().get(e.farmId,e.categoryKey);return com.afrinuts.farmos.ui.finance.ExpensePolicy.label(e.categoryKey,category);}
        catch(Exception ignored){return "This expense";}
    }

    private com.google.firebase.storage.StorageException storageException(Throwable error){
        Throwable current=error;while(current!=null){if(current instanceof com.google.firebase.storage.StorageException)return (com.google.firebase.storage.StorageException)current;current=current.getCause();}return null;
    }

    private com.google.gson.JsonArray expenseAttachmentRefsForServer(com.google.gson.JsonArray refs){
        com.google.gson.JsonArray output=new com.google.gson.JsonArray();for(com.google.gson.JsonElement element:refs){if(!element.isJsonObject()){output.add(element.deepCopy());continue;}com.google.gson.JsonObject clean=element.getAsJsonObject().deepCopy();clean.remove("localPath");output.add(clean);}return output;
    }

    private void syncExpensePayment(SyncEntity item) throws Exception {
        long farm=Long.parseLong(item.getFarmId());ExpensePaymentEntity e=database.expensePaymentDao().get(farm,item.getEntityStringId());
        if(e==null)throw new IllegalStateException("Expense payment not found locally");
        if(item.getAction()==SyncEntity.SyncAction.DELETE)throw new SecurityException("Payment records cannot be deleted; reverse them instead.");
        // The money record is the durable source of truth. Evidence uploads must never gate it.
        com.google.gson.JsonArray attachments=jsonArray(e.attachmentRefsJson);
        for(com.google.gson.JsonElement ref:attachments)if(ref.isJsonObject()&&ref.getAsJsonObject().has("localPath"))ref.getAsJsonObject().addProperty("uploadState","pending");
        com.google.gson.JsonObject p=new com.google.gson.JsonObject();p.addProperty("id",e.id);p.addProperty("farmId",e.farmId);p.addProperty("expenseId",e.expenseId.isEmpty()?null:e.expenseId);p.addProperty("expenseRecorderUid",expenseRecorderUid(e));p.addProperty("supplierId",e.supplierId.isEmpty()?null:e.supplierId);p.addProperty("payeeName",e.payeeName);p.addProperty("kind",e.kind);p.addProperty("amount",e.amount);p.addProperty("method",e.method);p.addProperty("accountCode",e.accountCode);p.addProperty("reference",e.reference);p.addProperty("valueDate",e.valueDate);p.add("attachmentRefs",expenseAttachmentRefsForServer(attachments));p.addProperty("recordedByUid",e.recordedByUid);p.addProperty("recordedByCapacity",e.recordedByCapacity);p.addProperty("journalEntryId",e.journalEntryId);p.addProperty("reversalOfId",e.reversalOfId);p.addProperty("simulation",e.simulation);p.addProperty("createdAt",e.createdAt);p.addProperty("updatedAt",e.updatedAt);
        com.google.firebase.firestore.DocumentReference paymentRef=FirebaseFirestore.getInstance().collection(COLLECTION_FARMS).document(item.getFarmId()).collection("expense_payments").document(e.id);
        com.google.android.gms.tasks.Tasks.await(paymentRef.set(firestoreMap(p),SetOptions.merge()),30,TimeUnit.SECONDS);
        e.attachmentRefsJson=attachments.toString();database.expensePaymentDao().save(e);database.expensePaymentDao().markSynced(e.id);
        com.google.gson.JsonArray uploaded=uploadPaymentAttachments(farm,e);
        com.google.gson.JsonObject attachmentPatch=new com.google.gson.JsonObject();attachmentPatch.add("attachmentRefs",expenseAttachmentRefsForServer(uploaded));
        com.google.android.gms.tasks.Tasks.await(paymentRef.set(firestoreMap(attachmentPatch),SetOptions.merge()),30,TimeUnit.SECONDS);
    }
    private String expenseRecorderUid(ExpensePaymentEntity payment){try{com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity expense=database.expenseRecordDao().get(payment.farmId,payment.expenseId);return payment.expenseRecorderUid!=null&&!payment.expenseRecorderUid.isEmpty()?payment.expenseRecorderUid:expense==null?"":expense.recorderUid;}catch(Exception ignored){return "";}}
    private com.google.gson.JsonArray uploadPaymentAttachments(long farm,ExpensePaymentEntity payment)throws Exception{
        com.google.gson.JsonArray refs=jsonArray(payment.attachmentRefsJson);
        for(com.google.gson.JsonElement element:refs){if(!element.isJsonObject())continue;com.google.gson.JsonObject ref=element.getAsJsonObject();String local=ref.has("localPath")?ref.get("localPath").getAsString():"";String path=ref.has("path")?ref.get("path").getAsString():"";java.io.File file=local.isEmpty()?null:new java.io.File(local);if(path.isEmpty()&&file!=null)path="farms/"+farm+"/documents/finance/payments/"+payment.id+"/"+file.getName();if(path.isEmpty())continue;ref.addProperty("path",path);com.google.firebase.storage.StorageReference target=com.google.firebase.storage.FirebaseStorage.getInstance().getReference().child(path);com.google.firebase.storage.StorageMetadata metadata=null;try{metadata=com.google.android.gms.tasks.Tasks.await(target.getMetadata(),12,TimeUnit.SECONDS);}catch(Exception missing){}if(metadata==null){if(file==null||!file.isFile())throw new java.io.IOException("Payment evidence is not uploaded yet");String name=ref.has("name")?ref.get("name").getAsString().toLowerCase(java.util.Locale.ROOT):file.getName().toLowerCase(java.util.Locale.ROOT);String mime=name.endsWith(".pdf")?"application/pdf":name.endsWith(".png")?"image/png":name.endsWith(".webp")?"image/webp":"image/jpeg";com.google.firebase.storage.StorageMetadata uploadMeta=new com.google.firebase.storage.StorageMetadata.Builder().setContentType(mime).build();com.google.android.gms.tasks.Tasks.await(target.putFile(android.net.Uri.fromFile(file),uploadMeta),60,TimeUnit.SECONDS);metadata=com.google.android.gms.tasks.Tasks.await(target.getMetadata(),12,TimeUnit.SECONDS);}if(file!=null&&metadata.getSizeBytes()!=file.length())throw new java.io.IOException("Payment evidence upload verification failed");ref.remove("localPath");ref.addProperty("uploadState","uploaded");ref.addProperty("uploadedAt",System.currentTimeMillis());}
        payment.attachmentRefsJson=refs.toString();database.expensePaymentDao().save(payment);return refs;
    }
    private java.util.Map<String,Object> firestoreMap(com.google.gson.JsonObject json){
        java.util.Map<String,Object> result=new java.util.LinkedHashMap<>();for(java.util.Map.Entry<String,com.google.gson.JsonElement> entry:json.entrySet())result.put(entry.getKey(),firestoreValue(entry.getValue()));return result;
    }
    private Object firestoreValue(com.google.gson.JsonElement value){
        if(value==null||value.isJsonNull())return null;
        if(value.isJsonObject())return firestoreMap(value.getAsJsonObject());
        if(value.isJsonArray()){java.util.List<Object> result=new java.util.ArrayList<>();for(com.google.gson.JsonElement item:value.getAsJsonArray())result.add(firestoreValue(item));return result;}
        com.google.gson.JsonPrimitive primitive=value.getAsJsonPrimitive();
        if(primitive.isBoolean())return primitive.getAsBoolean();
        if(primitive.isNumber()){java.math.BigDecimal number=primitive.getAsBigDecimal();try{return number.longValueExact();}catch(ArithmeticException ignored){return number.doubleValue();}}
        return primitive.getAsString();
    }
    private com.google.gson.JsonArray jsonArray(String json){try{com.google.gson.JsonElement value=com.google.gson.JsonParser.parseString(json);return value.isJsonArray()?value.getAsJsonArray():new com.google.gson.JsonArray();}catch(Exception ignored){return new com.google.gson.JsonArray();}}

    private void syncRevenue(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncRevenue called: ID=" + syncItem.getEntityId() + " action=" + syncItem.getAction());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                RevenueEntity revenue = database.revenueDao().getRevenueById(syncItem.getEntityId());
                if (revenue == null) {
                    Log.e(TAG, "Revenue not found in local DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }
                Log.d(TAG, "Syncing revenue: " + revenue.getId() + " amount: " + revenue.getTotalAmount());
                firebaseManager.saveRevenue(revenue, farmId);
                Log.d(TAG, "Revenue saved to Firestore: " + revenue.getId());
                break;

            case DELETE:
                Log.d(TAG, "Deleting revenue from Firestore: ID=" + syncItem.getEntityId());
                firebaseManager.deleteRevenue(farmId, syncItem.getEntityId());
                Log.d(TAG, "Revenue deleted from Firestore: " + syncItem.getEntityId());
                break;
        }
    }

    private void syncTask(SyncEntity syncItem) throws Exception {
        TaskEntity task = database.taskDao().getTaskById(syncItem.getEntityId());

        // For DELETE, the task might already be gone from local DB
        if (task == null && syncItem.getAction() == SyncEntity.SyncAction.DELETE) {
            Log.d(TAG, "Task already deleted locally, attempting Firestore deletion for ID: " + syncItem.getEntityId());

            // Get assignments before deletion
            List<TaskAssignmentHistoryEntity> assignments =
                    database.taskAssignmentDao().getAssignmentsForTask(syncItem.getEntityId());

            // ✅ Pass 3 arguments: farmId, taskId, assignments
            firebaseManager.deleteTask(farmId, syncItem.getEntityId(), assignments);
            return;
        }

        if (task == null) {
            Log.e(TAG, "Task not found in local DB: " + syncItem.getEntityId());
            throw new IllegalStateException("Local record not found");
        }

        Log.d(TAG, "Syncing task ID: " + syncItem.getEntityId() + " action: " + syncItem.getAction());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                firebaseManager.saveTask(task, farmId);
                Log.d(TAG, "Task saved to Firestore: " + task.getTitle());
                break;
            case DELETE:
                // ✅ Also get assignments when task still exists locally
                List<TaskAssignmentHistoryEntity> assignments =
                        database.taskAssignmentDao().getAssignmentsForTask(task.getId());

                firebaseManager.deleteTask(farmId, task.getId(), assignments);
                Log.d(TAG, "Task deleted from Firestore: " + task.getTitle());
                break;
        }
    }

    // Add this new method
    // In AutoSyncWorker.java, update the syncSupplier method:

    private void syncSupplier(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncSupplier called: ID=" + syncItem.getEntityId() + " action=" + syncItem.getAction());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                SupplierEntity supplier = database.supplierDao().getSupplierById(syncItem.getEntityId());
                if (supplier == null) {
                    Log.e(TAG, "Supplier not found in local DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }
                if (new com.afrinuts.farmos.utils.SessionManager(getApplicationContext()).isFieldOfficer()
                        && syncItem.getAction() == SyncEntity.SyncAction.UPDATE) {
                    if (!SyncPermissionPolicy.canSyncFieldActivation(UserEntity.UserRole.FIELD_OFFICER,
                            syncItem.getAction(), supplier.getStatus() == com.afrinuts.farmos.data.local.entity.SupplierEntity.SupplierStatus.ACTIVE && supplier.isActive()))
                        throw new SecurityException("Supplier activation only");
                    firebaseManager.activateFieldSupplier(supplier, farmId);
                } else {
                    firebaseManager.saveSupplier(supplier, farmId);
                }
                Log.d(TAG, "Supplier saved to Firestore: " + supplier.getName());
                break;

            case DELETE:
                // For DELETE, the supplier might already be gone from local DB
                Log.d(TAG, "Deleting supplier from Firestore: ID=" + syncItem.getEntityId());
                try {
                    // First, delete all associated quality batches from Firestore
                    // Supplier deletion must never erase linked batch history.
                    if (!database.qualityBatchDao().getBatchesBySupplierIdSync(syncItem.getEntityId()).isEmpty())
                        throw new IllegalStateException("Supplier has batch history");
                    // Then delete the supplier
                    firebaseManager.deleteSupplier(farmId, syncItem.getEntityId());
                    Log.d(TAG, "Supplier deleted from Firestore: ID=" + syncItem.getEntityId());
                } catch (Exception e) {
                    Log.e(TAG, "Failed to delete supplier from Firestore", e);
                    throw e;
                }
                break;
        }
    }

    // ========================================
// SUPPLIER TRUST SYNC — 6b
// ========================================

    private void syncSupplierCommitment(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncSupplierCommitment id=" + syncItem.getEntityId()
                + " action=" + syncItem.getAction());
        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                SupplierCommitmentEntity c =
                        database.supplierCommitmentDao().getById(syncItem.getEntityId());
                if (c == null) {
                    Log.e(TAG, "Commitment not in DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }
                // Commitments carry no evidence files — no uploader pass.
                firebaseManager.saveSupplierCommitment(c, farmId);
                break;
            case DELETE:
                firebaseManager.deleteSupplierCommitment(farmId, syncItem.getEntityId());
                break;
        }
    }

    private void syncSupplierInspection(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncSupplierInspection id=" + syncItem.getEntityId()
                + " action=" + syncItem.getAction());
        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                SupplierInspectionEntity i =
                        database.supplierInspectionDao().getById(syncItem.getEntityId());
                if (i == null) {
                    Log.e(TAG, "Inspection not in DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }

                // ── ordering rule: upload evidence → rewrite URLs → save record ──
                EvidencePhotoUploader uploader =
                        new EvidencePhotoUploader(firebaseManager, farmId);
                i = uploader.prepareInspection(i);

                if (!uploader.allEvidenceIsRemote(i.getEvidenceUrlList())) {
                    Log.w(TAG, "Inspection " + i.getId()
                            + " has unresolved file:// evidence; re-queuing instead of pushing");
                    throw new IllegalStateException("Evidence upload incomplete");
                }

                // Persist the rewritten URLs in Room too, so a crash after upload
                // doesn't re-upload the same files next pass.
                database.supplierInspectionDao().update(i);

                firebaseManager.saveSupplierInspection(i, farmId);
                break;

            case DELETE:
                firebaseManager.deleteSupplierInspection(farmId, syncItem.getEntityId());
                break;
        }
    }

    private void syncSupplierDispute(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncSupplierDispute id=" + syncItem.getEntityId()
                + " action=" + syncItem.getAction());
        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                SupplierDisputeEntity d =
                        database.supplierDisputeDao().getById(syncItem.getEntityId());
                if (d == null) {
                    Log.e(TAG, "Dispute not in DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }

                EvidencePhotoUploader uploader =
                        new EvidencePhotoUploader(firebaseManager, farmId);
                d = uploader.prepareDispute(d);

                if (!uploader.allEvidenceIsRemote(d.getEvidenceUrlList())) {
                    Log.w(TAG, "Dispute " + d.getId()
                            + " has unresolved file:// evidence; re-queuing");
                    throw new IllegalStateException("Evidence upload incomplete");
                }

                database.supplierDisputeDao().update(d);

                firebaseManager.saveSupplierDispute(d, farmId);
                break;

            case DELETE:
                firebaseManager.deleteSupplierDispute(farmId, syncItem.getEntityId());
                break;
        }
    }

    private void syncAccountingAccount(SyncEntity item) throws Exception {
        long farm=Long.parseLong(item.getFarmId());String id=item.getEntityStringId();
        AccountEntity a=database.accountingDao().account(farm,id);if(a==null)throw new IllegalStateException("Account missing");
        com.google.firebase.firestore.DocumentReference ref=FirebaseFirestore.getInstance().collection(COLLECTION_FARMS).document(item.getFarmId()).collection("accounts").document(a.id);
        Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
            DocumentSnapshot existing=tx.get(ref);
            if(item.getAction()==SyncEntity.SyncAction.UPDATE){if(!existing.exists())throw new IllegalStateException("Account missing");tx.update(ref,"active",false);}
            else if(!existing.exists()){java.util.Map<String,Object> data=new java.util.HashMap<>();data.put("id",a.id);data.put("farmId",farm);data.put("kind","ACCOUNT");data.put("code",a.code);data.put("name",a.name);data.put("label",a.label);data.put("className",a.className);data.put("type",a.type);data.put("parent",a.parent);data.put("active",a.active);data.put("posted",a.posted);tx.set(ref,data);}
            else if(!a.id.equals(existing.getString("id")))throw new IllegalStateException("Account conflict");return null;
        }),60,TimeUnit.SECONDS);
        database.financeRecordDao().markSynced("account:"+farm+":"+a.code);
    }

    private void syncAccountingJournal(SyncEntity item) throws Exception {
        long farm=Long.parseLong(item.getFarmId());String id=item.getEntityStringId();
        JournalEntryEntity e=database.accountingDao().entry(farm,id);if(e==null)throw new IllegalStateException("Journal entry missing");
        List<JournalLineEntity> rows=database.accountingDao().lines(farm,id);
        com.google.firebase.firestore.FirebaseFirestore fs=FirebaseFirestore.getInstance();
        com.google.firebase.firestore.CollectionReference collection=fs.collection(COLLECTION_FARMS).document(item.getFarmId()).collection("journal_entries");
        com.google.firebase.firestore.DocumentReference ref=collection.document(e.id);
        com.google.firebase.firestore.DocumentReference counter=fs.collection(COLLECTION_FARMS).document(item.getFarmId()).collection("finance_counters").document("journal-"+e.journal+"-"+e.fiscalYear);
        int existingMax=0;com.google.firebase.firestore.QuerySnapshot existingNumbers=Tasks.await(collection.whereEqualTo("journal",e.journal).get(),60,TimeUnit.SECONDS);
        for(DocumentSnapshot d:existingNumbers.getDocuments()){String n=d.getString("number");if(n!=null&&n.startsWith(e.journal+"-"+e.fiscalYear+"-"))existingMax=Math.max(existingMax,parseJournalSequence(n));}
        for(JournalEntryEntity local:database.accountingDao().entriesForSequence(farm,e.journal,e.fiscalYear))if(local.number!=null&&local.number.startsWith(e.journal+"-"+e.fiscalYear+"-"))existingMax=Math.max(existingMax,parseJournalSequence(local.number));
        final int priorMax=existingMax;
        final String[] assigned={e.number==null?"":e.number};
        Tasks.await(fs.runTransaction(tx->{
            DocumentSnapshot existing=tx.get(ref);
            if(existing.exists()){assigned[0]=existing.getString("number");if(assigned[0]==null)assigned[0]="";return null;}
            DocumentSnapshot counterDoc=tx.get(counter);
            int previous=counterDoc.exists()?counterDoc.getLong("sequence")==null?0:counterDoc.getLong("sequence").intValue():0;
            int next=counterDoc.exists()?previous+1:priorMax+1;assigned[0]=e.journal+"-"+e.fiscalYear+"-"+String.format(java.util.Locale.ROOT,"%03d",next);
            long dr=0,cr=0;java.util.List<java.util.Map<String,Object>> linePayloads=new java.util.ArrayList<>();
            for(JournalLineEntity line:rows){java.util.Map<String,Object> m=new java.util.HashMap<>();m.put("code",line.code);m.put("name",line.name);m.put("label",line.label);m.put("debit",line.debit);m.put("credit",line.credit);m.put("lotRef",line.lotRef);m.put("subledgerRef",line.subledgerRef);m.put("programme",line.programme);linePayloads.add(m);dr+=line.debit;cr+=line.credit;}
            if(rows.size()<2||dr<=0||dr!=cr)throw new IllegalStateException("Unbalanced journal cannot sync");
            java.util.Map<String,Object> data=new java.util.HashMap<>();data.put("id",e.id);data.put("kind","JOURNAL");data.put("farmId",farm);data.put("number",assigned[0]);data.put("journal",e.journal);data.put("fiscalYear",e.fiscalYear);data.put("date",e.date);data.put("postedAt",e.postedAt);data.put("narration",e.narration);data.put("sourceId",e.sourceId);data.put("sourceKind",e.sourceKind);data.put("actor",e.actor);data.put("capacity",e.capacity);data.put("reversesId",e.reversesId);data.put("reason",e.reason);data.put("total",e.total);data.put("debitTotal",dr);data.put("creditTotal",cr);data.put("simulation",e.simulation);data.put("manual",e.manual);data.put("lines",linePayloads);
            java.util.Map<String,Object> counterData=new java.util.HashMap<>();counterData.put("id",counter.getId());counterData.put("journal",e.journal);counterData.put("fiscalYear",e.fiscalYear);counterData.put("sequence",next);counterData.put("updatedAt",System.currentTimeMillis());
            tx.set(ref,data);tx.set(counter,counterData);return null;
        }),60,TimeUnit.SECONDS);
        database.accountingDao().markSynced(farm,e.id,assigned[0]);
    }
    private static int parseJournalSequence(String number){try{return Integer.parseInt(number.substring(number.lastIndexOf('-')+1));}catch(Exception ignored){return 0;}}

    private void syncFinanceRecord(SyncEntity item) throws Exception {
        com.afrinuts.farmos.data.local.entity.FinanceRecordEntity row = database.financeRecordDao().get(item.getEntityStringId());
        if (row == null || row.farmId != Long.parseLong(item.getFarmId())) throw new IllegalStateException("Financial record missing");
        String collection = "AUDIT".equals(row.kind) ? "finance_audit_events" : com.afrinuts.farmos.utils.FinanceStore.collection(row.kind);
        com.google.firebase.firestore.DocumentReference ref=FirebaseFirestore.getInstance()
            .collection(COLLECTION_FARMS).document(item.getFarmId()).collection(collection).document(row.id);
        org.json.JSONObject json=new org.json.JSONObject(row.payloadJson);
        if(json.has("attachmentLocalPath")) {
            java.io.File file=new java.io.File(json.getString("attachmentLocalPath"));
            String id=json.getString("attachmentId");
            if(!file.isFile() || !id.matches("[a-fA-F0-9-]{36}"))throw new IllegalStateException("Finance attachment unavailable");
            com.google.firebase.storage.StorageReference storage=com.google.firebase.storage.FirebaseStorage.getInstance()
                .getReference().child("farms/"+item.getFarmId()+"/documents/finance/"+id);
            Tasks.await(storage.putFile(android.net.Uri.fromFile(file)),60,TimeUnit.SECONDS);
            json.remove("attachmentLocalPath"); json.put("attachmentStoragePath",storage.getPath());
        }
        java.util.Map<String,Object> payload=new java.util.HashMap<>();
        java.util.Iterator<String> keys=json.keys();
        while(keys.hasNext()) { String key=keys.next(); Object value=json.get(key); payload.put(key,value==org.json.JSONObject.NULL?null:value); }
        if (item.getAction() == SyncEntity.SyncAction.UPDATE) {
            if (!"ACCOUNT".equals(row.kind)) throw new IllegalStateException("Posted financial records are append-only");
            Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
                DocumentSnapshot existing=tx.get(ref);if(!existing.exists())throw new IllegalStateException("Account missing");
                tx.update(ref,"active",false);return null;
            }),60,TimeUnit.SECONDS);
            database.financeRecordDao().markSynced(row.id);return;
        }
        if (item.getAction() != SyncEntity.SyncAction.CREATE) throw new IllegalStateException("Posted financial records are append-only");
        Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
            DocumentSnapshot existing=tx.get(ref);
            if (!existing.exists()) tx.set(ref,payload);
            else if (!row.id.equals(existing.getString("id"))) {
                throw new IllegalStateException("Financial record conflict");
            }
            return null;
        }),60,TimeUnit.SECONDS);
        database.financeRecordDao().markSynced(row.id);
    }

    private void syncIntegrityFinding(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncIntegrityFinding id=" + syncItem.getEntityId()
                + " action=" + syncItem.getAction());
        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                IntegrityFindingEntity finding = database.integrityFindingDao()
                        .getById(syncItem.getEntityId());
                if (finding == null) {
                    throw new IllegalStateException("Integrity finding not found in local DB");
                }
                com.afrinuts.farmos.utils.SessionManager session =
                        new com.afrinuts.farmos.utils.SessionManager(getApplicationContext());
                java.util.Map<String,Object> payload = EntityMapper.integrityFindingToMap(finding);
                Log.d(TAG, "Integrity write collection=integrity_findings document=" + finding.getId()
                        + " action=" + syncItem.getAction() + " role=" + session.getUserRole()
                        + " payloadOwnerId=" + payload.containsKey("ownerId")
                        + " assigned=" + (finding.getOwnerId() != null && !finding.getOwnerId().isEmpty()));
                Tasks.await(FirebaseFirestore.getInstance()
                        .collection(COLLECTION_FARMS).document(farmId)
                        .collection("integrity_findings").document(String.valueOf(finding.getId()))
                        .set(payload, SetOptions.merge()),
                        60, TimeUnit.SECONDS);
                database.integrityFindingDao().markSynced(finding.getId());
                break;
            case DELETE:
                Log.e(TAG, "Refusing DELETE for append-only integrity finding "
                        + syncItem.getEntityId());
                throw new IllegalStateException("DELETE refused for append-only integrity findings");
            default:
                throw new IllegalStateException("Unsupported integrity finding action: "
                        + syncItem.getAction());
        }
    }

    // Update syncQualityBatch method:
    private void syncQualityBatch(SyncEntity syncItem) throws Exception {
        Log.d(TAG, "syncQualityBatch called: ID=" + syncItem.getEntityId() + " action=" + syncItem.getAction());

        switch (syncItem.getAction()) {
            case CREATE:
            case UPDATE:
                QualityBatchEntity batch = database.qualityBatchDao().getBatchById(syncItem.getEntityId());
                if (batch == null) {
                    Log.e(TAG, "Quality batch not found in local DB: " + syncItem.getEntityId());
                    throw new IllegalStateException("Local record not found");
                }
                if ("CANCEL_PENDING".equals(batch.getBatchStatus())) {
                    firebaseManager.requestBatchCancellation(batch,farmId);
                    break;
                }
                if (batch.isCancelled()) break;
                boolean fieldOfficer = new com.afrinuts.farmos.utils.SessionManager(getApplicationContext()).isFieldOfficer();
                if (fieldOfficer) {
                    if (!SyncPermissionPolicy.canSyncFieldDelivery(UserEntity.UserRole.FIELD_OFFICER,
                            syncItem.getAction(), batch.isRcn())) throw new SecurityException("Delivery creation only");
                    firebaseManager.createFieldDelivery(batch, farmId);
                } else if (new com.afrinuts.farmos.utils.SessionManager(getApplicationContext()).getUserRole() == UserEntity.UserRole.QC_OFFICER
                        && batch.isRcn() && syncItem.getAction() == SyncEntity.SyncAction.UPDATE) {
                    if (batch.getKernelQcDate() > 0) firebaseManager.updateRcnKernelQc(batch, farmId);
                    else firebaseManager.updateRcnIntake(batch, farmId);
                } else {
                    firebaseManager.saveQualityBatch(batch, farmId);
                }
                Log.d(TAG, "Quality batch saved to Firestore: " + batch.getBatchNumber());
                break;

            case DELETE:
                throw new IllegalStateException("Batch deletion is disabled; use Cancel batch");
        }
    }

    private void syncPhoto(SyncEntity syncItem) throws Exception {
        PhotoEntity photo = database.photoDao().getPhotoById(syncItem.getEntityId());
        if (photo == null) {
            Log.e(TAG, "Photo not found in local DB: " + syncItem.getEntityId());
            throw new IllegalStateException("Local photo record not found");
        }

        File photoFile = new File(photo.getFilePath());
        Log.d(TAG, "📸 Photo file path: " + photo.getFilePath());
        Log.d(TAG, "📸 File exists: " + photoFile.exists());

        if (!photoFile.exists()) {
            Log.e(TAG, "Photo file not found: " + photo.getFilePath());
            throw new IllegalStateException("Photo file not found");
        }

        Log.d(TAG, "📸 File size: " + photoFile.length() + " bytes");

        CountDownLatch latch = new CountDownLatch(1);
        final boolean[] success = {false};
        final String[] errorMessage = {null};

        // FIXED: Pass all 7 required arguments
        firebaseManager.uploadPhoto(
                photoFile,                                    // File photoFile
                String.valueOf(photo.getId()),                // String photoId
                farmId,                                       // String farmId
                photo.getBlockId(),                           // Long blockId
                photo.getTaskId(),                            // Long taskId
                photo.getExpenseId(),                         // Long expenseId
                new FirebaseManager.PhotoUploadCallback() {
                    @Override
                    public void onSuccess(String downloadUrl) {
                        Log.d(TAG, "✅ Photo uploaded successfully to Storage. URL: " + downloadUrl);

                        // Save metadata to Firestore
                        firebaseManager.savePhotoMetadata(photo, farmId, downloadUrl,
                                new FirebaseManager.FirestoreCallback() {
                                    @Override
                                    public void onSuccess() {
                                        Log.d(TAG, "✅ Photo metadata saved to Firestore");
                                        success[0] = true;
                                        latch.countDown();
                                    }

                                    @Override
                                    public void onError(String error) {
                                        Log.e(TAG, "❌ Failed to save photo metadata: " + error);
                                        errorMessage[0] = error;
                                        latch.countDown();
                                    }
                                });
                    }

                    @Override
                    public void onError(String error) {
                        Log.e(TAG, "❌ Photo upload failed: " + error);
                        errorMessage[0] = error;
                        latch.countDown();
                    }

                    @Override
                    public void onProgress(double progress) {
                        Log.d(TAG, "📤 Photo upload progress: " + (int)progress + "%");
                    }
                });

        try {
            if (!latch.await(2, TimeUnit.MINUTES)) {
                Log.e(TAG, "❌ Photo upload timed out after 2 minutes");
                throw new RuntimeException("Photo upload timed out");
            }
            if (!success[0]) {
                throw new RuntimeException("Photo upload failed: " +
                        (errorMessage[0] != null ? errorMessage[0] : "Unknown error"));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.e(TAG, "❌ Photo upload interrupted", e);
            throw new RuntimeException("Photo upload interrupted", e);
        }
    }
}
