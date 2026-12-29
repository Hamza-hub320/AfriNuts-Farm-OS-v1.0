package com.afrinuts.farmos.data.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.RevenueEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.remote.EntityMapper;
import com.afrinuts.farmos.data.sync.FirestoreSyncManager;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.QualityGradeCalculator;
import com.afrinuts.farmos.utils.TraceabilityAutoCreator;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class QualityBatchRepository {
    private static final String TAG = "QualityBatchRepo";
    public enum GradeUpdateMode { CORRECTION, REGRADE }

    private final AppDatabase database;
    private final SyncManager syncManager;
    private final FirestoreSyncManager firestoreSyncManager;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final long farmId;
    private final Context context;

    public interface InsertCallback {
        void onSuccess(long id);
        void onError(String error);
    }

    public interface RepositoryCallback<T> {
        void onSuccess(T result);
        void onError(String error);
    }

    public QualityBatchEntity getBatchByIdSync(long batchId) {
        return database.qualityBatchDao().getBatchById(batchId);
    }

    public QualityBatchRepository(Context context, long farmId) {
        this.context = context.getApplicationContext();
        this.database = AppDatabase.getInstance(context);
        this.syncManager = SyncManager.getInstance(context);
        this.firestoreSyncManager = FirestoreSyncManager.getInstance(context);
        this.farmId = farmId;
    }

    // ========================================
    // CREATE
    // ========================================

    public void insertBatch(QualityBatchEntity batch, InsertCallback callback) {
        insertBatch(batch, true, callback);
    }

    public void insertBatch(QualityBatchEntity batch, boolean updateSupplierMetrics, InsertCallback callback) {
        executor.execute(() -> {
            try {
                if (!firestoreSyncManager.isRemoteUpdate()) {
                    batch.setUpdatedAt(System.currentTimeMillis());
                }
                if (!batch.isKernel() && batch.getIntakeGrade() == null) {
                    batch.setIntakeGrade(batch.getQualityGrade());
                    batch.setIntakeRcnQualityScore(batch.getRcnQualityScore());
                }

                long id = database.qualityBatchDao().insert(batch);
                batch.setId(id);
                Log.d(TAG, "Quality batch saved locally with ID: " + id
                        + " productType=" + batch.getProductType()
                        + " grade=" + batch.getQualityGrade()
                        + " rcnScore=" + batch.getRcnQualityScore()
                        + " kernelScore=" + batch.getKernelQualityScore());

                if (updateSupplierMetrics && batch.getSupplierId() != null && batch.getSupplierId() > 0) {
                    createDeliveryFromBatch(batch);
                }

                if (!firestoreSyncManager.isRemoteUpdate()) {
                    syncManager.queueForSync("quality_batch", id, SyncEntity.SyncAction.CREATE);
                    syncManager.triggerAutoSync();
                }

                mainHandler.post(() -> callback.onSuccess(id));

            } catch (IllegalArgumentException e) {
                // Defect-sum inconsistency — surface to UI, don't save
                Log.w(TAG, "Batch held for re-inspection: " + e.getMessage());
                mainHandler.post(() -> callback.onError(e.getMessage()));
            } catch (Exception e) {
                Log.e(TAG, "Error inserting quality batch", e);
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    private void createDeliveryFromBatch(QualityBatchEntity batch) {
        try {
            SupplierEntity supplier = database.supplierDao().getSupplierById(batch.getSupplierId());
            if (supplier == null) {
                Log.e(TAG, "Supplier not found for batch: " + batch.getId());
                return;
            }

            supplier.setAverageQualityScore(calculateSupplierAverageQualityScore(supplier.getId()));

            supplier.setUpdatedAt(System.currentTimeMillis());
            database.supplierDao().update(supplier);

            Log.d(TAG, "✅ Updated supplier metrics for: " + supplier.getName() +
                    " | Avg Quality: " + supplier.getAverageQualityScore());

        } catch (Exception e) {
            Log.e(TAG, "Error creating delivery from batch", e);
        }
    }

    private double calculateSupplierAverageQualityScore(long supplierId) {
        List<QualityBatchEntity> batches = database.qualityBatchDao().getBatchesBySupplierIdSync(supplierId);
        double total = 0;
        int count = 0;
        for (QualityBatchEntity batch : batches) {
            if (batch.isCancelled() || batch.getIntakeRcnQualityScore() <= 0) continue;
            total += batch.getIntakeRcnQualityScore();
            count++;
        }
        return count == 0 ? 0 : total / count;
    }

    // ========================================
    // READ
    // ========================================

    public LiveData<List<QualityBatchEntity>> getAllBatches() {
        MutableLiveData<List<QualityBatchEntity>> liveData = new MutableLiveData<>();

        executor.execute(() -> {
            List<QualityBatchEntity> batches = database.qualityBatchDao().getBatchesByFarmId(farmId);
            for (QualityBatchEntity batch : batches) {
                if (batch.getSupplierId() != null) {
                    SupplierEntity supplier = database.supplierDao().getSupplierById(batch.getSupplierId());
                    if (supplier != null) {
                        batch.setSupplierName(supplier.getName());
                        batch.setSupplierCooperativeName(supplier.getCooperativeName());
                    }
                }
            }
            mainHandler.post(() -> liveData.setValue(batches));
        });

        return liveData;
    }

    public LiveData<QualityBatchEntity> getBatchById(long batchId) {
        return database.qualityBatchDao().getBatchByIdLiveData(batchId);
    }

    public LiveData<List<QualityBatchEntity>> getBatchesByBlockId(long blockId) {
        return database.qualityBatchDao().getBatchesByBlockIdLiveData(blockId);
    }

    public List<QualityBatchEntity> getBatchesByBlockIdSync(long blockId) {
        return database.qualityBatchDao().getBatchesByBlockId(blockId);
    }

    public List<QualityBatchEntity> getAllBatchesSync() {
        return database.qualityBatchDao().getActiveBatchesByFarmId(farmId);
    }

    // Supplier-related batch queries
    public LiveData<List<QualityBatchEntity>> getBatchesBySupplierId(long supplierId) {
        return database.qualityBatchDao().getBatchesBySupplierIdLiveData(supplierId);
    }

    public List<QualityBatchEntity> getBatchesBySupplierIdSync(long supplierId) {
        return database.qualityBatchDao().getBatchesBySupplierIdSync(supplierId);
    }

    public QualityBatchEntity getBatchByNumberSync(String batchNumber) {
        return database.qualityBatchDao().getBatchByNumber(batchNumber);
    }

    // ========================================
    // UPDATE
    // ========================================

    public void updateBatch(QualityBatchEntity batch, RepositoryCallback<Boolean> callback) {
        updateBatch(batch, GradeUpdateMode.CORRECTION, null, null, callback);
    }

    /** Persists Kernel QC evidence without changing intake grades or supplier metrics. */
    public void updateKernelQc(QualityBatchEntity batch, RepositoryCallback<Boolean> callback) {
        executor.execute(() -> {
            try {
                if (!firestoreSyncManager.isRemoteUpdate()) batch.setUpdatedAt(System.currentTimeMillis());
                database.qualityBatchDao().update(batch);
                if (!firestoreSyncManager.isRemoteUpdate()) {
                    syncManager.queueForSync("quality_batch", batch.getId(), SyncEntity.SyncAction.UPDATE);
                    syncManager.triggerAutoSync();
                }
                mainHandler.post(() -> callback.onSuccess(true));
            } catch (Exception e) {
                Log.e(TAG, "Error updating kernel QC", e);
                mainHandler.post(() -> callback.onError(e.getMessage() == null ? "Unable to save Kernel QC" : e.getMessage()));
            }
        });
    }

    public void updateBatch(QualityBatchEntity batch, GradeUpdateMode mode, String regradeNote,
                            String regradeBy, RepositoryCallback<Boolean> callback) {
        executor.execute(() -> {
            try {
                boolean qcOfficer = new com.afrinuts.farmos.utils.SessionManager(context).getUserRole()
                        == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER;
                QualityBatchEntity previous = database.qualityBatchDao().getBatchById(batch.getId());
                QualityBatchEntity target = batch;
                if (qcOfficer && batch.isRcn()) {
                    target = database.qualityBatchDao().getBatchById(batch.getId());
                    if (target == null) throw new IllegalStateException("Batch not found");
                    copyIntakeFields(batch, target);
                }
                if (!firestoreSyncManager.isRemoteUpdate()) {
                    target.setUpdatedAt(System.currentTimeMillis());
                }
                // ✅ Step 2: recompute grade before persisting
                applyComputedGrade(target, mode, regradeNote, regradeBy);

                boolean hadRecordedPurchaseRate = target.getPurchasePricePerKgFcfa() > 0
                        || (previous != null && previous.getPurchasePricePerKgFcfa() > 0);
                if (target.getPurchasePricePerKgFcfa() <= 0 && previous != null && previous.getPurchasePricePerKgFcfa() > 0)
                    target.setPurchasePricePerKgFcfa(previous.getPurchasePricePerKgFcfa());
                target.setSimulation(target.isSimulation() || (target.getBatchNumber()!=null && target.getBatchNumber().toUpperCase(java.util.Locale.ROOT).startsWith("SIM")));
                if (target.getWeightKg() > 0 && target.getPurchasePricePerKgFcfa() > 0)
                    target.setPurchaseAmountFcfa(Math.round(target.getWeightKg() * target.getPurchasePricePerKgFcfa()));

                database.qualityBatchDao().update(target);
                Log.d(TAG, "Quality batch updated locally: " + batch.getId()
                        + " productType=" + batch.getProductType()
                        + " grade=" + batch.getQualityGrade());

                if (!firestoreSyncManager.isRemoteUpdate()) {
                    syncManager.queueForSync("quality_batch", batch.getId(), SyncEntity.SyncAction.UPDATE);
                    if (!qcOfficer && batch.getSupplierId() != null) {
                        long supplierId = batch.getSupplierId();
                        SupplierEntity supplier = database.supplierDao().getSupplierById(supplierId);
                        if (supplier != null) {
                            supplier.setAverageQualityScore(calculateSupplierAverageQualityScore(supplierId));
                            supplier.setUpdatedAt(System.currentTimeMillis());
                            database.supplierDao().update(supplier);
                            if(com.afrinuts.farmos.data.sync.SyncRoles.internal(
                                    new com.afrinuts.farmos.utils.SessionManager(context).getUserRole()))
                                syncManager.queueForSync("suppliers", supplierId, SyncEntity.SyncAction.UPDATE);
                        }
                    }
                }

                // A QC save that makes the persisted lot saleable also puts it in Trace/In Store.
                // Ensure completes before the UI reports success; existing traces are untouched.
                if (target.isSaleable()) {
                    try {
                        new TraceabilityAutoCreator(context, target.getFarmId())
                                .ensureTraceabilityForBatch(target);
                    } catch (Exception traceError) {
                        throw new IllegalStateException("QC was saved, but traceability could not be created for lot "
                                + target.getBatchNumber() + ". Please retry the QC save.", traceError);
                    }
                }
                boolean pathBReject = target.getIntakeGrade() == QualityBatchEntity.QualityGrade.REJECT && hadRecordedPurchaseRate;
                String financeCapacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(
                        new com.afrinuts.farmos.utils.SessionManager(context).getUserRole(),
                        new com.afrinuts.farmos.utils.SessionManager(context).getBusinessRoles());
                if (("CEO".equals(financeCapacity)||"CFO".equals(financeCapacity))
                        && (target.isSaleable() || pathBReject) && target.getWeightKg() > 0 && target.getPurchaseAmountFcfa() > 0) {
                    com.afrinuts.farmos.data.local.entity.SupplierEntity supplier = target.getSupplierId()==null?null:database.supplierDao().getSupplierById(target.getSupplierId());
                    new com.afrinuts.farmos.utils.AccountingCore(context,farmId).postIntake(target,supplier==null?"":""+supplier.getName());
                }
                if (!firestoreSyncManager.isRemoteUpdate()) syncManager.triggerAutoSync();

                mainHandler.post(() -> callback.onSuccess(true));

            } catch (IllegalArgumentException e) {
                Log.w(TAG, "Batch held for re-inspection: " + e.getMessage());
                mainHandler.post(() -> callback.onError(e.getMessage()));
            } catch (Exception e) {
                Log.e(TAG, "Error updating quality batch", e);
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }


    private void copyIntakeFields(QualityBatchEntity form, QualityBatchEntity target) {
        target.setMoistureContent(form.getMoistureContent());
        target.setNutCountPerKg(form.getNutCountPerKg());
        target.setDefectiveRate(form.getDefectiveRate());
        target.setKorSampleGrams(form.getKorSampleGrams());
        target.setKorKernelGrams(form.getKorKernelGrams());
        target.setKorGPerKg(form.getKorGPerKg());
        target.setMouldyRate(form.getMouldyRate());
        target.setImmatureRate(form.getImmatureRate());
        target.setInsectDamagedRate(form.getInsectDamagedRate());
        target.setShrivelledRate(form.getShrivelledRate());
        target.setForeignMatter(form.getForeignMatter());
        target.setDryingMethod(form.getDryingMethod());
        target.setInspectionDate(form.getInspectionDate());
        target.setInspectedBy(form.getInspectedBy());
        target.setNotes(form.getNotes());
    }

    private void applyComputedGrade(QualityBatchEntity batch, GradeUpdateMode mode,
                                    String regradeNote, String regradeBy) {
        // Existing grade + score computation
        QualityBatchEntity.QualityGrade computedGrade = QualityGradeCalculator.toEntityGrade(QualityGradeCalculator.grade(batch));
        batch.setQualityGrade(computedGrade);

        if (batch.isKernel()) {
            batch.setKernelQualityScore(QualityGradeCalculator.kernelScore(batch));
            batch.setQualityScore(batch.getKernelQualityScore());
        } else {
            batch.setRcnQualityScore(QualityGradeCalculator.rcnScore(batch));
            batch.setQualityScore(batch.getRcnQualityScore());
            if (mode == GradeUpdateMode.REGRADE) {
                batch.setRegradeGrade(computedGrade);
                batch.setRegradeRcnQualityScore(batch.getRcnQualityScore());
                batch.setRegradeDate(System.currentTimeMillis());
                batch.setRegradeBy(regradeBy);
                batch.setRegradeNote(regradeNote);
            } else {
                batch.setIntakeGrade(computedGrade);
                batch.setIntakeRcnQualityScore(batch.getRcnQualityScore());
            }

            // ✅ Derive kernelRatio for RCN from korGPerKg so the field is never
            // a stale zero sitting next to a real KOR. 280 g/kg → 28%.
            if (batch.getKorGPerKg() > 0) {
                batch.setKernelRatio(batch.getKorGPerKg() / 10.0);
            } else {
                batch.setKernelRatio(0);
            }
        }

        if (!QualityGradeCalculator.defectsConsistent(batch)) {
            throw new IllegalArgumentException(
                    "Defect sum (mouldy+immature+insectDamaged+shrivelled) does not " +
                            "equal defectiveRate within ±0.5%. Hold for re-inspection.");
        }
    }




    // ========================================
    // ANALYTICS
    // ========================================

    public CompletableFuture<Double> getAverageMoisture() {
        return CompletableFuture.supplyAsync(() ->
                database.qualityBatchDao().getAverageMoisture(farmId), executor);
    }

    // In QualityBatchRepository.java
    public List<RevenueEntity> getRevenuesByBatchIdSync(long batchId) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException(
                    "getRevenuesByBatchIdSync called from main thread — call on a background executor");
        }
        return database.revenueDao().getRevenuesByBatchId(batchId);
    }

    public CompletableFuture<Double> getAverageDefectiveRate() {
        return CompletableFuture.supplyAsync(() ->
                database.qualityBatchDao().getAverageDefectiveRate(farmId), executor);
    }

    public CompletableFuture<Double> getAverageKernelRatio() {
        return CompletableFuture.supplyAsync(() ->
                database.qualityBatchDao().getAverageKernelRatio(farmId), executor);
    }

    public CompletableFuture<Double> getAverageQualityScore() {
        return CompletableFuture.supplyAsync(() ->
                database.qualityBatchDao().getAverageQualityScore(farmId), executor);
    }

    public CompletableFuture<Integer> getTotalBatchCount() {
        return CompletableFuture.supplyAsync(() ->
                database.qualityBatchDao().getTotalBatchCount(farmId), executor);
    }

    public CompletableFuture<Double> getTotalProcessedWeight() {
        return CompletableFuture.supplyAsync(() ->
                database.qualityBatchDao().getTotalProcessedWeight(farmId), executor);
    }

    public CompletableFuture<List<QualityBatchEntity>> getLowQualityBatches() {
        return CompletableFuture.supplyAsync(() ->
                database.qualityBatchDao().getLowQualityBatches(farmId), executor);
    }

    public CompletableFuture<List<QualityBatchEntity>> getTopQualityBatches() {
        return CompletableFuture.supplyAsync(() ->
                database.qualityBatchDao().getTopQualityBatches(farmId), executor);
    }

    // ========================================
    // SYNC FROM FIRESTORE
    // ========================================

    public void syncBatchFromFirestore(DocumentSnapshot document) {
        executor.execute(() -> {
            try {
                QualityBatchEntity batch = EntityMapper.mapToQualityBatch(document);
                if (batch != null) {
                    QualityBatchEntity existing = database.qualityBatchDao().getBatchById(batch.getId());
                    if (existing == null) {
                        database.qualityBatchDao().insert(batch);
                        Log.d(TAG, "Synced new quality batch: " + batch.getBatchNumber());
                    } else {
                        if (batch.getUpdatedAt() > existing.getUpdatedAt()) {
                            database.qualityBatchDao().update(batch);
                            Log.d(TAG, "Synced updated quality batch: " + batch.getBatchNumber());
                        }
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error syncing quality batch from Firestore", e);
            }
        });
    }

    public void shutdown() {
        executor.shutdown();
    }
}
