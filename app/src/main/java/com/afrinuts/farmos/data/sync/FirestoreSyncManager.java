package com.afrinuts.farmos.data.sync;

import static com.afrinuts.farmos.data.remote.FirebaseManager.COLLECTION_FARMS;


import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.AuditEntity;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import com.afrinuts.farmos.data.local.entity.AttendanceEntity;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.CertificationEntity;
import com.afrinuts.farmos.data.local.entity.DocumentEntity;
import com.afrinuts.farmos.data.local.entity.InspectionEntity;
import com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity;
import com.afrinuts.farmos.data.local.entity.MasterBatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;

import com.afrinuts.farmos.data.local.entity.BlockEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.data.local.entity.PhotoEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.RevenueEntity;
import com.afrinuts.farmos.data.local.entity.SupplierCommitmentEntity;
import com.afrinuts.farmos.data.local.entity.SupplierDisputeEntity;
import com.afrinuts.farmos.data.local.entity.SupplierInspectionEntity;
import com.afrinuts.farmos.data.local.entity.SupplierScoreSnapshotEntity;
import com.afrinuts.farmos.data.local.entity.TaskAssignmentHistoryEntity;
import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.local.entity.VerificationEntity;
import com.afrinuts.farmos.data.remote.EntityMapper;
import com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper;
import com.afrinuts.farmos.data.remote.FirebaseManager;
import com.afrinuts.farmos.ui.finance.ExpensesScreen;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;
import com.google.android.gms.tasks.Tasks;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FirestoreSyncManager {
    private static final String TAG = "FirestoreSync";
    private static FirestoreSyncManager instance;

    private FirebaseFirestore db;
    private AppDatabase database;
    private ExecutorService executor = Executors.newSingleThreadExecutor();
    private String farmId;
    private final Context appContext;
    private String listeningKey;
    private final WarehouseReadSync warehouseReadSync;

    // Prevent sync loops when applying remote updates
    private boolean isApplyingRemoteUpdate = false;

    // Listeners
    private ListenerRegistration blocksListener;
    private ListenerRegistration expensesListener;
    private ListenerRegistration expenseRecordsListener;
    private ListenerRegistration expensePaymentsListener;
    private ListenerRegistration expenseCategoriesListener;
    private ListenerRegistration recurringTemplatesListener;
    private ListenerRegistration revenuesListener;
    private ListenerRegistration tasksListener;
    private ListenerRegistration photosListener;
    private ListenerRegistration usersListener;
    private ListenerRegistration currentUserListener;
    private ListenerRegistration assignmentsListener;
    private ListenerRegistration qualityBatchesListener;
    private ListenerRegistration kernelQualityBatchesListener;
    private ListenerRegistration suppliersListener;
    private ListenerRegistration batchTraceabilityListener;
    private ListenerRegistration masterTraceabilityListener;
    private ListenerRegistration traceabilityFinanceListener;
    private final Map<String, Map<String, Object>> traceFinanceCache =
            Collections.synchronizedMap(new HashMap<>());
    private ListenerRegistration certificationsListener;
    private ListenerRegistration auditsListener;
    private ListenerRegistration organicInputsListener;
    private ListenerRegistration stageRecordsListener;
    private ListenerRegistration stageOneListener;
    private ListenerRegistration processingPicksListener;
    private ListenerRegistration employeesListener;
    private ListenerRegistration attendanceListener;
    private ListenerRegistration inspectionsListener;
    private ListenerRegistration verificationsListener;
    private ListenerRegistration documentsListener;
    private ListenerRegistration supplierCommitmentsListener;
    private ListenerRegistration supplierInspectionsListener;
    private ListenerRegistration supplierDisputesListener;
    private ListenerRegistration scoreHistoryListener;
    private ListenerRegistration integrityFindingsListener;
    private List<QualityBatchEntity> pendingBatches = new ArrayList<>();
    // Stage 1, step 6: children skipped because the parent certification wasn't
    // local yet. Drained when the certification lands. In-memory only — a restart
    // re-delivers each collection's snapshot, so persistence would only leak.
    private final Set<String> pendingAuditIds = new HashSet<>();
    private final Set<String> pendingInspectionIds = new HashSet<>();
    private final Set<String> pendingVerificationIds = new HashSet<>();
    private final Set<String> pendingDocumentIds = new HashSet<>();
    private final Set<String> pendingExpenseIds = new HashSet<>();
    private final Set<String> pendingRevenueIds = new HashSet<>();
    private final Set<String> pendingCommitmentIds = new HashSet<>();
    private final Set<String> pendingSupplierInspectionIds = new HashSet<>();
    private final Set<String> pendingDisputeIds = new HashSet<>();
    private final Set<String> pendingScoreSnapshotIds = new HashSet<>();
    private final Map<String, Long> pendingExpenseSuppliers = new HashMap<>();
    private final Map<String, Long> pendingRevenueSuppliers = new HashMap<>();
    private final Map<String, Long> pendingCommitmentSuppliers = new HashMap<>();
    private final Map<String, Long> pendingSupplierInspectionSuppliers = new HashMap<>();
    private final Map<String, Long> pendingDisputeSuppliers = new HashMap<>();
    private final Map<String, Long> pendingScoreSnapshotSuppliers = new HashMap<>();



    private FirestoreSyncManager(Context context) {
        appContext = context.getApplicationContext();
        db = FirebaseFirestore.getInstance();
        database = AppDatabase.getInstance(context);
        warehouseReadSync = new WarehouseReadSync(db, database);
    }

    public static synchronized void stopIfRunning() {
        if (instance != null) instance.stopListening();
    }

    public static synchronized FirestoreSyncManager getInstance(Context context) {
        if (instance == null) {
            instance = new FirestoreSyncManager(context);
        }
        return instance;
    }

    /**
     * Start listening for all changes for a farm
     */
    public void startListening(String farmId, boolean isOwner, String currentUserUid, boolean isSupervisor) {
        com.afrinuts.farmos.utils.SessionManager session = new com.afrinuts.farmos.utils.SessionManager(appContext);
        com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role = session.getUserRole();
        String businessRoles = session.getBusinessRoles();
        String capacity = com.afrinuts.farmos.utils.AccessMap.financeCapacity(role, businessRoles);
        boolean financeChief = "OWNER".equals(capacity) || "CEO".equals(capacity) || "CFO".equals(capacity);
        String key = farmId + ":" + currentUserUid + ":" + role + ":" + businessRoles;
        if (key.equals(listeningKey)) return;
        stopListening();
        listeningKey = key;
        this.farmId = farmId;
        Log.d(TAG, "Starting Firestore listeners for farm: " + farmId);
        boolean plantRead = role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OWNER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.CEO
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OPERATOR
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.FORKLIFT_OPERATOR
                || com.afrinuts.farmos.utils.AccessMap.isNdcSupervisor(role, businessRoles)
                || (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.MANAGER
                    && com.afrinuts.farmos.utils.AccessMap.canAccessPlantAsManager(businessRoles));
        if (plantRead) warehouseReadSync.start(farmId);
        if (!financeChief) clearLocalFinanceData(farmId,currentUserUid,capacity);
        if (canReadFinanceExpenseCollections(capacity)) {
            listenToExpenseRecords(financeChief, currentUserUid);
            listenToExpenseCategories();
            listenToRecurringTemplates(financeChief, capacity);
            listenToExpensePayments(financeChief,currentUserUid);
            if (!financeChief) requeueUnsyncedExpenseRecords(currentUserUid);
        }
        String supervisorArea = com.afrinuts.farmos.utils.AccessMap.supervisorArea(role, businessRoles);
        if (!financeChief) traceFinanceCache.clear();
        if (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.SUPERVISOR) {
            executor.execute(() -> purgeLocalSupervisorTaskArea(farmId, supervisorArea));
        }
        if (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OWNER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.CEO) {
            executor.execute(() -> backfillLegacySupervisorAreas(farmId));
        }
        if (currentUserUid != null && !currentUserUid.isEmpty()) listenToCurrentUser(currentUserUid);
        if (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.WORKER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.INVESTOR) return;

        if (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER) {
            qualityBatchesListener = listenToQualityBatches("rcn_quality_batches");
            kernelQualityBatchesListener = listenToQualityBatches("kernel_quality_batches");
            listenToBatchTraceability();
            listenToSuppliers();
            listenToCertifications(); listenToAudits(); listenToInspections();
            listenToVerifications(); listenToDocuments(); listenToOrganicInputs();
            listenToStageRecords(); listenToStageOne();
            return;
        }
        if (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OPERATOR
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.FORKLIFT_OPERATOR) {
            qualityBatchesListener = listenToQualityBatches("rcn_quality_batches");
            kernelQualityBatchesListener = listenToQualityBatches("kernel_quality_batches");
            listenToStageRecords(); listenToStageOne(); listenToProcessingPicks();
            return;
        }
        if (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.SUPERVISOR) {
            if (supervisorArea == null) {
                Log.w(TAG, "Supervisor has no assigned area; task and assignment listeners are disabled");
                return;
            }
            listenToTasks(supervisorArea);
            listenToAssignments(supervisorArea);
            if ("FIELD".equals(supervisorArea)) {
                listenToBlocks(); listenToSuppliers();
                listenToSupplierCommitments(); listenToSupplierInspections();
            } else {
                qualityBatchesListener = listenToQualityBatches("rcn_quality_batches");
                kernelQualityBatchesListener = listenToQualityBatches("kernel_quality_batches");
                listenToStageRecords(); listenToStageOne(); listenToProcessingPicks();
            }
            return;
        }
        if (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.FIELD_OFFICER) {
            listenToBlocks(); listenToSuppliers(); listenToSupplierCommitments(); listenToSupplierInspections();
            return;
        }

        boolean internalRole = role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OWNER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.CEO
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.COMPLIANCE_OFFICER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.MANAGER;
        if (!internalRole) return;
        listenToBlocks();
        if (financeChief) { listenToExpenses(); listenToRevenues(); listenToTraceabilityFinance(); }
        listenToTasks(null); listenToPhotos(); listenToAssignments(null);
        if (isOwner) listenToUsers();
        qualityBatchesListener = listenToQualityBatches("rcn_quality_batches");
        kernelQualityBatchesListener = listenToQualityBatches("kernel_quality_batches");
        listenToSuppliers(); listenToMasterTraceability(); listenToBatchTraceability();
        listenToCertifications(); listenToAudits(); listenToOrganicInputs();
        listenToStageRecords(); listenToStageOne();
        listenToEmployees(); listenToAttendance(); listenToInspections();
        listenToVerifications(); listenToDocuments(); listenToSupplierCommitments();
        listenToSupplierInspections(); listenToSupplierDisputes(); listenToScoreHistory();
        if (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OWNER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.CEO
                || (role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.MANAGER
                    && com.afrinuts.farmos.utils.AccessMap.canAccessPlantAsManager(businessRoles)))
            listenToProcessingPicks();
        listenToIntegrityFindings(isSupervisor, currentUserUid);
    }

    private void clearLocalFinanceData(String targetFarmId,String currentUserUid,String currentCapacity) {
        executor.execute(() -> database.runInTransaction(() -> {
            database.revenueDao().deleteAll();
            database.expenseDao().deleteAll();
            database.syncDao().deleteByEntityType("revenues");
            database.syncDao().deleteByEntityType("expenses");
            long localFarm;try{localFarm=Long.parseLong(targetFarmId);}catch(Exception ignored){localFarm=0;}String keepUid=currentUserUid==null?"":currentUserUid;
            for(RecurringTemplateEntity row:database.recurringTemplateDao().forFarm(localFarm)){
                if(row==null||row.id==null||row.id.trim().isEmpty()||row.farmId!=localFarm){Log.e(TAG,"Retaining recurring template with corrupt identity; purge refused");continue;}
                if(currentCapacity.equals(row.recorderCapacity))continue;
                java.util.List<com.afrinuts.farmos.data.local.entity.SyncEntity> queue=database.syncDao().getByStringEntity("recurring_template",row.id);
                if(!ExpenseCachePurgePolicy.mayPurge(row.synced,queue)){Log.w(TAG,"Retaining recurring template "+row.id+"; "+ExpenseCachePurgePolicy.retentionReason(row.synced,queue));continue;}
                database.recurringTemplateDao().removeLocal(localFarm,row.id);database.syncDao().deleteCompletedByStringId("recurring_template",row.id);
            }
            for(ExpenseRecordEntity row:database.expenseRecordDao().byOtherRecorders(localFarm,keepUid)) {
                try {
                    if(row==null||row.id==null||row.id.trim().isEmpty()||row.farmId!=localFarm){Log.e(TAG,"Retaining expense_record row with corrupt identity; purge refused");continue;}
                    java.util.List<com.afrinuts.farmos.data.local.entity.SyncEntity> queue=database.syncDao().getByStringEntity("expense_record",row.id);
                    if(!ExpenseCachePurgePolicy.mayPurge(row.synced,queue)){Log.w(TAG,"Retaining expense_record "+row.id+"; "+ExpenseCachePurgePolicy.retentionReason(row.synced,queue));continue;}
                    database.expenseRecordDao().deleteById(localFarm,row.id);
                    database.syncDao().deleteCompletedByStringId("expense_record",row.id);
                } catch(Exception purgeError) { Log.e(TAG,"Retaining expense_record "+(row==null?"<null>":row.id)+"; purge check failed",purgeError); }
            }
            for(ExpensePaymentEntity row:database.expensePaymentDao().forFarm(localFarm)) {
                try {
                    if(row==null||row.id==null||row.id.trim().isEmpty()||row.farmId!=localFarm){Log.e(TAG,"Retaining expense_payment row with corrupt identity; purge refused");continue;}
                    if(currentUserUid!=null&&currentUserUid.equals(row.recordedByUid))continue;
                    ExpenseRecordEntity parent=database.expenseRecordDao().get(localFarm,row.expenseId);if(parent!=null&&currentUserUid!=null&&currentUserUid.equals(parent.recorderUid))continue;
                    java.util.List<com.afrinuts.farmos.data.local.entity.SyncEntity> queue=database.syncDao().getByStringEntity("expense_payment",row.id);
                    if(!ExpenseCachePurgePolicy.mayPurge(row.synced,queue)){Log.w(TAG,"Retaining expense_payment "+row.id+"; "+ExpenseCachePurgePolicy.retentionReason(row.synced,queue));continue;}
                    database.expensePaymentDao().deleteById(localFarm,row.id);
                    database.syncDao().deleteCompletedByStringId("expense_payment",row.id);
                } catch(Exception purgeError) { Log.e(TAG,"Retaining expense_payment "+(row==null?"<null>":row.id)+"; purge check failed",purgeError); }
            }
            for (BatchTraceabilityEntity trace : database.batchTraceabilityDao().getAll()) {
                trace.setBuyer(null); trace.setDestination(null); trace.setRevenueId(null);
                trace.setPricePerKg(0); trace.setTotalAmount(0);
                database.batchTraceabilityDao().update(trace);
            }
            for (MasterBatchTraceabilityEntity master : database.masterTraceabilityDao().getAll()) {
                master.setBuyer(null); master.setDestination(null);
                master.setShipmentName("Master shipment");
                database.masterTraceabilityDao().update(master);
            }
        }));
    }

    private void listenToTraceabilityFinance() {
        traceabilityFinanceListener = db.collection("farms").document(farmId)
                .collection("traceability_finance").addSnapshotListener((snapshots, error) -> {
                    if (error != null) { Log.e(TAG, "Traceability finance listener failed", error); return; }
                    if (snapshots == null) return;
                    for (DocumentChange change : snapshots.getDocumentChanges()) {
                        DocumentSnapshot doc = change.getDocument();
                        String kind = doc.getString("kind");
                        long id;
                        try { id = Long.parseLong(doc.getString("traceId")); }
                        catch (Exception ignored) { continue; }
                        String key = kind + ":" + id;
                        if (change.getType() == DocumentChange.Type.REMOVED) traceFinanceCache.remove(key);
                        else traceFinanceCache.put(key, doc.getData() == null ? new HashMap<>() : doc.getData());
                        executor.execute(() -> mergeCachedTraceFinance(kind, id));
                    }
                });
    }

    private void mergeCachedTraceFinance(String kind, long id) {
        Map<String, Object> finance = traceFinanceCache.get(kind + ":" + id);
        if (finance == null) return;
        if ("batch".equals(kind)) {
            BatchTraceabilityEntity local = database.batchTraceabilityDao().getById(id);
            if (local == null) return;
            local.setBuyer((String) finance.get("buyer"));
            local.setDestination((String) finance.get("destination"));
            local.setPricePerKg(numberValue(finance.get("pricePerKg")));
            local.setTotalAmount(numberValue(finance.get("totalAmount")));
            Object revenueId = finance.get("revenueId");
            local.setRevenueId(revenueId instanceof Number ? ((Number) revenueId).longValue() : null);
            database.batchTraceabilityDao().update(local);
        } else if ("master".equals(kind)) {
            MasterBatchTraceabilityEntity local = database.masterTraceabilityDao().getById(id);
            if (local == null) return;
            local.setBuyer((String) finance.get("buyer"));
            local.setDestination((String) finance.get("destination"));
            if (finance.get("shipmentName") instanceof String) local.setShipmentName((String) finance.get("shipmentName"));
            database.masterTraceabilityDao().update(local);
        }
    }

    private double numberValue(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : 0;
    }

    /**
     * Stop all listeners (call in onDestroy)
     */
    public void stopListening() {
        listeningKey = null;
        traceFinanceCache.clear();
        warehouseReadSync.stop();
        if (blocksListener != null) blocksListener.remove();
        if (expensesListener != null) expensesListener.remove();
        if (expenseRecordsListener != null) expenseRecordsListener.remove();
        if (expensePaymentsListener != null) expensePaymentsListener.remove();
        if (expenseCategoriesListener != null) expenseCategoriesListener.remove();
        if (recurringTemplatesListener != null) recurringTemplatesListener.remove();
        if (revenuesListener != null) revenuesListener.remove();
        if (tasksListener != null) tasksListener.remove();
        if (photosListener != null) photosListener.remove();
        if (usersListener != null) usersListener.remove();
        if (currentUserListener != null) currentUserListener.remove();
        if (assignmentsListener != null) assignmentsListener.remove();
        if (qualityBatchesListener != null) qualityBatchesListener.remove();
        if (kernelQualityBatchesListener != null) kernelQualityBatchesListener.remove();
        if (suppliersListener != null) suppliersListener.remove();
        if (batchTraceabilityListener != null) batchTraceabilityListener.remove();
        if (masterTraceabilityListener != null) masterTraceabilityListener.remove();
        if (traceabilityFinanceListener != null) traceabilityFinanceListener.remove();
        if (certificationsListener != null) certificationsListener.remove();
        if (auditsListener != null) auditsListener.remove();
        if (organicInputsListener != null) organicInputsListener.remove();
        if (stageRecordsListener != null) stageRecordsListener.remove();
        if (stageOneListener != null) stageOneListener.remove();
        if (processingPicksListener != null) processingPicksListener.remove();
        if (employeesListener != null) employeesListener.remove();
        if (attendanceListener != null) attendanceListener.remove();
        if (inspectionsListener != null) inspectionsListener.remove();
        if (verificationsListener != null) verificationsListener.remove();
        if (documentsListener != null) documentsListener.remove();
        if (supplierCommitmentsListener != null) supplierCommitmentsListener.remove();
        if (supplierInspectionsListener != null) supplierInspectionsListener.remove();
        if (supplierDisputesListener != null)     supplierDisputesListener.remove();
        if (scoreHistoryListener != null)         scoreHistoryListener.remove();
        if (integrityFindingsListener != null)    integrityFindingsListener.remove();


        Log.d(TAG, "All Firestore listeners stopped");
    }

    public boolean isRemoteUpdate() {
        return isApplyingRemoteUpdate;
    }

    // ========================================
    // BLOCKS LISTENER with Conflict Resolution
    // ========================================

    private void listenToBlocks() {
        blocksListener = db.collection("farms")
                .document(farmId)
                .collection("blocks")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Blocks listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            BlockEntity remoteBlock = EntityMapper.fromFirestoreBlock(dc.getDocument());
                            if (remoteBlock == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // Get local version
                                    BlockEntity localBlock = database.blockDao().getBlockById(remoteBlock.getId());

                                    isApplyingRemoteUpdate = true;

                                    if (localBlock == null) {
                                        Log.d(TAG, "New block from Firestore: " + remoteBlock.getBlockName());
                                        database.blockDao().insert(remoteBlock);
                                    } else {
                                        if (remoteBlock.getUpdatedAt() > localBlock.getUpdatedAt()) {
                                            Log.d(TAG, "Updating block (remote newer) ID=" + remoteBlock.getId()
                                                    + " local=" + localBlock.getUpdatedAt()
                                                    + " remote=" + remoteBlock.getUpdatedAt());
                                            database.blockDao().update(remoteBlock);
                                        } else {
                                            Log.d(TAG, "Skipping block (local newer) ID=" + remoteBlock.getId()
                                                    + " local=" + localBlock.getUpdatedAt()
                                                    + " remote=" + remoteBlock.getUpdatedAt());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    break;

                                case REMOVED:
                                    Log.d(TAG, "Block removed from Firestore: " + remoteBlock.getBlockName());
                                    database.blockDao().delete(remoteBlock);
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "Blocks listener registered");
    }

    private boolean canReadFinanceExpenseCollections(String capacity){return "OWNER".equals(capacity)||"CEO".equals(capacity)||"CFO".equals(capacity)||"COMMERCIAL_DIRECTOR".equals(capacity)||"COMPLIANCE_HR".equals(capacity)||"FARM_DIRECTOR".equals(capacity)||"NDC_MANAGER".equals(capacity);}

    private long expenseFarmId(){try{return Long.parseLong(farmId);}catch(Exception ignored){return 0;}}

    private void listenToExpenseRecords(boolean chief,String uid){
        if(!chief&&(uid==null||uid.isEmpty())){Log.w(TAG,"Skipping scoped expense-record listener without a user UID");return;}
        Query query=db.collection(COLLECTION_FARMS).document(farmId).collection("expense_records");
        if(!chief)query=query.whereEqualTo("recorderUid",uid);
        final String recorderUid=uid==null?"":uid;final long farm=expenseFarmId();
        expenseRecordsListener=query.addSnapshotListener((snapshots,error)->{
            if(error!=null){Log.e(TAG,"Expense-record listener failed for "+(chief?"chief":"scoped recorder"),error);return;}if(snapshots==null)return;
            executor.execute(()->{boolean changed=false;java.util.Set<String> serverIds=new java.util.HashSet<>();for(DocumentSnapshot doc:snapshots.getDocuments())serverIds.add(doc.getId());for(DocumentChange change:snapshots.getDocumentChanges()){DocumentSnapshot doc=change.getDocument();if(change.getType()==DocumentChange.Type.REMOVED){Log.w(TAG,"Ignoring REMOVED expense_record event; server records are immutable to delete: "+doc.getId());continue;}ExpenseRecordEntity remote=ExpenseFirestoreMapper.record(doc,farm);if(remote==null)continue;maybeRequeueMissingExpenseFields(doc,remote,recorderUid,farm);ExpenseRecordEntity local=database.expenseRecordDao().get(farm,remote.id);if(local==null){database.expenseRecordDao().save(remote);changed=true;continue;}boolean advanced=ExpenseRecordReconciler.serverAdvanced(local,remote);if(advanced){database.expenseRecordDao().save(ExpenseRecordReconciler.adopt(local,remote));completeExpenseSyncRows("expense_record",remote.id);changed=true;Log.i(TAG,"Adopted advanced server expense state="+remote.state+" id="+remote.id+" and closed stale local sync rows");continue;}if(hasOpenExpenseSync("expense_record",remote.id))continue;if(remote.updatedAt>local.updatedAt){database.expenseRecordDao().save(ExpenseRecordReconciler.adopt(local,remote));changed=true;}}
                if(!chief&&!snapshots.getMetadata().isFromCache())requeueLocalExpensesMissingFromServer(recorderUid,farm,serverIds);
                if(changed)ExpensesScreen.refreshVisible(farm);
            });
        });
    }

    private void listenToExpensePayments(boolean chief,String uid){
        final long farm=expenseFarmId();Query payments=db.collection(COLLECTION_FARMS).document(farmId).collection("expense_payments");if(!chief)payments=payments.whereEqualTo("expenseRecorderUid",uid);expensePaymentsListener=payments.addSnapshotListener((snapshots,error)->{
            if(error!=null){Log.e(TAG,"Expense-payment listener failed",error);return;}if(snapshots==null)return;
            executor.execute(()->{boolean changed=false;for(DocumentChange dc:snapshots.getDocumentChanges()){DocumentSnapshot doc=dc.getDocument();if(dc.getType()==DocumentChange.Type.REMOVED){Log.w(TAG,"Ignoring REMOVED expense_payment event: "+doc.getId());continue;}ExpensePaymentEntity remote=ExpenseFirestoreMapper.payment(doc,farm);if(remote==null)continue;ExpensePaymentEntity local=database.expensePaymentDao().get(farm,remote.id);if(local==null){database.expensePaymentDao().save(remote);changed=true;}else if(remote.updatedAt>local.updatedAt||(!remote.reversalOfId.isEmpty()&&local.reversalOfId.isEmpty())||!remote.kind.equals(local.kind)){database.expensePaymentDao().save(remote);completeExpenseSyncRows("expense_payment",remote.id);changed=true;}}if(changed)ExpensesScreen.refreshVisible(farm);});
        });
    }

    private void listenToExpenseCategories(){
        final long farm=expenseFarmId();expenseCategoriesListener=db.collection(COLLECTION_FARMS).document(farmId).collection("expense_categories").addSnapshotListener((snapshots,error)->{
            if(error!=null){Log.e(TAG,"Expense-category listener failed",error);return;}if(snapshots==null)return;
            executor.execute(()->{boolean changed=false;for(DocumentChange dc:snapshots.getDocumentChanges()){if(dc.getType()==DocumentChange.Type.REMOVED){Log.w(TAG,"Ignoring REMOVED expense_category event: "+dc.getDocument().getId());continue;}ExpenseCategoryEntity remote=ExpenseFirestoreMapper.category(dc.getDocument(),farm);if(remote==null)continue;database.expenseCategoryDao().saveAll(Collections.singletonList(remote));changed=true;}if(changed)ExpensesScreen.refreshVisible(farm);});
        });
    }

    /** Chiefs manage the collection; scoped recorders download only their role's templates. */
    private void listenToRecurringTemplates(boolean chief, String capacity) {
        Query query = db.collection(COLLECTION_FARMS).document(farmId).collection("recurring_expenses");
        if (!chief) query = query.whereEqualTo("recorderCapacity", capacity);
        final long farm = expenseFarmId();
        recurringTemplatesListener = query.addSnapshotListener((snapshots, error) -> {
            if (error != null) { Log.e(TAG, "Recurring-template listener failed for farm="+farm+" capacity="+capacity, error); ExpensesScreen.refreshVisible(farm,"",true); return; }
            if (snapshots == null) return;
            if(snapshots.getDocumentChanges().isEmpty()){ExpensesScreen.refreshVisible(farm,"",false);return;}
            String selectedChange=snapshots.getDocumentChanges().size()==1?snapshots.getDocumentChanges().get(0).getDocument().getId():"";
            executor.execute(() -> {
                for (DocumentChange change : snapshots.getDocumentChanges()) {
                    DocumentSnapshot doc = change.getDocument();
                    if (change.getType() == DocumentChange.Type.REMOVED) {
                        database.recurringTemplateDao().removeLocal(farm, doc.getId());
                        continue;
                    }
                    RecurringTemplateEntity row = recurringTemplate(doc, farm);
                    if (row != null) database.recurringTemplateDao().save(row);
                }
                ExpensesScreen.refreshVisible(farm,selectedChange,false);
            });
        });
    }

    private RecurringTemplateEntity recurringTemplate(DocumentSnapshot doc, long farm) {
        try {
            String capacity = doc.getString("recorderCapacity");
            if (capacity == null || !java.util.Arrays.asList("CEO", "CFO", "COMMERCIAL_DIRECTOR", "COMPLIANCE_HR", "FARM_DIRECTOR", "NDC_MANAGER").contains(capacity)) return null;
            RecurringTemplateEntity row = new RecurringTemplateEntity();
            row.id = doc.getId(); row.farmId = farm;
            row.title = value(doc, "title"); row.categoryKey = value(doc, "categoryKey"); row.payeeName = value(doc, "payeeName");
            row.guideAmount = longValue(doc, "guideAmount"); row.guideNote = value(doc, "guideNote"); row.frequency = value(doc, "frequency");
            row.firstDueDate = value(doc, "firstDueDate"); row.nextDueDate = value(doc, "nextDueDate"); row.endDate = value(doc, "endDate");
            row.recorderCapacity = capacity; row.allocation = value(doc, "allocation"); row.evidenceRequired = Boolean.TRUE.equals(doc.getBoolean("evidenceRequired"));
            row.contractAttachment = value(doc, "contractAttachment"); row.authorisationRef = value(doc, "authorisationRef"); row.status = value(doc, "status");
            Object history = doc.get("history"); row.historyJson = history instanceof List ? new com.google.gson.Gson().toJson(history) : "[]";
            row.lastDraftDueDate = value(doc, "lastDraftDueDate"); row.createdAt = longValue(doc, "createdAt"); row.updatedAt = longValue(doc, "updatedAt");
            row.createdByUid = value(doc, "createdByUid"); row.updatedByUid = value(doc, "updatedByUid"); row.synced = true;
            return row;
        } catch (Exception error) { Log.w(TAG, "Ignoring malformed recurring template " + doc.getId(), error); return null; }
    }

    private static String value(DocumentSnapshot doc, String field) { String value = doc.getString(field); return value == null ? "" : value; }
    private static long longValue(DocumentSnapshot doc, String field) { Long value = doc.getLong(field); return value == null ? 0 : value; }

    private void maybeRequeueMissingExpenseFields(DocumentSnapshot doc,ExpenseRecordEntity remote,String uid,long farm){
        if(uid.isEmpty()||!uid.equals(remote.recorderUid))return;
        String[] fields={"payOnApproval","paymentMethod","paymentReference","paymentValueDate","capitalTreatment"};boolean missing=false;for(String field:fields)if(!doc.contains(field)){missing=true;break;}if(!missing||hasOpenExpenseSync("expense_record",remote.id))return;
        ExpenseRecordEntity local=database.expenseRecordDao().get(farm,remote.id);if(local==null)return;
        database.syncDao().insert(new SyncEntity("expense_record",local.id,String.valueOf(farm),SyncEntity.SyncAction.UPDATE));Log.i(TAG,"Queued compatibility update for older expense record "+local.id);SyncManager.getInstance(appContext).triggerAutoSync();
    }

    private boolean hasOpenExpenseSync(String entityType,String id){for(SyncEntity row:database.syncDao().getByStringEntity(entityType,id))if(row.getStatus()==SyncEntity.SyncStatus.PENDING||row.getStatus()==SyncEntity.SyncStatus.SYNCING||row.getStatus()==SyncEntity.SyncStatus.FAILED)return true;return false;}

    private void completeExpenseSyncRows(String entityType,String id){for(SyncEntity row:database.syncDao().getByStringEntity(entityType,id)){if(row.getStatus()!=SyncEntity.SyncStatus.COMPLETED){row.setStatus(SyncEntity.SyncStatus.COMPLETED);row.setErrorMessage(null);database.syncDao().update(row);}}}

    private void requeueLocalExpensesMissingFromServer(String uid,long farm,Set<String> serverIds){
        if(uid==null||uid.isEmpty())return;boolean queued=false;
        for(ExpenseRecordEntity row:database.expenseRecordDao().byRecorder(farm,uid)){
            if(serverIds.contains(row.id)||!("DRAFT".equals(row.state)||"SUBMITTED".equals(row.state)))continue;
            queued|=queueMissingLocalExpense(row,farm);
        }
        if(queued)SyncManager.getInstance(appContext).triggerAutoSync();
    }

    private boolean queueMissingLocalExpense(ExpenseRecordEntity row,long farm){
        List<SyncEntity> existing=database.syncDao().getByStringEntity("expense_record",row.id);boolean active=false,failed=false;
        for(SyncEntity item:existing){if(item.getStatus()==SyncEntity.SyncStatus.PENDING||item.getStatus()==SyncEntity.SyncStatus.SYNCING)active=true;if(item.getStatus()==SyncEntity.SyncStatus.FAILED)failed=true;}
        if(active)return false;
        // Failed CREATE/UPDATE entries from older builds can be retried for a
        // local row that has never synced. Replace them with one CREATE.
        if(failed)database.syncDao().deleteByStringId("expense_record",row.id);
        database.syncDao().insert(new SyncEntity("expense_record",row.id,String.valueOf(farm),SyncEntity.SyncAction.CREATE));
        Log.i(TAG,"Queued local expense for server sync");return true;
    }

    private void requeueUnsyncedExpenseRecords(String uid){
        if(uid==null||uid.isEmpty())return;final long farm=expenseFarmId();executor.execute(()->{boolean queued=false;
            for(ExpenseRecordEntity row:database.expenseRecordDao().unsyncedByRecorder(farm,uid))
                if("DRAFT".equals(row.state)||"SUBMITTED".equals(row.state))queued|=queueMissingLocalExpense(row,farm);
            if(queued)SyncManager.getInstance(appContext).triggerAutoSync();
        });
    }

    // ========================================
    // LEGACY expenses listener with Conflict Resolution
    // ========================================

    private void listenToExpenses() {
        expensesListener = db.collection("farms")
                .document(farmId)
                .collection("expenses")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Expenses listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            ExpenseEntity remoteExpense = EntityMapper.fromFirestoreExpense(dc.getDocument());
                            if (remoteExpense == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // ✅ Check if batch/supplier exists before inserting
                                    if (remoteExpense.getBatchId() != null && remoteExpense.getBatchId() > 0) {
                                        QualityBatchEntity batch = database.qualityBatchDao()
                                                .getBatchById(remoteExpense.getBatchId());
                                        if (batch == null) {
                                            Log.w(TAG, "⚠️ Skipping expense - batch " + remoteExpense.getBatchId() +
                                                    " not found in local DB. Will sync later.");
                                            // Queue for later processing or skip for now
                                            continue;
                                        }
                                    }

                                    if (remoteExpense.getSupplierId() != null && remoteExpense.getSupplierId() > 0) {
                                        SupplierEntity supplier = database.supplierDao()
                                                .getSupplierById(remoteExpense.getSupplierId());
                                        if (supplier == null) {
                                            Log.w(TAG, "⚠️ Skipping expense - supplier " + remoteExpense.getSupplierId() +
                                                    " not found in local DB. Will sync later.");
                                            queuePendingSupplierRecord(pendingExpenseIds, pendingExpenseSuppliers,
                                                    dc.getDocument().getId(), remoteExpense.getSupplierId());
                                            continue;
                                        }
                                    }

                                    ExpenseEntity localExpense = database.expenseDao().getExpenseById(remoteExpense.getId());

                                    isApplyingRemoteUpdate = true;

                                    if (localExpense == null) {
                                        database.expenseDao().insert(remoteExpense);
                                        Log.d(TAG, "✅ New expense: " + remoteExpense.getId() +
                                                " (Batch: " + remoteExpense.getBatchNumber() +
                                                ", Supplier: " + remoteExpense.getSupplierName() + ")");
                                    } else {
                                        if (remoteExpense.getUpdatedAt() > localExpense.getUpdatedAt()) {
                                            database.expenseDao().update(remoteExpense);
                                            Log.d(TAG, "📝 Updated expense (remote newer): " + remoteExpense.getId());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped expense (local newer): " + remoteExpense.getId());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    break;

                                case REMOVED:
                                    database.expenseDao().delete(remoteExpense);
                                    Log.d(TAG, "❌ Expense deleted: " + remoteExpense.getId());
                                    break;
                            }
                        }
                    });
                });
    }

    // ========================================
    // REVENUES LISTENER with Conflict Resolution
    // ========================================

    private void listenToRevenues() {
        revenuesListener = db.collection("farms")
                .document(farmId)
                .collection("revenues")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Revenues listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            RevenueEntity remoteRevenue = EntityMapper.fromFirestoreRevenue(dc.getDocument());
                            if (remoteRevenue == null) continue;

                            // ✅ First ensure the farm exists
                            FarmEntity farm = database.farmDao().getFarmById(remoteRevenue.getFarmId());
                            if (farm == null) {
                                Log.w(TAG, "⚠️ Skipping revenue " + remoteRevenue.getId() +
                                        " - farm " + remoteRevenue.getFarmId() + " not found");
                                // Create default farm if it's farm 1
                                if (remoteRevenue.getFarmId() == 1) {
                                    createDefaultFarm();
                                }
                                continue;
                            }

                            // ✅ Check if batch/supplier exists before inserting
                            if (remoteRevenue.getBatchId() != null && remoteRevenue.getBatchId() > 0) {
                                QualityBatchEntity batch = database.qualityBatchDao()
                                        .getBatchById(remoteRevenue.getBatchId());
                                if (batch == null) {
                                    Log.w(TAG, "⚠️ Skipping revenue - batch " + remoteRevenue.getBatchId() +
                                            " not found in local DB. Will sync later.");
                                    continue;
                                }
                            }

                            if (remoteRevenue.getSupplierId() != null && remoteRevenue.getSupplierId() > 0) {
                                SupplierEntity supplier = database.supplierDao()
                                        .getSupplierById(remoteRevenue.getSupplierId());
                                if (supplier == null) {
                                    Log.w(TAG, "⚠️ Skipping revenue - supplier " + remoteRevenue.getSupplierId() +
                                            " not found in local DB. Will sync later.");
                                    queuePendingSupplierRecord(pendingRevenueIds, pendingRevenueSuppliers,
                                            dc.getDocument().getId(), remoteRevenue.getSupplierId());
                                    continue;
                                }
                            }

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    RevenueEntity localRevenue = database.revenueDao().getRevenueById(remoteRevenue.getId());

                                    isApplyingRemoteUpdate = true;

                                    if (localRevenue == null) {
                                        try {
                                            database.revenueDao().insert(remoteRevenue);
                                            Log.d(TAG, "✅ New revenue: " + remoteRevenue.getId() +
                                                    " (Batch: " + remoteRevenue.getBatchNumber() +
                                                    ", Supplier: " + remoteRevenue.getSupplierName() + ")");
                                        } catch (Exception e) {
                                            Log.e(TAG, "Error inserting revenue", e);
                                        }
                                    } else {
                                        if (remoteRevenue.getUpdatedAt() > localRevenue.getUpdatedAt()) {
                                            database.revenueDao().update(remoteRevenue);
                                            Log.d(TAG, "📝 Updated revenue (remote newer): " + remoteRevenue.getId());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped revenue (local newer): " + remoteRevenue.getId());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    break;

                                case REMOVED:
                                    database.revenueDao().delete(remoteRevenue);
                                    Log.d(TAG, "❌ Revenue deleted: " + remoteRevenue.getId());
                                    break;
                            }
                        }
                    });
                });
    }

    private void createDefaultFarm() {
        executor.execute(() -> {
            FarmEntity farm = new FarmEntity(
                    "AfriNuts Odienné",
                    "Odienné, Côte d'Ivoire",
                    35.0,
                    35.0,
                    100,
                    null
            );
            farm.setId(1);
            database.farmDao().insert(farm);
            Log.d(TAG, "Created default farm with ID: 1");
        });
    }

    private void purgeLocalSupervisorTaskArea(String listeningFarmId, String area) {
        try {
            long numericFarmId = Long.parseLong(listeningFarmId);
            database.runInTransaction(() -> {
                if (area == null) {
                    database.taskDao().deleteAllForFarm(numericFarmId);
                    database.taskAssignmentDao().deleteAllForFarm(numericFarmId);
                } else {
                    database.taskAssignmentDao().backfillLocalAssignmentAreasFromTasks(numericFarmId, area);
                    database.taskDao().deleteTasksOutsideWorkArea(numericFarmId, area);
                    database.taskAssignmentDao().deleteAssignmentsOutsideWorkArea(numericFarmId, area);
                }
            });
            Log.i(TAG, "Purged local task cache to supervisor area=" + area);
        } catch (Exception e) {
            Log.e(TAG, "Could not scope local task cache for supervisor", e);
        }
    }

    /** Idempotently stamps legacy missing task areas and derives assignment areas from their parents. */
    private void backfillLegacySupervisorAreas(String listeningFarmId) {
        try {
            List<DocumentSnapshot> taskDocs = Tasks.await(db.collection("farms")
                    .document(listeningFarmId).collection("tasks").get()).getDocuments();
            Map<String, String> taskAreas = new HashMap<>();
            List<Map.Entry<DocumentSnapshot, String>> taskUpdates = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (DocumentSnapshot doc : taskDocs) {
                String area = doc.getString("workArea");
                if (area == null || area.trim().isEmpty()) {
                    area = "FIELD";
                    taskUpdates.add(new java.util.AbstractMap.SimpleEntry<>(doc, area));
                } else area = area.trim().toUpperCase(java.util.Locale.ROOT);
                if ("FIELD".equals(area) || "NDC".equals(area)) taskAreas.put(doc.getId(), area);
            }
            int taskCount = commitAreaUpdates(taskUpdates, now);
            for (Map.Entry<DocumentSnapshot, String> update : taskUpdates) {
                TaskEntity local = EntityMapper.fromFirestoreTask(update.getKey());
                if (local != null) {
                    local.setWorkArea(update.getValue());
                    long old = update.getKey().getLong("updatedAt") == null ? 0 : update.getKey().getLong("updatedAt");
                    local.setUpdatedAt(Math.max(now, old + 1));
                    database.taskDao().insertOrUpdate(local);
                }
            }

            List<DocumentSnapshot> assignmentDocs = Tasks.await(db.collection("farms").document(listeningFarmId)
                    .collection("task_assignments").get()).getDocuments();
            List<Map.Entry<DocumentSnapshot, String>> assignmentUpdates = new ArrayList<>();
            for (DocumentSnapshot doc : assignmentDocs) {
                Long taskId = doc.getLong("taskId");
                String parentArea = taskId == null ? null : taskAreas.get(String.valueOf(taskId));
                if (parentArea == null) continue;
                String assignedArea = doc.getString("workArea");
                if (!parentArea.equals(assignedArea == null ? "" : assignedArea.trim().toUpperCase(java.util.Locale.ROOT))) {
                    assignmentUpdates.add(new java.util.AbstractMap.SimpleEntry<>(doc, parentArea));
                }
            }
            int assignmentCount = commitAreaUpdates(assignmentUpdates, now);
            long numericFarmId = Long.parseLong(listeningFarmId);
            database.runInTransaction(() -> {
                database.taskAssignmentDao().backfillLocalAssignmentAreasFromTasks(numericFarmId, "FIELD");
                database.taskAssignmentDao().backfillLocalAssignmentAreasFromTasks(numericFarmId, "NDC");
                for (Map.Entry<DocumentSnapshot, String> update : assignmentUpdates) {
                    TaskAssignmentHistoryEntity local = EntityMapper.fromFirestoreAssignment(update.getKey());
                    if (local != null) {
                        local.setWorkArea(update.getValue());
                        long old = update.getKey().getLong("updatedAt") == null ? 0 : update.getKey().getLong("updatedAt");
                        local.setUpdatedAt(Math.max(now, old + 1));
                        database.taskAssignmentDao().insertOrUpdate(local);
                    }
                }
            });
            Log.i(TAG, "Supervisor area backfill: tasks stamped=" + taskCount + ", assignments stamped=" + assignmentCount);
        } catch (Exception e) {
            Log.e(TAG, "Legacy supervisor area backfill failed", e);
        }
    }

    private int commitAreaUpdates(List<Map.Entry<DocumentSnapshot, String>> updates, long now) throws Exception {
        int committed = 0;
        for (int start = 0; start < updates.size(); start += 450) {
            WriteBatch batch = db.batch();
            int end = Math.min(updates.size(), start + 450);
            for (int i = start; i < end; i++) {
                DocumentSnapshot doc = updates.get(i).getKey();
                Long old = doc.getLong("updatedAt");
                Map<String, Object> fields = new HashMap<>();
                fields.put("workArea", updates.get(i).getValue());
                fields.put("updatedAt", Math.max(now, (old == null ? 0 : old) + 1));
                batch.update(doc.getReference(), fields);
            }
            Tasks.await(batch.commit());
            committed += end - start;
        }
        return committed;
    }

    // ========================================
    // TASKS LISTENER with Conflict Resolution
    // ========================================

    private void listenToTasks(String scopedArea) {
        Query query = db.collection("farms")
                .document(farmId)
                .collection("tasks");
        if (scopedArea != null) query = query.whereEqualTo("workArea", scopedArea);
        tasksListener = query.addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Tasks listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            try {
                                // Add null check for document
                                if (dc.getDocument() == null) {
                                    Log.e(TAG, "Document is null in tasks listener");
                                    continue;
                                }

                                TaskEntity remoteTask = EntityMapper.fromFirestoreTask(dc.getDocument());
                                if (remoteTask == null) {
                                    Log.e(TAG, "Failed to map task from Firestore document: " + dc.getDocument().getId());
                                    continue;
                                }

                                // Validate required fields
                                if (remoteTask.getId() <= 0) {
                                    Log.e(TAG, "Task has invalid ID: " + remoteTask.getId());
                                    continue;
                                }

                                if (remoteTask.getFarmId() <= 0) {
                                    Log.e(TAG, "Task has invalid farmId: " + remoteTask.getFarmId());
                                    continue;
                                }

                                switch (dc.getType()) {
                                    case ADDED:
                                    case MODIFIED:
                                        TaskEntity localTask = null;
                                        try {
                                            localTask = database.taskDao().getTaskById(remoteTask.getId());
                                        } catch (Exception e) {
                                            Log.e(TAG, "Error getting local task: " + remoteTask.getId(), e);
                                        }

                                        isApplyingRemoteUpdate = true;

                                        try {
                                            if (localTask == null) {
                                                database.taskDao().insertTask(remoteTask);
                                                Log.d(TAG, "➕ New task synced: " + remoteTask.getTitle());
                                            } else {
                                                if (remoteTask.getUpdatedAt() > localTask.getUpdatedAt()) {
                                                    database.taskDao().updateTask(remoteTask);
                                                    Log.d(TAG, "Updated task (remote newer): " + remoteTask.getTitle());
                                                } else {
                                                    Log.d(TAG, "Skipped task (local newer): " + remoteTask.getTitle());
                                                }
                                            }
                                        } catch (Exception e) {
                                            Log.e(TAG, "Error applying task update: " + remoteTask.getId(), e);
                                        } finally {
                                            isApplyingRemoteUpdate = false;
                                        }
                                        break;

                                    case REMOVED:
                                        try {
                                            if (TaskSyncRetentionPolicy.shouldRetain(
                                                    database.syncDao().getByEntity("tasks", remoteTask.getId()))) {
                                                Log.w(TAG, "Keeping task " + remoteTask.getId()
                                                        + " locally because its create/update is still queued");
                                                break;
                                            }
                                            TaskEntity taskToDelete = database.taskDao().getTaskById(remoteTask.getId());
                                            if (taskToDelete != null) {
                                                database.taskDao().deleteTask(taskToDelete);
                                                Log.d(TAG, "Task deleted: " + remoteTask.getTitle());
                                            }
                                        } catch (Exception e) {
                                            Log.e(TAG, "Error deleting task: " + remoteTask.getId(), e);
                                        }
                                        break;
                                }
                            } catch (Exception e) {
                                Log.e(TAG, "Unhandled exception in tasks listener", e);
                            }
                        }
                    });
                });
    }

    // ========================================
    // PHOTOS LISTENER with Conflict Resolution
    // ========================================

    private void listenToPhotos() {
        photosListener = db.collection("farms")
                .document(farmId)
                .collection("photos")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "❌ Photos listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    Log.d(TAG, "📸 Photos listener received " + snapshots.size() + " changes");

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            PhotoEntity remotePhoto = EntityMapper.fromFirestorePhoto(dc.getDocument());
                            if (remotePhoto == null) continue;

                            // ✅ Ensure farm exists
                            FarmEntity farm = database.farmDao().getFarmById(remotePhoto.getFarmId());
                            if (farm == null) {
                                Log.w(TAG, "⚠️ Skipping photo " + remotePhoto.getId() +
                                        " - farm " + remotePhoto.getFarmId() + " not found");
                                if (remotePhoto.getFarmId() == 1) {
                                    createDefaultFarm();
                                }
                                continue;
                            }

                            // ✅ Ensure block exists if applicable
                            if (remotePhoto.getBlockId() != null) {
                                BlockEntity block = database.blockDao().getBlockById(remotePhoto.getBlockId());
                                if (block == null) {
                                    Log.w(TAG, "⚠️ Skipping photo " + remotePhoto.getId() +
                                            " - block " + remotePhoto.getBlockId() + " not found");
                                    continue;
                                }
                            }

                            // Defensive log at the start of the loop to detect stuck processing
                            Log.d(TAG, "Processing photo change: " + dc.getType() + " ID=" + remotePhoto.getId());

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    PhotoEntity localPhoto = database.photoDao().getPhotoById(remotePhoto.getId());

                                    isApplyingRemoteUpdate = true;
                                    try {
                                        if (localPhoto == null) {
                                            database.photoDao().insert(remotePhoto);
                                            Log.d(TAG, "➕ New photo synced: " + remotePhoto.getId());
                                        } else {
                                            if (remotePhoto.getUpdatedAt() > localPhoto.getUpdatedAt()) {
                                                database.photoDao().update(remotePhoto);
                                                Log.d(TAG, "📝 Updated photo: " + remotePhoto.getId());
                                            } else {
                                                Log.d(TAG, "⏭️ Skipped older photo: " + remotePhoto.getId());
                                            }
                                        }
                                    } catch (Exception e) {
                                        Log.e(TAG, "❌ Error processing photo sync: " + remotePhoto.getId(), e);
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    break;

                                case REMOVED:
                                    database.photoDao().delete(remotePhoto);
                                    Log.d(TAG, "❌ Photo deleted: " + remotePhoto.getId());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Photos listener registered for farms/" + farmId + "/photos");
    }

    // ========================================
    // USERS LISTENER with Conflict Resolution
    // ========================================

    private void listenToUsers() {
        usersListener = db.collection("users")
                .whereEqualTo("farmId", farmId)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Users listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            UserEntity remoteUser = EntityMapper.fromFirestoreUser(dc.getDocument());
                            if (remoteUser == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // ✅ Only sync if user already exists locally
                                    UserEntity existing = database.userDao().getUserByUid(remoteUser.getUid());

                                    isApplyingRemoteUpdate = true;
                                    try {
                                        if (existing != null) {
                                            // Update the full remote profile while preserving local-only credentials and ID.
                                            remoteUser.setLocalId(existing.getLocalId());
                                            remoteUser.setPasswordHash(existing.getPasswordHash());
                                            remoteUser.setPinHash(existing.getPinHash());
                                            database.userDao().update(remoteUser);
                                            Log.d(TAG, "📝 Updated user from Firestore: " + remoteUser.getName());
                                        } else {
                                            Log.w(TAG, "⚠️ User not in local DB, skipping sync: " + remoteUser.getUid());
                                            // ❌ NO INSERT - user must be created by owner only
                                        }
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    break;

                                case REMOVED:
                                    UserEntity userToDelete = database.userDao().getUserByUid(remoteUser.getUid());
                                    if (userToDelete != null) {
                                        database.userDao().delete(userToDelete);
                                        Log.d(TAG, "❌ User deleted from Firestore: " + remoteUser.getName());
                                    }
                                    break;
                            }
                        }
                    });
                });
    }

    private void listenToCurrentUser(String uid) {
        if (currentUserListener != null) currentUserListener.remove();
        currentUserListener = db.collection("users")
                .document(uid)
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Current user listener failed", error);
                        return;
                    }
                    if (snapshot == null || !snapshot.exists()) {
                        Log.w(TAG, "Current user document missing: " + uid);
                        return;
                    }
                    executor.execute(() -> {
                        UserEntity remoteUser = EntityMapper.fromFirestoreUser(snapshot);
                        if (remoteUser == null) return;
                        UserEntity existing = database.userDao().getUserByUid(remoteUser.getUid());
                        if (existing == null) {
                            Log.w(TAG, "Current user not in local DB, skipping sync: " + remoteUser.getUid());
                            return;
                        }
                        isApplyingRemoteUpdate = true;
                        try {
                            remoteUser.setLocalId(existing.getLocalId());
                            remoteUser.setPasswordHash(existing.getPasswordHash());
                            remoteUser.setPinHash(existing.getPinHash());
                            database.userDao().update(remoteUser);
                            Log.d(TAG, "Updated current user from Firestore: " + remoteUser.getName());
                        } finally {
                            isApplyingRemoteUpdate = false;
                        }
                    });
                });
    }

    // ========================================
    // SUPPLIERS LISTENER
    // ========================================

    private void listenToSuppliers() {
        suppliersListener = db.collection("farms")
                .document(farmId)
                .collection("suppliers")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Suppliers listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            SupplierEntity remoteSupplier =
                                    EntityMapper.fromFirestoreSupplier(dc.getDocument());
                            if (remoteSupplier == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    SupplierEntity localSupplier =
                                            database.supplierDao().getSupplierById(remoteSupplier.getId());

                                    isApplyingRemoteUpdate = true;

                                    if (localSupplier == null) {
                                        database.supplierDao().insert(remoteSupplier);
                                        Log.d(TAG, "➕ New supplier: " + remoteSupplier.getName()
                                                + " (id=" + remoteSupplier.getId() + ")"
                                                + " remoteUpdatedAt=" + remoteSupplier.getUpdatedAt());
                                    } else {
                                        if (remoteSupplier.getUpdatedAt() > localSupplier.getUpdatedAt()) {
                                            database.supplierDao().update(remoteSupplier);
                                            Log.d(TAG, "📥 Updated supplier: " + remoteSupplier.getName()
                                                    + " (id=" + remoteSupplier.getId() + ")"
                                                    + " remoteUpdatedAt=" + remoteSupplier.getUpdatedAt()
                                                    + " localUpdatedAt=" + localSupplier.getUpdatedAt());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped supplier (local newer): " +
                                                    remoteSupplier.getName()
                                                    + " (id=" + remoteSupplier.getId() + ")"
                                                    + " remoteUpdatedAt=" + remoteSupplier.getUpdatedAt()
                                                    + " localUpdatedAt=" + localSupplier.getUpdatedAt());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    retryPendingSupplierRecords(remoteSupplier.getId());
                                    break;

                                case REMOVED:
                                    // ✅ CASCADE DELETE: Delete all associated batches first
                                    try {
                                        // 1. Get all batches for this supplier
                                        List<QualityBatchEntity> batches = database.qualityBatchDao()
                                                .getBatchesBySupplierIdSync(remoteSupplier.getId());

                                        // Preserve batch history when a supplier is removed remotely.
                                        // 3. Delete the supplier
                                        database.supplierDao().delete(remoteSupplier);
                                        Log.d(TAG, "🗑️ Deleted supplier: " + remoteSupplier.getName() +
                                                " with " + batches.size() + " batches");

                                    } catch (Exception e) {
                                        Log.e(TAG, "Error deleting supplier and batches", e);
                                    }
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Suppliers listener registered");
    }

    private void queuePendingSupplierRecord(Set<String> pendingIds, Map<String, Long> supplierByDocumentId,
                                            String documentId, Long supplierId) {
        if (documentId == null || documentId.isEmpty() || supplierId == null || supplierId <= 0) return;
        pendingIds.add(documentId);
        supplierByDocumentId.put(documentId, supplierId);
    }

    private <T> void drainPendingSupplierRecords(Set<String> pendingIds,
                                                  Map<String, Long> supplierByDocumentId,
                                                  long arrivedSupplierId,
                                                  String collection,
                                                  Function<DocumentSnapshot, T> mapper,
                                                  ToLongFunction<T> supplierIdOf,
                                                  Consumer<T> apply) {
        List<String> toRetry = new ArrayList<>();
        for (String documentId : pendingIds) {
            Long queuedSupplierId = supplierByDocumentId.get(documentId);
            if (queuedSupplierId != null && queuedSupplierId == arrivedSupplierId) {
                toRetry.add(documentId);
            }
        }
        for (String documentId : toRetry) {
            pendingIds.remove(documentId);
            supplierByDocumentId.remove(documentId);
            Log.d(TAG, "Retrying skipped " + collection + " record " + documentId
                    + " after supplier " + arrivedSupplierId + " arrived");
            db.collection(COLLECTION_FARMS).document(farmId).collection(collection).document(documentId)
                    .get()
                    .addOnSuccessListener(document -> {
                        if (document == null || !document.exists()) {
                            Log.d(TAG, "Retried " + collection + " record " + documentId
                                    + " — document no longer exists");
                            return;
                        }
                        T remote = mapper.apply(document);
                        if (remote == null) {
                            Log.d(TAG, "Retried " + collection + " record " + documentId
                                    + " — map returned null, dropped");
                            return;
                        }
                        executor.execute(() -> {
                            long actualSupplierId = supplierIdOf.applyAsLong(remote);
                            if (actualSupplierId != arrivedSupplierId) {
                                queuePendingSupplierRecord(pendingIds, supplierByDocumentId,
                                        documentId, actualSupplierId);
                                return;
                            }
                            if (database.supplierDao().getSupplierById(actualSupplierId) == null) {
                                Log.w(TAG, "Retried " + collection + " record " + documentId
                                        + " — supplier still missing, dropped");
                                return;
                            }
                            apply.accept(remote);
                        });
                    })
                    .addOnFailureListener(e ->
                            Log.w(TAG, "Retried " + collection + " record " + documentId
                                    + " — fetch failed, dropped", e));
        }
    }

    private <T> void applyUpdatedSupplierChild(T remote,
                                                Function<T, T> localLookup,
                                                ToLongFunction<T> updatedAt,
                                                Consumer<T> insert,
                                                Consumer<T> update,
                                                String recordType) {
        T local = localLookup.apply(remote);
        isApplyingRemoteUpdate = true;
        try {
            if (local == null) {
                insert.accept(remote);
                Log.d(TAG, "➕ Retried " + recordType + " from Firestore");
            } else if (updatedAt.applyAsLong(remote) > updatedAt.applyAsLong(local)) {
                update.accept(remote);
                Log.d(TAG, "📥 Retried updated " + recordType + " from Firestore");
            }
        } catch (Exception e) {
            Log.w(TAG, "Retried " + recordType + " rejected or failed", e);
        } finally {
            isApplyingRemoteUpdate = false;
        }
    }

    private void retryPendingSupplierRecords(long supplierId) {
        processPendingBatches(supplierId);
        drainPendingSupplierRecords(pendingExpenseIds, pendingExpenseSuppliers, supplierId,
                "expenses", EntityMapper::fromFirestoreExpense, ExpenseEntity::getSupplierId, remote -> {
                    if (remote.getBatchId() != null && remote.getBatchId() > 0
                            && database.qualityBatchDao().getBatchById(remote.getBatchId()) == null) return;
                    applyUpdatedSupplierChild(remote, value -> database.expenseDao().getExpenseById(value.getId()),
                            ExpenseEntity::getUpdatedAt, value -> database.expenseDao().insert(value),
                            value -> database.expenseDao().update(value), "expense " + remote.getId());
                });
        drainPendingSupplierRecords(pendingRevenueIds, pendingRevenueSuppliers, supplierId,
                "revenues", EntityMapper::fromFirestoreRevenue, RevenueEntity::getSupplierId, remote -> {
                    if (database.farmDao().getFarmById(remote.getFarmId()) == null) return;
                    if (remote.getBatchId() != null && remote.getBatchId() > 0
                            && database.qualityBatchDao().getBatchById(remote.getBatchId()) == null) return;
                    applyUpdatedSupplierChild(remote, value -> database.revenueDao().getRevenueById(value.getId()),
                            RevenueEntity::getUpdatedAt, value -> database.revenueDao().insert(value),
                            value -> database.revenueDao().update(value), "revenue " + remote.getId());
                });
        drainPendingSupplierRecords(pendingCommitmentIds, pendingCommitmentSuppliers, supplierId,
                "supplier_commitments", EntityMapper::mapToCommitment, SupplierCommitmentEntity::getSupplierId,
                remote -> applyUpdatedSupplierChild(remote,
                        value -> database.supplierCommitmentDao().getById(value.getId()),
                        SupplierCommitmentEntity::getUpdatedAt,
                        value -> database.supplierCommitmentDao().insert(value),
                        value -> database.supplierCommitmentDao().update(value), "commitment " + remote.getId()));
        drainPendingSupplierRecords(pendingSupplierInspectionIds, pendingSupplierInspectionSuppliers, supplierId,
                "supplier_inspections", EntityMapper::mapToSupplierInspection, SupplierInspectionEntity::getSupplierId,
                remote -> applyUpdatedSupplierChild(remote,
                        value -> database.supplierInspectionDao().getById(value.getId()),
                        SupplierInspectionEntity::getUpdatedAt,
                        value -> database.supplierInspectionDao().insert(value),
                        value -> database.supplierInspectionDao().update(value), "inspection " + remote.getId()));
        drainPendingSupplierRecords(pendingDisputeIds, pendingDisputeSuppliers, supplierId,
                "supplier_disputes", EntityMapper::mapToDispute, SupplierDisputeEntity::getSupplierId,
                remote -> applyUpdatedSupplierChild(remote,
                        value -> database.supplierDisputeDao().getById(value.getId()),
                        SupplierDisputeEntity::getUpdatedAt,
                        value -> database.supplierDisputeDao().insert(value),
                        value -> database.supplierDisputeDao().update(value), "dispute " + remote.getId()));
        drainPendingSupplierRecords(pendingScoreSnapshotIds, pendingScoreSnapshotSuppliers, supplierId,
                "supplier_score_history", this::mapScoreSnapshot, SupplierScoreSnapshotEntity::getSupplierId,
                remote -> {
                    // Score snapshots are append-only; retain their insert-if-absent semantics.
                    if (database.supplierScoreSnapshotDao().getById(remote.getId()) != null) return;
                    isApplyingRemoteUpdate = true;
                    try {
                        database.supplierScoreSnapshotDao().insert(remote);
                    } catch (Exception e) {
                        Log.w(TAG, "Retried score snapshot " + remote.getId() + " rejected or failed", e);
                    } finally {
                        isApplyingRemoteUpdate = false;
                    }
                });
    }

    private SupplierScoreSnapshotEntity mapScoreSnapshot(DocumentSnapshot document) {
        SupplierScoreSnapshotEntity snapshot = EntityMapper.mapToSnapshot(document);
        if (snapshot == null) return null;
        Long id = document.getLong("id");
        if (id == null) {
            try { id = Long.parseLong(document.getId()); }
            catch (NumberFormatException ignored) { return null; }
        }
        snapshot.setId(id);
        return snapshot;
    }

    // Add this helper method
    // ========================================
// SUPPLIER COMMITMENTS LISTENER
// ========================================

    // ========================================
// SUPPLIER COMMITMENTS LISTENER
// ========================================

    private void listenToSupplierCommitments() {
        supplierCommitmentsListener = db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection("supplier_commitments")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Commitments listener failed", error);
                        return;
                    }
                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            SupplierCommitmentEntity remote =
                                    EntityMapper.mapToCommitment(dc.getDocument());
                            if (remote == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    SupplierCommitmentEntity local =
                                            database.supplierCommitmentDao().getById(remote.getId());
                                    isApplyingRemoteUpdate = true;
                                    try {
                                        if (local == null) {
                                            // 3.6: parent-existence guard
                                            if (database.supplierDao()
                                                    .getSupplierById(remote.getSupplierId()) == null) {
                                                Log.w(TAG, "Skipping commitment " + remote.getId()
                                                        + " — supplier " + remote.getSupplierId()
                                                        + " not present locally");
                                                queuePendingSupplierRecord(pendingCommitmentIds, pendingCommitmentSuppliers,
                                                        dc.getDocument().getId(), remote.getSupplierId());
                                                break;
                                            }
                                            database.supplierCommitmentDao().insert(remote);
                                            Log.d(TAG, "➕ Commitment: " + remote.getId());
                                        } else if (remote.getUpdatedAt() > local.getUpdatedAt()) {
                                            database.supplierCommitmentDao().update(remote);
                                            Log.d(TAG, "📥 Updated commitment: " + remote.getId());
                                        }
                                    } catch (android.database.sqlite.SQLiteConstraintException e) {
                                        Log.w(TAG, "Commitment " + remote.getId()
                                                + " rejected by FK constraint — skipped", e);
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    break;
                                case REMOVED:
                                    Log.d(TAG, "❌ Commitment removed remotely: " + remote.getId()
                                            + " (local record kept — audit trail)");
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Supplier commitments listener registered");
    }

// ========================================
// SUPPLIER INSPECTIONS LISTENER
// ========================================

    private void listenToSupplierInspections() {
        supplierInspectionsListener = db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection("supplier_inspections")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Supplier inspections listener failed", error);
                        return;
                    }
                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            SupplierInspectionEntity remote =
                                    EntityMapper.mapToSupplierInspection(dc.getDocument());
                            if (remote == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    SupplierInspectionEntity local =
                                            database.supplierInspectionDao().getById(remote.getId());
                                    isApplyingRemoteUpdate = true;
                                    try {
                                        if (local == null) {
                                            // 3.6: parent-existence guard
                                            if (database.supplierDao()
                                                    .getSupplierById(remote.getSupplierId()) == null) {
                                                Log.w(TAG, "Skipping inspection " + remote.getId()
                                                        + " — supplier " + remote.getSupplierId()
                                                        + " not present locally");
                                                queuePendingSupplierRecord(pendingSupplierInspectionIds,
                                                        pendingSupplierInspectionSuppliers,
                                                        dc.getDocument().getId(), remote.getSupplierId());
                                                break;
                                            }
                                            database.supplierInspectionDao().insert(remote);
                                            Log.d(TAG, "➕ Inspection: " + remote.getId());
                                        } else if (remote.getUpdatedAt() > local.getUpdatedAt()) {
                                            database.supplierInspectionDao().update(remote);
                                            Log.d(TAG, "📥 Updated inspection: " + remote.getId());
                                        }
                                    } catch (android.database.sqlite.SQLiteConstraintException e) {
                                        Log.w(TAG, "Inspection " + remote.getId()
                                                + " rejected by FK constraint — skipped", e);
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    break;
                                case REMOVED:
                                    Log.d(TAG, "❌ Inspection removed remotely: " + remote.getId()
                                            + " (local record kept — audit trail)");
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Supplier inspections listener registered");
    }

// ========================================
// SUPPLIER DISPUTES LISTENER
// ========================================

    private void listenToSupplierDisputes() {
        supplierDisputesListener = db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection("supplier_disputes")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Supplier disputes listener failed", error);
                        return;
                    }
                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            SupplierDisputeEntity remote =
                                    EntityMapper.mapToDispute(dc.getDocument());
                            if (remote == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    SupplierDisputeEntity local =
                                            database.supplierDisputeDao().getById(remote.getId());
                                    isApplyingRemoteUpdate = true;
                                    try {
                                        if (local == null) {
                                            // 3.6: parent-existence guard
                                            if (database.supplierDao()
                                                    .getSupplierById(remote.getSupplierId()) == null) {
                                                Log.w(TAG, "Skipping dispute " + remote.getId()
                                                        + " — supplier " + remote.getSupplierId()
                                                        + " not present locally");
                                                queuePendingSupplierRecord(pendingDisputeIds, pendingDisputeSuppliers,
                                                        dc.getDocument().getId(), remote.getSupplierId());
                                                break;
                                            }
                                            database.supplierDisputeDao().insert(remote);
                                            Log.d(TAG, "➕ Dispute: " + remote.getId());
                                        } else if (remote.getUpdatedAt() > local.getUpdatedAt()) {
                                            database.supplierDisputeDao().update(remote);
                                            Log.d(TAG, "📥 Updated dispute: " + remote.getId());
                                        }
                                    } catch (android.database.sqlite.SQLiteConstraintException e) {
                                        Log.w(TAG, "Dispute " + remote.getId()
                                                + " rejected by FK constraint — skipped", e);
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    break;
                                case REMOVED:
                                    Log.d(TAG, "❌ Dispute removed remotely: " + remote.getId()
                                            + " (local record kept — audit trail)");
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Supplier disputes listener registered");
    }

// ========================================
// SCORE HISTORY LISTENER (Firestore → Room only)
// ========================================

    private void listenToScoreHistory() {
        scoreHistoryListener = db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection("supplier_score_history")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Score history listener failed", error);
                        return;
                    }
                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            SupplierScoreSnapshotEntity remote = mapScoreSnapshot(dc.getDocument());
                            if (remote == null) continue;

                            if (dc.getType() == DocumentChange.Type.ADDED
                                    || dc.getType() == DocumentChange.Type.MODIFIED) {
                                SupplierScoreSnapshotEntity local =
                                        database.supplierScoreSnapshotDao().getById(remote.getId());
                                if (local == null) {
                                    // 3.6: parent-existence guard
                                    if (database.supplierDao()
                                            .getSupplierById(remote.getSupplierId()) == null) {
                                        Log.w(TAG, "Skipping snapshot " + remote.getId()
                                                + " — supplier " + remote.getSupplierId()
                                                + " not present locally");
                                        queuePendingSupplierRecord(pendingScoreSnapshotIds, pendingScoreSnapshotSuppliers,
                                                dc.getDocument().getId(), remote.getSupplierId());
                                        continue;
                                    }
                                    try {
                                        database.supplierScoreSnapshotDao().insert(remote);
                                        Log.d(TAG, "➕ Snapshot: " + remote.getId()
                                                + " for supplier " + remote.getSupplierId());
                                    } catch (android.database.sqlite.SQLiteConstraintException e) {
                                        Log.w(TAG, "Snapshot " + remote.getId()
                                                + " rejected by FK constraint — skipped", e);
                                    }
                                }
                                // else: immutable; do nothing
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Score history listener registered");
    }

    private void listenToIntegrityFindings(boolean isSupervisor, String currentUserUid) {
        Query query = db.collection(COLLECTION_FARMS).document(farmId)
                .collection("integrity_findings");
        if (isSupervisor && currentUserUid != null && !currentUserUid.isEmpty()) {
            query = query.whereEqualTo("ownerId", currentUserUid);
        }
        integrityFindingsListener = query.addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Integrity findings listener failed", error);
                        return;
                    }
                    if (snapshots == null) return;
                    executor.execute(() -> {
                        for (DocumentChange change : snapshots.getDocumentChanges()) {
                            if (change.getType() == DocumentChange.Type.REMOVED) continue;
                            IntegrityFindingEntity remote = EntityMapper.mapToIntegrityFinding(change.getDocument());
                            if (remote == null) continue;
                            IntegrityFindingEntity local = database.integrityFindingDao().getById(remote.getId());
                            if (local == null) {
                                database.integrityFindingDao().insert(remote);
                            } else if (remote.getUpdatedAt() > local.getUpdatedAt()) {
                                database.integrityFindingDao().update(remote);
                            }
                        }
                    });
                });
        Log.d(TAG, "Integrity findings listener registered");
    }

    // ========================================
    // QUALITY BATCHES LISTENER with Supplier Check
    // ========================================

    private ListenerRegistration listenToQualityBatches(String subcollection) {
        ListenerRegistration registration = db.collection("farms")
                .document(farmId)
                .collection(subcollection)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Quality batches listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            QualityBatchEntity remoteBatch =
                                    EntityMapper.fromFirestoreQualityBatch(dc.getDocument());
                            if (remoteBatch == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // Warehouse roles do not receive the supplier/block collections.
                                    // Keep a local read projection with missing optional FK links omitted.
                                    // Cloud batch fields remain untouched by warehouse location updates.
                                    com.afrinuts.farmos.utils.SessionManager warehouseSession =
                                            new com.afrinuts.farmos.utils.SessionManager(appContext);
                                    com.afrinuts.farmos.data.local.entity.UserEntity.UserRole warehouseRole = warehouseSession.getUserRole();
                                    boolean warehouseProjection = warehouseRole == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.FORKLIFT_OPERATOR
                                            || warehouseRole == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OPERATOR
                                            || warehouseRole == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER;
                                    if (warehouseProjection) {
                                        if (remoteBatch.getSupplierId() != null && database.supplierDao().getSupplierById(remoteBatch.getSupplierId()) == null)
                                            remoteBatch.setSupplierId(null);
                                        if (remoteBatch.getBlockId() != null && database.blockDao().getBlockById(remoteBatch.getBlockId()) == null)
                                            remoteBatch.setBlockId(null);
                                        remoteBatch.setSynced(true);
                                    }
                                    // Existing supplier queue behaviour (kept)
                                    boolean supplierExists = true;
                                    if (remoteBatch.getSupplierId() != null && remoteBatch.getSupplierId() > 0) {
                                        SupplierEntity supplier = database.supplierDao()
                                                .getSupplierById(remoteBatch.getSupplierId());
                                        if (supplier == null) {
                                            supplierExists = false;
                                            pendingBatches.add(remoteBatch);
                                            Log.d(TAG, "⏳ Queued batch " + remoteBatch.getBatchNumber() +
                                                    " waiting for supplier " + remoteBatch.getSupplierId());
                                        }
                                    }

                                    if (!supplierExists) {
                                        continue;
                                    }

                                    processPendingBatches(remoteBatch.getSupplierId());

                                    // 3.6: block guard — no queue for blocks; skip and log
                                    if (remoteBatch.getBlockId() != null && remoteBatch.getBlockId() > 0) {
                                        if (database.blockDao().getBlockById(remoteBatch.getBlockId()) == null) {
                                            Log.w(TAG, "Skipping quality batch " + remoteBatch.getBatchNumber()
                                                    + " — block " + remoteBatch.getBlockId()
                                                    + " not present locally");
                                            continue;
                                        }
                                    }

                                    QualityBatchEntity localBatch =
                                            database.qualityBatchDao().getBatchById(remoteBatch.getId());

                                    isApplyingRemoteUpdate = true;
                                    try {
                                        if (localBatch == null) {
                                            database.qualityBatchDao().insert(remoteBatch);
                                            Log.d(TAG, "➕ New quality batch: " + remoteBatch.getBatchNumber()
                                                    + " (id=" + remoteBatch.getId() + ")"
                                                    + " remoteUpdatedAt=" + remoteBatch.getUpdatedAt());
                                        } else if (("CANCELLED".equals(remoteBatch.getBatchStatus()) && !"CANCELLED".equals(localBatch.getBatchStatus()))
                                            || remoteBatch.getUpdatedAt() > localBatch.getUpdatedAt()
                                            || ("CANCEL_PENDING".equals(localBatch.getBatchStatus())
                                                && remoteBatch.getCancelRejectedReason()!=null)) {
                                            database.qualityBatchDao().update(remoteBatch);
                                            Log.d(TAG, "📥 Updated quality batch: " + remoteBatch.getBatchNumber()
                                                    + " (id=" + remoteBatch.getId() + ")"
                                                    + " remoteUpdatedAt=" + remoteBatch.getUpdatedAt()
                                                    + " localUpdatedAt=" + localBatch.getUpdatedAt());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped quality batch (local newer): " +
                                                    remoteBatch.getBatchNumber()
                                                    + " (id=" + remoteBatch.getId() + ")"
                                                    + " remoteUpdatedAt=" + remoteBatch.getUpdatedAt()
                                                    + " localUpdatedAt=" + localBatch.getUpdatedAt());
                                        }
                                    } catch (android.database.sqlite.SQLiteConstraintException e) {
                                        Log.w(TAG, "Quality batch " + remoteBatch.getBatchNumber()
                                                + " rejected by FK constraint — skipped", e);
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    break;

                                case REMOVED:
                                    Log.w(TAG, "Ignoring remote batch deletion to preserve history: " + remoteBatch.getId());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Quality batches listener registered: " + subcollection);
        return registration;
    }

    private void processPendingBatches(Long supplierId) {
        if (supplierId == null) return;

        List<QualityBatchEntity> toProcess = new ArrayList<>();
        for (QualityBatchEntity batch : pendingBatches) {
            if (batch.getSupplierId() != null && batch.getSupplierId().equals(supplierId)) {
                toProcess.add(batch);
            }
        }

        for (QualityBatchEntity batch : toProcess) {
            pendingBatches.remove(batch);
            QualityBatchEntity local = database.qualityBatchDao().getBatchById(batch.getId());
            isApplyingRemoteUpdate = true;
            try {
                if (local == null) {
                    database.qualityBatchDao().insert(batch);
                    Log.d(TAG, "✅ Processed queued batch: " + batch.getBatchNumber());
                } else if (batch.getUpdatedAt() > local.getUpdatedAt()) {
                    database.qualityBatchDao().update(batch);
                    Log.d(TAG, "📥 Updated queued batch (remote newer): " + batch.getBatchNumber());
                } else {
                    Log.d(TAG, "⏭️ Skipped queued batch (local newer): " + batch.getBatchNumber());
                }
            } catch (Exception e) {
                Log.w(TAG, "Queued batch " + batch.getBatchNumber() + " rejected or failed", e);
            } finally {
                isApplyingRemoteUpdate = false;
            }
        }
    }

    // ========================================
    // BATCH TRACEABILITY LISTENER
    // ========================================

    private void listenToBatchTraceability() {
        batchTraceabilityListener = db.collection("farms")
                .document(farmId)
                .collection("batch_traceability")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Batch traceability listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            BatchTraceabilityEntity remoteTraceability =
                                    EntityMapper.mapToBatchTraceability(dc.getDocument());
                            if (remoteTraceability == null) continue;
                            if (remoteTraceability.getDuplicateOfTraceId() != null) {
                                Log.i(TAG, "Ignoring duplicate trace for identity merge: "
                                        + remoteTraceability.getBatchNumber());
                                continue;
                            }

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // Existing quality-batch guard
                                    if (remoteTraceability.getQualityBatchId() != null) {
                                        QualityBatchEntity batch = database.qualityBatchDao()
                                                .getBatchById(remoteTraceability.getQualityBatchId());
                                        if (batch == null) {
                                            Log.w(TAG, "⚠️ Skipping traceability - quality batch " +
                                                    remoteTraceability.getQualityBatchId() + " not found");
                                            continue;
                                        }
                                    }

                                    // 3.6: revenue guard (renamed FK; same constraint class)
                                    if (remoteTraceability.getRevenueId() != null
                                            && remoteTraceability.getRevenueId() > 0) {
                                        if (database.revenueDao()
                                                .getRevenueById(remoteTraceability.getRevenueId()) == null) {
                                            Log.w(TAG, "Skipping traceability "
                                                    + remoteTraceability.getBatchNumber()
                                                    + " — revenue " + remoteTraceability.getRevenueId()
                                                    + " not present locally");
                                            continue;
                                        }
                                    }

                                    BatchTraceabilityEntity localTraceability = database.batchTraceabilityDao()
                                            .getById(remoteTraceability.getId());
                                    if (localTraceability == null && remoteTraceability.getQualityBatchId() != null) {
                                        localTraceability = database.batchTraceabilityDao()
                                                .getByQualityBatchId(remoteTraceability.getQualityBatchId());
                                    }
                                    if (localTraceability == null && remoteTraceability.getBatchNumber() != null) {
                                        localTraceability = database.batchTraceabilityDao()
                                                .getByBatchNumber(remoteTraceability.getBatchNumber());
                                    }

                                    isApplyingRemoteUpdate = true;
                                    boolean uploadLocalCanonicalCode = false;
                                    try {
                                        if (localTraceability == null) {
                                            database.batchTraceabilityDao().insert(remoteTraceability);
                                            Log.d(TAG, "➕ New traceability: " + remoteTraceability.getBatchNumber());
                                        } else {
                                            remoteTraceability.setId(localTraceability.getId());
                                            String serverCode = remoteTraceability.getVerificationCode();
                                            String localCode = localTraceability.getVerificationCode();
                                            boolean serverHasCode = hasText(serverCode);
                                            boolean localHasCode = hasText(localCode);
                                            if (serverHasCode && localHasCode && !serverCode.equals(localCode)) {
                                                Log.w(TAG, "Server verification code won identity merge for "
                                                        + remoteTraceability.getBatchNumber());
                                            }
                                            if (serverHasCode) {
                                                // Verification identity is canonical on the server even when
                                                // this device has a newer unrelated local edit.
                                                if (remoteTraceability.getUpdatedAt() > localTraceability.getUpdatedAt()) {
                                                    database.batchTraceabilityDao().update(remoteTraceability);
                                                } else {
                                                    copySignature(remoteTraceability, localTraceability);
                                                    database.batchTraceabilityDao().update(localTraceability);
                                                }
                                                Log.d(TAG, "📥 Merged canonical server verification identity: "
                                                        + remoteTraceability.getBatchNumber());
                                            } else if (localHasCode) {
                                                // If the server has no code, preserve the existing device code
                                                // and enqueue it once as the canonical value.
                                                if (remoteTraceability.getUpdatedAt() > localTraceability.getUpdatedAt()) {
                                                    copySignature(localTraceability, remoteTraceability);
                                                    remoteTraceability.setSynced(false);
                                                    database.batchTraceabilityDao().update(remoteTraceability);
                                                    localTraceability = remoteTraceability;
                                                } else {
                                                    localTraceability.setSynced(false);
                                                    database.batchTraceabilityDao().update(localTraceability);
                                                }
                                                uploadLocalCanonicalCode = true;
                                            } else if (remoteTraceability.getUpdatedAt() > localTraceability.getUpdatedAt()) {
                                                database.batchTraceabilityDao().update(remoteTraceability);
                                                Log.d(TAG, "📥 Updated traceability: " + remoteTraceability.getBatchNumber());
                                            } else {
                                                Log.d(TAG, "⏭️ Skipped traceability (local newer): "
                                                        + remoteTraceability.getBatchNumber());
                                            }
                                        }
                                        mergeCachedTraceFinance("batch", remoteTraceability.getId());
                                    } catch (android.database.sqlite.SQLiteConstraintException e) {
                                        Log.w(TAG, "Traceability " + remoteTraceability.getBatchNumber()
                                                + " rejected by FK constraint — skipped", e);
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    if (uploadLocalCanonicalCode && localTraceability != null) {
                                        SyncManager sync = SyncManager.getInstance(appContext);
                                        sync.queueForSync("batch_traceability", localTraceability.getId(),
                                                com.afrinuts.farmos.data.local.entity.SyncEntity.SyncAction.UPDATE);
                                        sync.triggerAutoSync();
                                    }
                                    break;

                                case REMOVED:
                                    database.batchTraceabilityDao().delete(remoteTraceability);
                                    Log.d(TAG, "❌ Traceability deleted: " + remoteTraceability.getBatchNumber());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Batch traceability listener registered");
    }

    // ========================================
    // MASTER TRACEABILITY LISTENER
    // ========================================

    // Add this method
    private void listenToMasterTraceability() {
        masterTraceabilityListener = db.collection("farms")
                .document(farmId)
                .collection("master_traceability")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Master traceability listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            MasterBatchTraceabilityEntity remoteMaster =
                                    EntityMapper.mapToMasterTraceability(dc.getDocument());
                            if (remoteMaster == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // 3.6: symmetric parent guard
                                    if (remoteMaster.getFarmId() > 0
                                            && database.farmDao().getFarmById(remoteMaster.getFarmId()) == null) {
                                        Log.w(TAG, "Skipping master traceability "
                                                + remoteMaster.getMasterBatchNumber()
                                                + " — farm " + remoteMaster.getFarmId()
                                                + " not present locally");
                                        continue;
                                    }

                                    MasterBatchTraceabilityEntity localMaster =
                                            database.masterTraceabilityDao()
                                                    .getById(remoteMaster.getId());

                                    isApplyingRemoteUpdate = true;
                                    try {
                                        if (localMaster == null) {
                                            database.masterTraceabilityDao().insert(remoteMaster);
                                            Log.d(TAG, "➕ New master traceability: " + remoteMaster.getMasterBatchNumber());
                                        } else if (remoteMaster.getUpdatedAt() > localMaster.getUpdatedAt()) {
                                            database.masterTraceabilityDao().update(remoteMaster);
                                            Log.d(TAG, "📥 Updated master traceability: " + remoteMaster.getMasterBatchNumber());
                                        }
                                        mergeCachedTraceFinance("master", remoteMaster.getId());
                                    } catch (android.database.sqlite.SQLiteConstraintException e) {
                                        Log.w(TAG, "Master traceability " + remoteMaster.getMasterBatchNumber()
                                                + " rejected by FK constraint — skipped", e);
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    break;

                                case REMOVED:
                                    database.masterTraceabilityDao().delete(remoteMaster);
                                    Log.d(TAG, "❌ Master traceability deleted: " + remoteMaster.getMasterBatchNumber());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Master traceability listener registered");
    }


    // Add certification listener method
    // In FirestoreSyncManager.java - update listenToCertifications()

    private void listenToCertifications() {
        certificationsListener = db.collection("farms")
                .document(farmId)
                .collection("certifications")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Certifications listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            // ✅ Use the correct method name: mapToCertification
                            CertificationEntity remoteCert =
                                    EntityMapper.mapToCertification(dc.getDocument());
                            if (remoteCert == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    CertificationEntity localCert =
                                            database.certificationDao()
                                                    .getCertificationById(remoteCert.getCertificationId());

                                    isApplyingRemoteUpdate = true;

                                    if (localCert == null) {
                                        database.certificationDao().insert(remoteCert);
                                        Log.d(TAG, "➕ New certification: " + remoteCert.getCertificationName());
                                        retryPendingChildren(remoteCert.getCertificationId());
                                    } else {
                                        if (remoteCert.getUpdatedAt() > localCert.getUpdatedAt()) {
                                            database.certificationDao().update(remoteCert);
                                            Log.d(TAG, "📥 Updated certification: " + remoteCert.getCertificationName());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped certification (local newer): " +
                                                    remoteCert.getCertificationName());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    break;

                                case REMOVED:
                                    // ✅ CASCADE DELETE: Delete all related records
                                    String certId = remoteCert.getCertificationId();
                                    Log.d(TAG, "🗑️ Certification removed from Firestore: " + certId);

                                    try {
                                        // 1. Delete all related records
                                        List<AuditEntity> audits = database.auditDao()
                                                .getAuditsByCertificationId(certId);
                                        for (AuditEntity audit : audits) {
                                            database.auditDao().delete(audit);
                                            Log.d(TAG, "🗑️ Deleted audit: " + audit.getAuditId());
                                        }

                                        List<InspectionEntity> inspections = database.inspectionDao()
                                                .getInspectionsByCertificationId(certId);
                                        for (InspectionEntity inspection : inspections) {
                                            database.inspectionDao().delete(inspection);
                                            Log.d(TAG, "🗑️ Deleted inspection: " + inspection.getInspectionId());
                                        }

                                        List<VerificationEntity> verifications = database.verificationDao()
                                                .getVerificationsByCertificationId(certId);
                                        for (VerificationEntity verification : verifications) {
                                            database.verificationDao().delete(verification);
                                            Log.d(TAG, "🗑️ Deleted verification: " + verification.getVerificationId());
                                        }

                                        List<DocumentEntity> documents = database.documentDao()
                                                .getDocumentsByCertificationId(certId);
                                        for (DocumentEntity document : documents) {
                                            database.documentDao().delete(document);
                                            Log.d(TAG, "🗑️ Deleted document: " + document.getDocumentId());
                                        }

                                        // 2. Delete the certification itself
                                        database.certificationDao().delete(remoteCert);
                                        Log.d(TAG, "✅ Certification and all related records deleted: " + certId);

                                    } catch (Exception e) {
                                        Log.e(TAG, "Error during cascade delete for certification: " + certId, e);
                                    }
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Certifications listener registered");
    }

    // Add listener method
    private void listenToInspections() {
        inspectionsListener = db.collection("farms")
                .document(farmId)
                .collection("inspections")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Inspections listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            InspectionEntity remoteInspection =
                                    EntityMapper.mapToInspection(dc.getDocument());
                            if (remoteInspection == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // ✅ Check if certification exists
                                    if (remoteInspection.getCertificationId() != null) {
                                        CertificationEntity certification = database.certificationDao()
                                                .getCertificationById(remoteInspection.getCertificationId());

                                        if (certification == null) {
                                            Log.w(TAG, "⚠️ Skipping inspection " + remoteInspection.getInspectionId() +
                                                    " - certification " + remoteInspection.getCertificationId() +
                                                    " not found in local DB. Will sync later.");
                                            pendingInspectionIds.add(remoteInspection.getInspectionId());
                                            continue;
                                        }
                                    }

                                    InspectionEntity localInspection =
                                            database.inspectionDao()
                                                    .getInspectionById(remoteInspection.getInspectionId());

                                    isApplyingRemoteUpdate = true;

                                    if (localInspection == null) {
                                        database.inspectionDao().insert(remoteInspection);
                                        Log.d(TAG, "➕ New inspection: " + remoteInspection.getInspectionId());
                                    } else {
                                        if (remoteInspection.getUpdatedAt() > localInspection.getUpdatedAt()) {
                                            database.inspectionDao().update(remoteInspection);
                                            Log.d(TAG, "📥 Updated inspection: " + remoteInspection.getInspectionId());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped inspection (local newer): " +
                                                    remoteInspection.getInspectionId());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    break;

                                case REMOVED:
                                    database.inspectionDao().delete(remoteInspection);
                                    Log.d(TAG, "❌ Inspection deleted: " + remoteInspection.getInspectionId());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Inspections listener registered");
    }


    // In FirestoreSyncManager.java - update listenToAudits()

    private void listenToAudits() {
        auditsListener = db.collection("farms")
                .document(farmId)
                .collection("audits")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Audits listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            AuditEntity remoteAudit =
                                    EntityMapper.mapToAudit(dc.getDocument());
                            if (remoteAudit == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // ✅ CRITICAL: Check if certification exists before inserting audit
                                    if (remoteAudit.getCertificationId() != null) {
                                        CertificationEntity certification = database.certificationDao()
                                                .getCertificationById(remoteAudit.getCertificationId());

                                        if (certification == null) {
                                            Log.w(TAG, "⚠️ Skipping audit " + remoteAudit.getAuditId() +
                                                    " - certification " + remoteAudit.getCertificationId() +
                                                    " not found in local DB. Will sync later.");
                                            pendingAuditIds.add(remoteAudit.getAuditId());
                                            continue;
                                        }
                                    }

                                    AuditEntity localAudit =
                                            database.auditDao()
                                                    .getAuditById(remoteAudit.getAuditId());

                                    isApplyingRemoteUpdate = true;

                                    if (localAudit == null) {
                                        database.auditDao().insert(remoteAudit);
                                        Log.d(TAG, "➕ New audit: " + remoteAudit.getAuditId());
                                    } else {
                                        if (remoteAudit.getUpdatedAt() > localAudit.getUpdatedAt()) {
                                            database.auditDao().update(remoteAudit);
                                            Log.d(TAG, "📥 Updated audit: " + remoteAudit.getAuditId());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped audit (local newer): " +
                                                    remoteAudit.getAuditId());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    break;

                                case REMOVED:
                                    database.auditDao().delete(remoteAudit);
                                    Log.d(TAG, "❌ Audit deleted: " + remoteAudit.getAuditId());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Audits listener registered");
    }

    private void listenToOrganicInputs() {
        organicInputsListener = db.collection("farms").document(farmId)
                .collection(FirebaseManager.SUBCOLLECTION_ORGANIC_INPUTS)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) { Log.e(TAG, "Organic inputs listener failed", error); return; }
                    if (snapshots == null) return;
                    executor.execute(() -> {
                        for (DocumentChange change : snapshots.getDocumentChanges()) {
                            if (change.getType() == DocumentChange.Type.REMOVED) {
                                String removedInputId = change.getDocument().getId();
                                try {
                                    java.util.List<com.afrinuts.farmos.data.local.entity.SyncEntity> queued =
                                            database.syncDao().getByStringEntity("organic_inputs", removedInputId);
                                    if (!com.afrinuts.farmos.utils.OrganicInputDeletionPolicy.shouldRetainForRemoteRemoval(queued)) {
                                        isApplyingRemoteUpdate = true;
                                        database.organicInputDao().deleteById(removedInputId);
                                    }
                                } catch (Exception e) {
                                    Log.e(TAG, "Failed applying organic input removal " + removedInputId, e);
                                } finally { isApplyingRemoteUpdate = false; }
                                continue;
                            }
                            OrganicInputEntity remote = EntityMapper.mapToOrganicInput(change.getDocument());
                            if (remote == null) continue;
                            try {
                                isApplyingRemoteUpdate = true;
                                OrganicInputEntity local = database.organicInputDao().getInputById(remote.getInputId());
                                if (local == null) database.organicInputDao().insert(remote);
                                else if (remote.getUpdatedAt() > local.getUpdatedAt()) database.organicInputDao().update(remote);
                            } catch (Exception e) {
                                Log.e(TAG, "Failed applying organic input update " + remote.getInputId(), e);
                            } finally { isApplyingRemoteUpdate = false; }
                        }
                    });
                });
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static void copySignature(BatchTraceabilityEntity from, BatchTraceabilityEntity to) {
        to.setVerificationCode(from.getVerificationCode());
        to.setDigitalSignature(from.getDigitalSignature());
        to.setVerificationUrl(from.getVerificationUrl());
        to.setSignedAt(from.getSignedAt());
    }

    private void listenToProcessingPicks() {
        processingPicksListener=db.collection("farms").document(farmId).collection("warehouse_processing_picks")
            .addSnapshotListener((snapshots,error)->{
                if(error!=null){Log.w(TAG,"Processing picks listener failed",error);return;}
                if(snapshots==null||snapshots.getMetadata().isFromCache()||snapshots.getMetadata().hasPendingWrites())return;
                executor.execute(()->{
                    for(DocumentChange change:snapshots.getDocumentChanges()){
                        if(change.getType()==DocumentChange.Type.REMOVED)continue;
                        try{
                            com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity remote=
                                change.getDocument().toObject(com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity.class);
                            if(remote==null||remote.id==null||!String.valueOf(remote.farmId).equals(farmId))continue;
                            database.runInTransaction(()->{
                                com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity local=database.processingPickDao().get(remote.id);
                                if(local==null||remote.updatedAt>local.updatedAt)database.processingPickDao().put(remote);
                            });
                        }catch(Exception e){Log.w(TAG,"Could not apply processing pick",e);}
                    }
                });
            });
    }

    private void listenToStageRecords() {
        stageRecordsListener = db.collection("farms").document(farmId)
                .collection(FirebaseManager.SUBCOLLECTION_STAGE_RECORDS)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) { Log.e(TAG, "Stage records listener failed", error); return; }
                    if (snapshots == null) return;
                    executor.execute(() -> {
                        for (DocumentChange change : snapshots.getDocumentChanges()) {
                            if (change.getType() == DocumentChange.Type.REMOVED) continue;
                            StageRecordEntity remote = EntityMapper.mapToStageRecord(change.getDocument());
                            if (remote == null) continue;
                            try {
                                isApplyingRemoteUpdate = true;
                                StageRecordEntity local = database.stageRecordDao().getById(remote.getId());
                                if (local == null) database.stageRecordDao().insert(remote);
                                else if (remote.getUpdatedAt() > local.getUpdatedAt()) database.stageRecordDao().update(remote);
                            } catch (Exception e) {
                                Log.e(TAG, "Failed applying stage record update " + remote.getId(), e);
                            } finally { isApplyingRemoteUpdate = false; }
                        }
                    });
                });
    }

    private void listenToStageOne() {
        stageOneListener = db.collection("farms").document(farmId)
                .collection(FirebaseManager.SUBCOLLECTION_STAGE_RECORDS).whereEqualTo("stage", 1)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) { Log.e(TAG, "Stage records listener failed", error); return; }
                    if (snapshots == null) return;
                    executor.execute(() -> {
                        for (DocumentChange change : snapshots.getDocumentChanges()) {
                            if (change.getType() == DocumentChange.Type.REMOVED) continue;
                            StageRecordEntity remote = EntityMapper.mapToStageRecord(change.getDocument());
                            if (remote == null) continue;
                            try {
                                isApplyingRemoteUpdate = true;
                                StageRecordEntity local = database.stageRecordDao().getById(remote.getId());
                                if (local == null) database.stageRecordDao().insert(remote);
                                else if (remote.getUpdatedAt() > local.getUpdatedAt()) database.stageRecordDao().update(remote);
                            } catch (Exception e) {
                                Log.e(TAG, "Failed applying stage record update " + remote.getId(), e);
                            } finally { isApplyingRemoteUpdate = false; }
                        }
                    });
                });
    }

    private void listenToEmployees() {
        employeesListener = db.collection("farms").document(farmId).collection("employees")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) { Log.e(TAG, "Employees listener failed", error); return; }
                    if (snapshots == null) return;
                    executor.execute(() -> {
                        long localFarmId;
                        try { localFarmId = Long.parseLong(farmId); } catch (NumberFormatException e) { localFarmId = 1; }
                        for (DocumentChange change : snapshots.getDocumentChanges()) {
                            String employeeId = change.getDocument().getId();
                            isApplyingRemoteUpdate = true;
                            try {
                                if (change.getType() == DocumentChange.Type.REMOVED) {
                                    database.employeeDao().deleteById(employeeId);
                                    continue;
                                }
                                EmployeeEntity remote = EntityMapper.mapToEmployee(change.getDocument(), localFarmId);
                                if (remote == null || remote.getName().trim().isEmpty()) continue;
                                EmployeeEntity local = database.employeeDao().getById(employeeId);
                                if (local == null) database.employeeDao().insert(remote);
                                else if (remote.getUpdatedAt() >= local.getUpdatedAt()) database.employeeDao().update(remote);
                            } catch (Exception e) {
                                Log.e(TAG, "Failed applying employee update " + employeeId, e);
                            } finally { isApplyingRemoteUpdate = false; }
                        }
                    });
                });
    }

    private void listenToAttendance() {
        attendanceListener = db.collection("farms").document(farmId).collection("attendance")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) { Log.e(TAG, "Attendance listener failed", error); return; }
                    if (snapshots == null) return;
                    executor.execute(() -> {
                        long localFarmId;
                        try { localFarmId = Long.parseLong(farmId); } catch (NumberFormatException e) { localFarmId = 1; }
                        for (DocumentChange change : snapshots.getDocumentChanges()) {
                            AttendanceEntity remote = EntityMapper.mapToAttendance(change.getDocument(), localFarmId);
                            if (remote == null) continue;
                            isApplyingRemoteUpdate = true;
                            try {
                                if (change.getType() == DocumentChange.Type.REMOVED) continue;
                                if (database.employeeDao().getById(remote.getEmployeeId()) == null) continue;
                                AttendanceEntity local = database.attendanceDao().getById(remote.getAttendanceId());
                                if (local == null) database.attendanceDao().insert(remote);
                                else if (remote.getUpdatedAt() >= local.getUpdatedAt()) database.attendanceDao().update(remote);
                            } catch (Exception e) {
                                Log.e(TAG, "Failed applying attendance update " + remote.getAttendanceId(), e);
                            } finally { isApplyingRemoteUpdate = false; }
                        }
                    });
                });
    }

    private void listenToVerifications() {
        verificationsListener = db.collection("farms")
                .document(farmId)
                .collection("verifications")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Verifications listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            VerificationEntity remoteVerification =
                                    EntityMapper.mapToVerification(dc.getDocument());
                            if (remoteVerification == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // ✅ Check if certification exists
                                    if (remoteVerification.getCertificationId() != null) {
                                        CertificationEntity certification = database.certificationDao()
                                                .getCertificationById(remoteVerification.getCertificationId());

                                        if (certification == null) {
                                            Log.w(TAG, "⚠️ Skipping verification " + remoteVerification.getVerificationId() +
                                                    " - certification " + remoteVerification.getCertificationId() +
                                                    " not found in local DB. Will sync later.");
                                            pendingVerificationIds.add(remoteVerification.getVerificationId());
                                            continue;
                                        }
                                    }

                                    VerificationEntity localVerification =
                                            database.verificationDao()
                                                    .getVerificationById(remoteVerification.getVerificationId());

                                    isApplyingRemoteUpdate = true;

                                    if (localVerification == null) {
                                        database.verificationDao().insert(remoteVerification);
                                        Log.d(TAG, "➕ New verification: " + remoteVerification.getVerificationId());
                                    } else {
                                        if (remoteVerification.getUpdatedAt() > localVerification.getUpdatedAt()) {
                                            database.verificationDao().update(remoteVerification);
                                            Log.d(TAG, "📥 Updated verification: " + remoteVerification.getVerificationId());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped verification (local newer): " +
                                                    remoteVerification.getVerificationId());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    break;

                                case REMOVED:
                                    database.verificationDao().delete(remoteVerification);
                                    Log.d(TAG, "❌ Verification deleted: " + remoteVerification.getVerificationId());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Verifications listener registered");
    }

    private void listenToDocuments() {
        documentsListener = db.collection("farms")
                .document(farmId)
                .collection("documents")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Documents listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            DocumentEntity remoteDocument =
                                    EntityMapper.mapToDocument(dc.getDocument());
                            if (remoteDocument == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // ✅ Check if certification exists
                                    if (remoteDocument.getCertificationId() != null) {
                                        CertificationEntity certification = database.certificationDao()
                                                .getCertificationById(remoteDocument.getCertificationId());

                                        if (certification == null) {
                                            Log.w(TAG, "⚠️ Skipping document " + remoteDocument.getDocumentId() +
                                                    " - certification " + remoteDocument.getCertificationId() +
                                                    " not found in local DB. Will sync later.");
                                            pendingDocumentIds.add(remoteDocument.getDocumentId());
                                            continue;
                                        }
                                    }

                                    DocumentEntity localDocument =
                                            database.documentDao()
                                                    .getDocumentById(remoteDocument.getDocumentId());

                                    isApplyingRemoteUpdate = true;

                                    if (localDocument == null) {
                                        database.documentDao().insert(remoteDocument);
                                        Log.d(TAG, "➕ New document: " + remoteDocument.getDocumentId());
                                    } else {
                                        if (remoteDocument.getUpdatedAt() > localDocument.getUpdatedAt()) {
                                            database.documentDao().update(remoteDocument);
                                            Log.d(TAG, "📥 Updated document: " + remoteDocument.getDocumentId());
                                        } else {
                                            Log.d(TAG, "⏭️ Skipped document (local newer): " +
                                                    remoteDocument.getDocumentId());
                                        }
                                    }

                                    isApplyingRemoteUpdate = false;
                                    break;

                                case REMOVED:
                                    database.documentDao().delete(remoteDocument);
                                    Log.d(TAG, "❌ Document deleted: " + remoteDocument.getDocumentId());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "👂 Documents listener registered");
    }

    /**
     * Stage 1, step 6. Children whose parent certification wasn't local were
     * skipped and their IDs parked in the four pending sets. Now that the parent
     * has landed, re-fetch each one once and run it through the same insert path
     * the listener uses. Fire-and-forget: the .get() is async and its callback
     * re-enters the executor, same as the snapshot listeners.
     *
     * The ID leaves its pending set in every outcome — success, document gone,
     * map returned null — so a permanently unmappable record doesn't retry forever.
     */
    private void retryPendingChildren(String certificationId) {
        drainPendingAudits(certificationId);
        drainPendingInspections(certificationId);
        drainPendingVerifications(certificationId);
        drainPendingDocuments(certificationId);
    }

    private void drainPendingAudits(String certificationId) {
        if (pendingAuditIds.isEmpty()) return;
        List<String> toRetry = new ArrayList<>(pendingAuditIds);
        pendingAuditIds.clear();
        for (String auditId : toRetry) {
            Log.d(TAG, "Retrying skipped audit " + auditId + " (parent " + certificationId + " now local)");
            db.collection("farms").document(farmId)
                    .collection("audits").document(auditId)
                    .get()
                    .addOnSuccessListener(document -> {
                        if (document == null || !document.exists()) {
                            Log.d(TAG, "Retried audit " + auditId + " — document no longer exists");
                            return;
                        }
                        AuditEntity remote = EntityMapper.mapToAudit(document);
                        if (remote == null) {
                            Log.d(TAG, "Retried audit " + auditId + " — map returned null, dropped");
                            return;
                        }
                        executor.execute(() -> {
                            if (database.certificationDao()
                                    .getCertificationById(remote.getCertificationId()) == null) {
                                Log.w(TAG, "Retried audit " + auditId + " — parent still missing, dropped");
                                return;
                            }
                            AuditEntity local = database.auditDao().getAuditById(remote.getAuditId());
                            isApplyingRemoteUpdate = true;
                            try {
                                if (local == null) {
                                    database.auditDao().insert(remote);
                                    Log.d(TAG, "➕ Retried new audit: " + remote.getAuditId());
                                } else if (remote.getUpdatedAt() > local.getUpdatedAt()) {
                                    database.auditDao().update(remote);
                                    Log.d(TAG, "📥 Retried updated audit: " + remote.getAuditId());
                                }
                            } catch (android.database.sqlite.SQLiteConstraintException e) {
                                Log.w(TAG, "Retried audit " + auditId
                                        + " rejected by FK constraint — dropped", e);
                            } finally {
                                isApplyingRemoteUpdate = false;
                            }
                        });
                    })
                    .addOnFailureListener(e ->
                            Log.w(TAG, "Retried audit " + auditId + " — fetch failed, dropped", e));
        }
    }

    private void drainPendingInspections(String certificationId) {
        if (pendingInspectionIds.isEmpty()) return;
        List<String> toRetry = new ArrayList<>(pendingInspectionIds);
        pendingInspectionIds.clear();
        for (String inspectionId : toRetry) {
            Log.d(TAG, "Retrying skipped inspection " + inspectionId + " (parent " + certificationId + " now local)");
            db.collection("farms").document(farmId)
                    .collection("inspections").document(inspectionId)
                    .get()
                    .addOnSuccessListener(document -> {
                        if (document == null || !document.exists()) {
                            Log.d(TAG, "Retried inspection " + inspectionId + " — document no longer exists");
                            return;
                        }
                        InspectionEntity remote = EntityMapper.mapToInspection(document);
                        if (remote == null) {
                            Log.d(TAG, "Retried inspection " + inspectionId + " — map returned null, dropped");
                            return;
                        }
                        executor.execute(() -> {
                            if (database.certificationDao()
                                    .getCertificationById(remote.getCertificationId()) == null) {
                                Log.w(TAG, "Retried inspection " + inspectionId + " — parent still missing, dropped");
                                return;
                            }
                            InspectionEntity local = database.inspectionDao()
                                    .getInspectionById(remote.getInspectionId());
                            isApplyingRemoteUpdate = true;
                            try {
                                if (local == null) {
                                    database.inspectionDao().insert(remote);
                                    Log.d(TAG, "➕ Retried new inspection: " + remote.getInspectionId());
                                } else if (remote.getUpdatedAt() > local.getUpdatedAt()) {
                                    database.inspectionDao().update(remote);
                                    Log.d(TAG, "📥 Retried updated inspection: " + remote.getInspectionId());
                                }
                            } catch (android.database.sqlite.SQLiteConstraintException e) {
                                Log.w(TAG, "Retried inspection " + inspectionId
                                        + " rejected by FK constraint — dropped", e);
                            } finally {
                                isApplyingRemoteUpdate = false;
                            }
                        });
                    })
                    .addOnFailureListener(e ->
                            Log.w(TAG, "Retried inspection " + inspectionId + " — fetch failed, dropped", e));
        }
    }

    private void drainPendingVerifications(String certificationId) {
        if (pendingVerificationIds.isEmpty()) return;
        List<String> toRetry = new ArrayList<>(pendingVerificationIds);
        pendingVerificationIds.clear();
        for (String verificationId : toRetry) {
            Log.d(TAG, "Retrying skipped verification " + verificationId + " (parent " + certificationId + " now local)");
            db.collection("farms").document(farmId)
                    .collection("verifications").document(verificationId)
                    .get()
                    .addOnSuccessListener(document -> {
                        if (document == null || !document.exists()) {
                            Log.d(TAG, "Retried verification " + verificationId + " — document no longer exists");
                            return;
                        }
                        VerificationEntity remote = EntityMapper.mapToVerification(document);
                        if (remote == null) {
                            Log.d(TAG, "Retried verification " + verificationId + " — map returned null, dropped");
                            return;
                        }
                        executor.execute(() -> {
                            if (database.certificationDao()
                                    .getCertificationById(remote.getCertificationId()) == null) {
                                Log.w(TAG, "Retried verification " + verificationId + " — parent still missing, dropped");
                                return;
                            }
                            VerificationEntity local = database.verificationDao()
                                    .getVerificationById(remote.getVerificationId());
                            isApplyingRemoteUpdate = true;
                            try {
                                if (local == null) {
                                    database.verificationDao().insert(remote);
                                    Log.d(TAG, "➕ Retried new verification: " + remote.getVerificationId());
                                } else if (remote.getUpdatedAt() > local.getUpdatedAt()) {
                                    database.verificationDao().update(remote);
                                    Log.d(TAG, "📥 Retried updated verification: " + remote.getVerificationId());
                                }
                            } catch (android.database.sqlite.SQLiteConstraintException e) {
                                Log.w(TAG, "Retried verification " + verificationId
                                        + " rejected by FK constraint — dropped", e);
                            } finally {
                                isApplyingRemoteUpdate = false;
                            }
                        });
                    })
                    .addOnFailureListener(e ->
                            Log.w(TAG, "Retried verification " + verificationId + " — fetch failed, dropped", e));
        }
    }

    private void drainPendingDocuments(String certificationId) {
        if (pendingDocumentIds.isEmpty()) return;
        List<String> toRetry = new ArrayList<>(pendingDocumentIds);
        pendingDocumentIds.clear();
        for (String documentId : toRetry) {
            Log.d(TAG, "Retrying skipped document " + documentId + " (parent " + certificationId + " now local)");
            db.collection("farms").document(farmId)
                    .collection("documents").document(documentId)
                    .get()
                    .addOnSuccessListener(document -> {
                        if (document == null || !document.exists()) {
                            Log.d(TAG, "Retried document " + documentId + " — document no longer exists");
                            return;
                        }
                        DocumentEntity remote = EntityMapper.mapToDocument(document);
                        if (remote == null) {
                            Log.d(TAG, "Retried document " + documentId + " — map returned null, dropped");
                            return;
                        }
                        executor.execute(() -> {
                            if (database.certificationDao()
                                    .getCertificationById(remote.getCertificationId()) == null) {
                                Log.w(TAG, "Retried document " + documentId + " — parent still missing, dropped");
                                return;
                            }
                            DocumentEntity local = database.documentDao()
                                    .getDocumentById(remote.getDocumentId());
                            isApplyingRemoteUpdate = true;
                            try {
                                if (local == null) {
                                    database.documentDao().insert(remote);
                                    Log.d(TAG, "➕ Retried new document: " + remote.getDocumentId());
                                } else if (remote.getUpdatedAt() > local.getUpdatedAt()) {
                                    database.documentDao().update(remote);
                                    Log.d(TAG, "📥 Retried updated document: " + remote.getDocumentId());
                                }
                            } catch (android.database.sqlite.SQLiteConstraintException e) {
                                Log.w(TAG, "Retried document " + documentId
                                        + " rejected by FK constraint — dropped", e);
                            } finally {
                                isApplyingRemoteUpdate = false;
                            }
                        });
                    })
                    .addOnFailureListener(e ->
                            Log.w(TAG, "Retried document " + documentId + " — fetch failed, dropped", e));
        }
    }

    // ========================================
    // TASK ASSIGNMENTS LISTENER with Conflict Resolution
    // ========================================

    private void listenToAssignments(String scopedArea) {
        // Listen directly to the task_assignments subcollection
        Query query = db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection("task_assignments");
        if (scopedArea != null) query = query.whereEqualTo("workArea", scopedArea);
        assignmentsListener = query.addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Assignments listener failed", error);
                        return;
                    }

                    if (snapshots == null) return;

                    executor.execute(() -> {
                        for (DocumentChange dc : snapshots.getDocumentChanges()) {
                            TaskAssignmentHistoryEntity remoteAssignment =
                                    EntityMapper.fromFirestoreAssignment(dc.getDocument());
                            if (remoteAssignment == null) continue;

                            switch (dc.getType()) {
                                case ADDED:
                                case MODIFIED:
                                    // ✅ CRITICAL: Verify the task exists before inserting assignment
                                    TaskEntity task = database.taskDao().getTaskById(remoteAssignment.getTaskId());
                                    if (task == null) {
                                        Log.w(TAG, "⚠️ Skipping assignment for task " + remoteAssignment.getTaskId() +
                                                " - task not found in local DB (will sync when task arrives)");
                                        continue;
                                    }

                                    TaskAssignmentHistoryEntity localAssignment =
                                            database.taskAssignmentDao().getAssignmentById(remoteAssignment.getId());

                                    isApplyingRemoteUpdate = true;

                                    try {
                                        if (localAssignment == null) {
                                            database.taskAssignmentDao().insert(remoteAssignment);
                                            Log.d(TAG, "➕ New assignment synced: " + remoteAssignment.getId() +
                                                    " for task: " + remoteAssignment.getTaskId());
                                        } else {
                                            if (remoteAssignment.getUpdatedAt() > localAssignment.getUpdatedAt()) {
                                                database.taskAssignmentDao().update(remoteAssignment);
                                                Log.d(TAG, "📝 Updated assignment synced: " + remoteAssignment.getId());
                                            } else {
                                                Log.d(TAG, "⏭️ Skipped older assignment: " + remoteAssignment.getId());
                                            }
                                        }
                                    } catch (Exception e) {
                                        Log.e(TAG, "Error processing assignment", e);
                                    } finally {
                                        isApplyingRemoteUpdate = false;
                                    }
                                    break;

                                case REMOVED:
                                    database.taskAssignmentDao().delete(remoteAssignment);
                                    Log.d(TAG, "❌ Assignment deleted: " + remoteAssignment.getId());
                                    break;
                            }
                        }
                    });
                });
        Log.d(TAG, "Assignments listener registered");
    }
}
