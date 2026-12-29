package com.afrinuts.farmos.data.remote;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;

import com.afrinuts.farmos.data.local.entity.AuditEntity;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import com.afrinuts.farmos.data.model.OrganicInputDeletionAudit;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.AttendanceEntity;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.BlockEntity;
import com.afrinuts.farmos.data.local.entity.CertificationEntity;
import com.afrinuts.farmos.data.local.entity.DocumentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseEntity;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.data.local.entity.InspectionEntity;
import com.afrinuts.farmos.data.local.entity.PhotoEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.MasterBatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.RevenueEntity;
import com.afrinuts.farmos.data.local.entity.SupplierCommitmentEntity;
import com.afrinuts.farmos.data.local.entity.SupplierDisputeEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.SupplierInspectionEntity;
import com.afrinuts.farmos.data.local.entity.SupplierScoreSnapshotEntity;
import com.afrinuts.farmos.data.local.entity.TaskAssignmentHistoryEntity;
import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.local.entity.VerificationEntity;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;
import com.google.firebase.storage.UploadTask;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

public class FirebaseManager {
    private static final String TAG = "FirebaseManager";

    private static FirebaseManager instance;
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private FirebaseStorage storage;

    // Collection names
    public static final String COLLECTION_FARMS = "farms";
    private static final String COLLECTION_USERS = "users";

    // Subcollection names (under farms/{farmId}/)
    private static final String SUBCOLLECTION_BLOCKS = "blocks";
    private static final String SUBCOLLECTION_EXPENSES = "expenses";
    private static final String SUBCOLLECTION_REVENUES = "revenues";
    public static final String SUBCOLLECTION_TASKS = "tasks";
    private static final String SUBCOLLECTION_PHOTOS = "photos";
    public static final String SUBCOLLECTION_TASK_ASSIGNMENTS = "task_assignments";
    private static final String SUBCOLLECTION_QUALITY_BATCHES = "quality_batches";
    private static final String SUBCOLLECTION_RCN_QUALITY_BATCHES = "rcn_quality_batches";
    private static final String SUBCOLLECTION_KERNEL_QUALITY_BATCHES = "kernel_quality_batches";
    private static final String SUBCOLLECTION_SUPPLIERS = "suppliers";


    private FirebaseManager() {
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        storage = FirebaseStorage.getInstance();
    }

    public static synchronized FirebaseManager getInstance() {
        if (instance == null) {
            instance = new FirebaseManager();
        }
        return instance;
    }

    // ========================================
    // AUTHENTICATION
    // ========================================

    public interface AuthCallback {
        void onSuccess(FirebaseUser user);
        void onError(String error);
    }

    public void signInWithEmail(String email, String password, AuthCallback callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(authResult -> {
                    callback.onSuccess(authResult.getUser());
                })
                .addOnFailureListener(e -> {
                    callback.onError(e.getMessage());
                });
    }

    public void signUpWithEmail(String email, String password, AuthCallback callback) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(authResult -> {
                    callback.onSuccess(authResult.getUser());
                })
                .addOnFailureListener(e -> {
                    callback.onError(e.getMessage());
                });
    }

    public void signUpWithSecondaryApp(String email, String password, AuthCallback callback) {
        final FirebaseApp secondaryApp;
        try {
            FirebaseApp defaultApp = FirebaseApp.getInstance();
            secondaryApp = FirebaseApp.initializeApp(
                    defaultApp.getApplicationContext(),
                    defaultApp.getOptions(),
                    "secondary");
            if (secondaryApp == null) {
                callback.onError("Unable to initialize secondary Firebase app");
                return;
            }
        } catch (Exception e) {
            callback.onError(e.getMessage() == null ? "Unable to initialize secondary Firebase app" : e.getMessage());
            return;
        }

        FirebaseAuth.getInstance(secondaryApp)
                .createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(task -> {
                    try {
                        if (task.isSuccessful() && task.getResult() != null && task.getResult().getUser() != null) {
                            callback.onSuccess(task.getResult().getUser());
                        } else {
                            Exception error = task.getException();
                            callback.onError(error == null || error.getMessage() == null
                                    ? "Firebase user creation failed" : error.getMessage());
                        }
                    } finally {
                        secondaryApp.delete();
                    }
                });
    }

    public void signOut() {
        auth.signOut();
    }

    public FirebaseUser getCurrentUser() {
        return auth.getCurrentUser();
    }

    public boolean isUserLoggedIn() {
        return auth.getCurrentUser() != null;
    }

    // ========================================
    // FARM OPERATIONS
    // ========================================

    public void saveFarm(FarmEntity farm, String farmId) {
        Map<String, Object> farmMap = new HashMap<>();
        farmMap.put("id", farmId);
        farmMap.put("name", farm.getName());
        farmMap.put("location", farm.getLocation());
        farmMap.put("totalHectares", farm.getTotalHectares());
        farmMap.put("cashewHectares", farm.getCashewHectares());
        farmMap.put("treesPerHectare", farm.getTreesPerHectare());
        farmMap.put("plantingYear", farm.getPlantingYear());
        farmMap.put("createdAt", farm.getCreatedAt());
        farmMap.put("updatedAt", System.currentTimeMillis());

        db.collection(COLLECTION_FARMS).document(farmId)
                .set(farmMap)
                .addOnSuccessListener(aVoid -> Log.d(TAG, "Farm saved: " + farmId))
                .addOnFailureListener(e -> Log.e(TAG, "Error saving farm", e));
    }

    public Task<DocumentSnapshot> getFarm(String farmId) {
        return db.collection(COLLECTION_FARMS).document(farmId).get();
    }

    public void clearLegacyPlantingYearIfUnplanted(String farmId) {
        DocumentReference farm = db.collection(COLLECTION_FARMS).document(farmId);
        farm.get().addOnSuccessListener(snapshot -> {
            if (!snapshot.exists()) {
                Log.i(TAG, "Planting year repair skipped; farm document does not exist: " + farmId);
                return;
            }
            Object storedYear = snapshot.get("plantingYear");
            if (!(storedYear instanceof Number) || ((Number) storedYear).doubleValue() != 2024.0) {
                Log.i(TAG, "Planting year repair skipped; remote value is not legacy 2024 for farm " + farmId);
                return;
            }
            farm.collection("blocks").get().addOnSuccessListener(blocks -> {
                for (com.google.firebase.firestore.DocumentSnapshot block : blocks.getDocuments()) {
                    Object plantedValue = block.get("plantedDate");
                    if (plantedValue instanceof Number && ((Number) plantedValue).longValue() > 0) {
                        Log.i(TAG, "Planting year repair skipped; a dated planted block exists for farm " + farmId);
                        return;
                    }
                }
                farm.update("plantingYear", null)
                        .addOnSuccessListener(unused -> Log.i(TAG, "Cleared remote legacy plantingYear 2024 for farm " + farmId))
                        .addOnFailureListener(error -> Log.w(TAG, "Could not clear remote legacy plantingYear for farm " + farmId, error));
            }).addOnFailureListener(error -> Log.w(TAG, "Could not check remote block dates for planting year repair on farm " + farmId, error));
        }).addOnFailureListener(error -> Log.w(TAG, "Could not read farm for planting year repair: " + farmId, error));
    }

    // ========================================
// USER OPERATIONS
// ========================================

    public void saveUser(UserEntity user, String farmId) {
        Map<String, Object> userMap = new HashMap<>();

        // ALWAYS store both uid and localId
        if (user.getUid() != null && !user.getUid().isEmpty()) {
            userMap.put("uid", user.getUid());
        } else {
            // For PIN users, store null uid
            userMap.put("uid", null);
        }

        userMap.put("localId", user.getLocalId());
        userMap.put("farmId", farmId);
        userMap.put("name", user.getName());
        userMap.put("role", user.getRole().name());
        userMap.put("phone", user.getPhone());
        userMap.put("email", user.getEmail());
        userMap.put("authMethod", user.getAuthMethod().name());
        userMap.put("isActive", user.isActive());
        userMap.put("createdAt", user.getCreatedAt());
        userMap.put("updatedAt", System.currentTimeMillis());

        // Improved document ID selection:
        String docId;

        // ALWAYS prefer uid if available (prevents duplicates)
        if (user.getUid() != null && !user.getUid().isEmpty()) {
            docId = user.getUid();
            Log.d(TAG, "Saving Firebase Auth user with UID docId: " + docId);
        } else if (user.getEmail() != null && !user.getEmail().isEmpty()) {
            // Fallback: use email if UID missing (important for migration cases)
            docId = user.getEmail();
            Log.d(TAG, "Saving user with EMAIL docId (fallback): " + docId);
        } else {
            // Last fallback: local compound key
            docId = farmId + "_" + user.getLocalId();
            Log.d(TAG, "Saving PIN user with LOCAL docId: " + docId);
        }

        db.collection(COLLECTION_USERS).document(docId)
                .set(userMap, SetOptions.merge())
                .addOnSuccessListener(aVoid -> Log.d(TAG, "User saved: " + docId))
                .addOnFailureListener(e -> Log.e(TAG, "Error saving user", e));
    }

    // ========================================
    // BLOCK OPERATIONS - UPDATED to use subcollections
    // ========================================

    public Task<QuerySnapshot> getBlocksForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_BLOCKS)
                .get();
    }

    // ========================================
// EXPENSE OPERATIONS - UPDATED to use subcollections
// ========================================

    public void saveExpense(ExpenseEntity expense, String farmId) throws Exception {
        Map<String, Object> expenseMap = new HashMap<>();
        expenseMap.put("id", expense.getId());
        expenseMap.put("farmId", farmId);
        expenseMap.put("blockId", expense.getBlockId());

        // ✅ Add new fields for procurement tracking
        expenseMap.put("batchId", expense.getBatchId());
        expenseMap.put("supplierId", expense.getSupplierId());
        expenseMap.put("batchNumber", expense.getBatchNumber());
        expenseMap.put("supplierName", expense.getSupplierName());

        expenseMap.put("category", expense.getCategory().name());
        expenseMap.put("amount", expense.getAmount());
        expenseMap.put("date", expense.getDate());
        expenseMap.put("description", expense.getDescription());
        expenseMap.put("receiptPath", expense.getReceiptPath());
        expenseMap.put("firestoreId", expense.getFirestoreId());
        expenseMap.put("createdAt", expense.getCreatedAt());
        expenseMap.put("updatedAt", System.currentTimeMillis());

        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_EXPENSES)
                    .document(String.valueOf(expense.getId()))
                    .set(expenseMap));
            Log.d(TAG, "Expense saved: " + expense.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving expense: " + expense.getId(), e);
            throw new Exception("Failed to save expense to Firestore", e);
        }
    }

    public Task<QuerySnapshot> getExpensesForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_EXPENSES)
                .get();
    }

    // In FirebaseManager.java - Add this method

    public void saveExpenseMap(Map<String, Object> expenseMap, String farmId, long expenseId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_EXPENSES)
                    .document(String.valueOf(expenseId))
                    .set(expenseMap));
            Log.d(TAG, "Expense saved to Firestore: " + expenseId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving expense: " + expenseId, e);
            throw new Exception("Failed to save expense to Firestore", e);
        }
    }

// ========================================
// REVENUE OPERATIONS - UPDATED to use subcollections
// ========================================

    public void saveRevenue(RevenueEntity revenue, String farmId) throws Exception {
        Map<String, Object> revenueMap = EntityMapper.revenueToMap(revenue);
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_REVENUES)
                    .document(String.valueOf(revenue.getId()))
                    .set(revenueMap));
            Log.d(TAG, "Revenue saved: " + revenue.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving revenue: " + revenue.getId(), e);
            throw new Exception("Failed to save revenue to Firestore", e);
        }
    }

    public Task<QuerySnapshot> getRevenuesForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_REVENUES)
                .get();
    }
    // ========================================
    // TASK OPERATIONS - UPDATED to use subcollections
    // ========================================

    public void saveTask(TaskEntity task, String farmId) throws Exception {
        long numericFarmId = Long.parseLong(farmId);
        if (task.getFarmId() != numericFarmId) {
            throw new IllegalArgumentException("Task farmId does not match Firestore farm path");
        }
        Map<String, Object> taskMap = EntityMapper.taskToMap(task);

        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_TASKS)
                    .document(String.valueOf(task.getId()))
                    .set(taskMap));
            Log.d(TAG, "Task saved: " + task.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving task: " + task.getId(), e);
            throw new Exception("Failed to save task to Firestore", e);
        }
    }

    public Task<QuerySnapshot> getTasksForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_TASKS)
                .get();
    }

    // ========================================
    // PHOTO OPERATIONS
    // ========================================

    public interface PhotoUploadCallback {
        void onSuccess(String downloadUrl);
        void onError(String error);
        void onProgress(double progress);
    }

    // Callback for Firestore operations (success/error, no return value)
    public interface FirestoreCallback {
        void onSuccess();
        void onError(String error);
    }

    // In FirebaseManager.java
    public void uploadPhoto(File photoFile, String photoId, String farmId,
                            Long blockId, Long taskId, Long expenseId,
                            PhotoUploadCallback callback) {
        uploadPhoto(photoFile, photoId, farmId, blockId, taskId, expenseId, null, callback);
    }

    public void uploadPhoto(File photoFile, String photoId, String farmId,
                            Long blockId, Long taskId, Long expenseId, String inspectionId,
                            PhotoUploadCallback callback) {

        // Build the path without reassigning the reference
        String path;

        // Determine the correct path based on attachment type
        if (blockId != null && blockId > 0) {
            path = "farms/" + farmId + "/blocks/" + blockId + "/photos/" + photoId + ".jpg";
        } else if (taskId != null && taskId > 0) {
            path = "farms/" + farmId + "/tasks/" + taskId + "/photos/" + photoId + ".jpg";
        } else if (expenseId != null && expenseId > 0) {
            path = "farms/" + farmId + "/expenses/" + expenseId + "/photos/" + photoId + ".jpg";
        } else if (inspectionId != null && !inspectionId.isEmpty()) {
            path = "farms/" + farmId + "/photos/" + photoId + ".jpg";
        } else {
            path = "farms/" + farmId + "/photos/" + photoId + ".jpg";
        }

        final String finalPath = path;  // Make it final for lambda

        StorageReference storageRef = storage.getReference().child(finalPath);

        Log.d(TAG, "Uploading photo to: " + finalPath);

        UploadTask uploadTask = storageRef.putFile(Uri.fromFile(photoFile));

        uploadTask.addOnProgressListener(taskSnapshot -> {
            double progress = (100.0 * taskSnapshot.getBytesTransferred()) / taskSnapshot.getTotalByteCount();
            callback.onProgress(progress);
        }).addOnSuccessListener(taskSnapshot -> {
            storageRef.getDownloadUrl().addOnSuccessListener(uri -> {
                Log.d(TAG, "Photo uploaded successfully: " + uri.toString());
                callback.onSuccess(uri.toString());
            }).addOnFailureListener(e -> {
                Log.e(TAG, "Failed to get download URL", e);
                callback.onError(e.getMessage());
            });
        }).addOnFailureListener(e -> {
            Log.e(TAG, "Upload failed", e);
            callback.onError(e.getMessage());
        });
    }

    public void savePhotoMetadata(PhotoEntity photo, String farmId, String downloadUrl) {
        Map<String, Object> photoMap = new HashMap<>();
        photoMap.put("id", photo.getId());
        photoMap.put("farmId", farmId);
        photoMap.put("blockId", photo.getBlockId());
        photoMap.put("taskId", photo.getTaskId());
        photoMap.put("expenseId", photo.getExpenseId());
        photoMap.put("inspectionId", photo.getInspectionId());
        photoMap.put("filePath", downloadUrl);
        photoMap.put("caption", photo.getCaption());
        photoMap.put("takenAt", photo.getTakenAt());
        photoMap.put("photoType", photo.getPhotoType());
        photoMap.put("createdAt", photo.getCreatedAt());
        photoMap.put("updatedAt", System.currentTimeMillis());

        String docId = String.valueOf(photo.getId());
        Log.d(TAG, "Saving photo metadata to: farms/" + farmId + "/photos/" + docId);

        db.collection("farms")
                .document(farmId)
                .collection("photos")
                .document(docId)
                .set(photoMap)
                .addOnSuccessListener(aVoid -> Log.d(TAG, "Photo metadata saved"))
                .addOnFailureListener(e -> Log.e(TAG, "Failed to save metadata", e));
    }

    // Overloaded version with callback
    public void savePhotoMetadata(PhotoEntity photo, String farmId, String downloadUrl, FirestoreCallback callback) {
        Map<String, Object> photoMap = new HashMap<>();
        photoMap.put("id", photo.getId());
        photoMap.put("farmId", farmId);
        photoMap.put("blockId", photo.getBlockId());
        photoMap.put("taskId", photo.getTaskId());
        photoMap.put("expenseId", photo.getExpenseId());
        photoMap.put("inspectionId", photo.getInspectionId());
        photoMap.put("filePath", downloadUrl);
        photoMap.put("caption", photo.getCaption());
        photoMap.put("takenAt", photo.getTakenAt());
        photoMap.put("photoType", photo.getPhotoType());
        photoMap.put("createdAt", photo.getCreatedAt());
        photoMap.put("updatedAt", System.currentTimeMillis());

        String docId = String.valueOf(photo.getId());
        Log.d(TAG, "📝 Saving photo metadata to: farms/" + farmId + "/photos/" + docId);

        db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_PHOTOS)
                .document(docId)
                .set(photoMap)
                .addOnSuccessListener(aVoid -> {
                    Log.d(TAG, "✅ Photo metadata saved");
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "❌ Failed to save metadata", e);
                    if (callback != null) callback.onError(e.getMessage());
                });
    }

    public Task<QuerySnapshot> getPhotosForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_PHOTOS)
                .get();
    }

    public Task<QuerySnapshot> getPhotosForBlock(String farmId, long blockId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_PHOTOS)
                .whereEqualTo("blockId", blockId)
                .get();
    }

    // ========================================
    //  TASK ASSIGNMENT OPERATIONS
    // ========================================

    public void saveAssignment(TaskAssignmentHistoryEntity assignment, String farmId) throws Exception {
        assignment.setWorkArea(readParentTaskArea(farmId, assignment.getTaskId()));
        Map<String, Object> assignmentMap = new HashMap<>();
        assignmentMap.put("id", assignment.getId());
        assignmentMap.put("taskId", assignment.getTaskId());
        assignmentMap.put("assignedTo", assignment.getAssignedTo());
        assignmentMap.put("assignedAt", assignment.getAssignedAt());
        assignmentMap.put("unassignedAt", assignment.getUnassignedAt());
        assignmentMap.put("farmId", farmId);
        assignmentMap.put("workArea", assignment.getWorkArea());
        assignmentMap.put("updatedAt", System.currentTimeMillis());

        try {
            // Save under farms/{farmId}/task_assignments/{assignmentId}
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_TASK_ASSIGNMENTS)
                    .document(String.valueOf(assignment.getId()))
                    .set(assignmentMap));
            Log.d(TAG, "Assignment saved to Firestore: " + assignment.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving assignment", e);
            throw new Exception("Failed to save assignment to Firestore", e);
        }
    }

    public void deleteAssignment(String farmId, long assignmentId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection("task_assignments")
                    .document(String.valueOf(assignmentId))
                    .delete());
            Log.d(TAG, "✅ Assignment deleted: " + assignmentId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "❌ Error deleting assignment", e);
            throw new Exception("Failed to delete assignment from Firestore", e);
        }
    }

    // ========================================
    // SYNC OPERATIONS
    // ========================================

    public interface SyncCallback {
        void onComplete();
        void onError(String error);
    }

    public void syncAllData(String farmId, SyncCallback callback) {
        List<Task<?>> tasks = new ArrayList<>();

        // Add all data fetching tasks
        tasks.add(getBlocksForFarm(farmId));
        tasks.add(getExpensesForFarm(farmId));
        tasks.add(getTasksForFarm(farmId));
        tasks.add(getPhotosForFarm(farmId));

        Tasks.whenAllComplete(tasks)
                .addOnSuccessListener(results -> {
                    callback.onComplete();
                })
                .addOnFailureListener(e -> {
                    callback.onError(e.getMessage());
                });
    }

    // ========================================
// QUALITY BATCH OPERATIONS
// ========================================

    public void updateRcnIntake(QualityBatchEntity batch, String farmId) throws Exception {
        Map<String, Object> all = EntityMapper.qualityBatchToMap(batch);
        Map<String, Object> fields = new HashMap<>();
        for (String key : new String[]{"moistureContent", "nutCountPerKg", "defectiveRate", "kernelRatio",
                "qualityGrade", "intakeGrade", "intakeRcnQualityScore", "qualityScore", "rcnQualityScore",
                "korGPerKg", "korSampleGrams", "korKernelGrams", "mouldyRate", "immatureRate",
                "insectDamagedRate", "shrivelledRate", "foreignMatter", "dryingMethod", "inspectionDate",
                "inspectedBy", "notes", "purchasePricePerKgFcfa", "purchaseAmountFcfa", "updatedAt"}) fields.put(key, all.get(key));
        Tasks.await(db.collection(COLLECTION_FARMS).document(farmId)
                .collection(SUBCOLLECTION_RCN_QUALITY_BATCHES).document(String.valueOf(batch.getId())).update(fields));
    }

    public void updateRcnKernelQc(QualityBatchEntity batch, String farmId) throws Exception {
        Map<String,Object> all=EntityMapper.qualityBatchToMap(batch);
        Map<String,Object> fields=new HashMap<>();
        for(String key:new String[]{"kernelMoistureContent","kernelNutCountPerKg","kernelDefectiveRate",
                "brokenKernels","aflatoxinPpb","aflatoxinB1Ppb","heavyMetalsPpb","pesticideResiduePpb",
                "kernelQualityScore","testResults","kernelQcDate","kernelQcBy","kernelQcVerdict","updatedAt"})
            fields.put(key,all.get(key));
        Tasks.await(db.collection(COLLECTION_FARMS).document(farmId)
            .collection(SUBCOLLECTION_RCN_QUALITY_BATCHES).document(String.valueOf(batch.getId())).update(fields));
    }

    public void createQcTrace(com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity trace, String farmId) throws Exception {
        if (trace.getQualityBatchId() == null) throw new IllegalArgumentException("Batch required");
        com.google.firebase.firestore.DocumentSnapshot batch = Tasks.await(db.collection(COLLECTION_FARMS)
                .document(farmId).collection(SUBCOLLECTION_RCN_QUALITY_BATCHES)
                .document(String.valueOf(trace.getQualityBatchId())).get(com.google.firebase.firestore.Source.SERVER));
        com.google.firebase.firestore.QuerySnapshot existing = Tasks.await(db.collection(COLLECTION_FARMS)
                .document(farmId).collection("batch_traceability")
                .whereEqualTo("qualityBatchId", trace.getQualityBatchId())
                .get(com.google.firebase.firestore.Source.SERVER));
        if (!existing.isEmpty()) {
            Log.i(TAG, "QC trace already exists for quality batch " + trace.getQualityBatchId() + "; not overwriting it");
            return;
        }
        Map<String, Object> fields = EntityMapper.batchTraceabilityToMap(trace);
        fields.remove("duplicateOfTraceId");
        fields.remove("status");
        fields.put("supplierId", batch.get("supplierId"));
        fields.put("revenueId", null); fields.put("buyer", null); fields.put("destination", null);
        fields.put("pricePerKg", 0); fields.put("totalAmount", 0);
        fields.put("kernelWeightKg", 0); fields.put("yieldPercentage", 0);
        fields.put("weightKg", batch.get("weightKg"));
        fields.put("rawWeightKg", batch.get("weightKg"));
        fields.put("batchNumber", batch.get("batchNumber"));
        fields.put("farmId", batch.get("farmId"));
        fields.put("qualityGrade", batch.get("intakeGrade"));
        Tasks.await(db.collection(COLLECTION_FARMS).document(farmId).collection("batch_traceability")
                .document(String.valueOf(trace.getId())).set(fields));
    }

    public void createFieldDelivery(QualityBatchEntity batch, String farmId) throws Exception {
        if (!batch.isRcn()) throw new IllegalArgumentException("RCN delivery required");
        Tasks.await(db.collection(COLLECTION_FARMS).document(farmId)
                .collection(SUBCOLLECTION_RCN_QUALITY_BATCHES).document(String.valueOf(batch.getId()))
                .set(EntityMapper.qualityBatchToMap(batch)));
    }

    public void saveQualityBatch(QualityBatchEntity batch, String farmId) throws Exception {
        Map<String, Object> batchMap = EntityMapper.qualityBatchToMap(batch);
        String ownCollection = batch.isKernel()
                ? SUBCOLLECTION_KERNEL_QUALITY_BATCHES
                : SUBCOLLECTION_RCN_QUALITY_BATCHES;
        String otherCollection = batch.isKernel()
                ? SUBCOLLECTION_RCN_QUALITY_BATCHES
                : SUBCOLLECTION_KERNEL_QUALITY_BATCHES;

        try {
            com.afrinuts.farmos.utils.SessionManager session = new com.afrinuts.farmos.utils.SessionManager(
                    FirebaseApp.getInstance().getApplicationContext());
            com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role = session.getUserRole();
            boolean warehouseProjection = role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.FORKLIFT_OPERATOR
                    || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OPERATOR
                    || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER;
            if (warehouseProjection) {
                // Local warehouse projections may lack supplier/block rows. Preserve their remote links.
                if (batch.getSupplierId() == null) batchMap.remove("supplierId");
                if (batch.getBlockId() == null) batchMap.remove("blockId");
                Tasks.await(db.collection(COLLECTION_FARMS).document(farmId).collection(ownCollection)
                        .document(String.valueOf(batch.getId())).set(batchMap, com.google.firebase.firestore.SetOptions.merge()));
                return;
            }
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(ownCollection)
                    .document(String.valueOf(batch.getId()))
                    .set(batchMap));
            Log.d(TAG, "Quality batch saved: " + batch.getBatchNumber());
        } catch (Exception e) {
            Log.e(TAG, "Error saving quality batch", e);
            throw new Exception("Failed to save quality batch to Firestore", e);
        }
    }

    public Task<QuerySnapshot> getQualityBatchesForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_QUALITY_BATCHES)
                .get();
    }

    public void requestBatchCancellation(QualityBatchEntity batch,String farmId) throws Exception {
        String collection=batch.isKernel()?SUBCOLLECTION_KERNEL_QUALITY_BATCHES:SUBCOLLECTION_RCN_QUALITY_BATCHES;
        Map<String,Object> fields=new HashMap<>();
        fields.put("batchStatus","CANCEL_PENDING");fields.put("cancelledBy",batch.getCancelledBy());
        if(batch.getCancelledByName()!=null) fields.put("cancelledByName",batch.getCancelledByName());
        if(batch.getCancelledByRole()!=null) fields.put("cancelledByRole",batch.getCancelledByRole());
        fields.put("cancelReason",batch.getCancelReason());fields.put("cancelledAt",0L);
        fields.put("cancelRequestedAt",batch.getCancelRequestedAt());
        fields.put("cancelRejectedReason",null);fields.put("updatedAt",batch.getUpdatedAt());
        com.google.firebase.firestore.DocumentReference ref=db.collection(COLLECTION_FARMS)
                .document(farmId).collection(collection).document(String.valueOf(batch.getId()));
        Tasks.await(db.runTransaction(tx -> {
            com.google.firebase.firestore.DocumentSnapshot current=tx.get(ref);
            Long requested=current.getLong("cancelRequestedAt");
            if(requested!=null && requested==batch.getCancelRequestedAt()
                    && current.getString("batchStatus")!=null) return null;
            tx.update(ref,fields);
            return null;
        }));
    }


// ========================================
// SUPPLIER OPERATIONS
// ========================================

    /**
     * Save supplier to Firestore
     */
    public void activateFieldSupplier(SupplierEntity supplier, String farmId) throws Exception {
        com.google.firebase.firestore.DocumentReference ref = db.collection(COLLECTION_FARMS)
                .document(farmId).collection(SUBCOLLECTION_SUPPLIERS).document(String.valueOf(supplier.getId()));
        // The first delivery may already have been activated by another session.
        com.google.firebase.firestore.DocumentSnapshot snapshot = Tasks.await(ref.get(com.google.firebase.firestore.Source.SERVER));
        if ("ACTIVE".equals(snapshot.getString("status"))) return;
        Map<String, Object> fields = new HashMap<>();
        fields.put("status", "ACTIVE");
        fields.put("isActive", true);
        fields.put("updatedAt", supplier.getUpdatedAt());
        Tasks.await(ref.update(fields));
    }

    public void saveSupplier(SupplierEntity supplier, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.supplierToMap(supplier);
        Task<Void> task = db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_SUPPLIERS)
                .document(String.valueOf(supplier.getId()))
                .set(data);

        Tasks.await(task);
        Log.d(TAG, "Saved supplier to Firestore: " + supplier.getName());
    }

    /**
     * Delete supplier from Firestore
     */
    public void deleteSupplier(String farmId, long supplierId) throws Exception {
        Task<Void> task = db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_SUPPLIERS)
                .document(String.valueOf(supplierId))
                .delete();

        Tasks.await(task);
        Log.d(TAG, "Deleted supplier from Firestore: " + supplierId);
    }

    public Task<QuerySnapshot> getSuppliersForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_SUPPLIERS)
                .get();
    }

    // ========================================
    // BATCH TRACEABILITY OPERATIONS
    // ========================================

    public void saveBatchTraceability(BatchTraceabilityEntity traceability, String farmId) throws Exception {
        Map<String, Object> traceabilityMap = EntityMapper.batchTraceabilityToMap(traceability);

        try {
            com.google.firebase.firestore.CollectionReference traces = db.collection(COLLECTION_FARMS)
                    .document(farmId).collection("batch_traceability");
            com.google.firebase.firestore.DocumentReference target;
            if (traceability.getDuplicateOfTraceId() != null) {
                target = traces.document(String.valueOf(traceability.getId()));
                com.google.firebase.firestore.DocumentSnapshot duplicate = Tasks.await(target.get(
                        com.google.firebase.firestore.Source.SERVER));
                if (!duplicate.exists()) throw new IllegalStateException("Marked duplicate trace is missing on server");
            } else if (traceability.getQualityBatchId() != null) {
                com.google.firebase.firestore.QuerySnapshot matches = Tasks.await(traces
                        .whereEqualTo("qualityBatchId", traceability.getQualityBatchId())
                        .get(com.google.firebase.firestore.Source.SERVER));
                java.util.List<com.google.firebase.firestore.DocumentSnapshot> active = new java.util.ArrayList<>();
                for (com.google.firebase.firestore.DocumentSnapshot doc : matches.getDocuments()) {
                    if (doc.get("duplicateOfTraceId") == null) active.add(doc);
                }
                if (active.isEmpty() && !matches.isEmpty()) {
                    Object canonicalId = matches.getDocuments().get(0).get("duplicateOfTraceId");
                    if (canonicalId == null) throw new IllegalStateException("Trace duplicate has no canonical reference");
                    target = traces.document(String.valueOf(canonicalId));
                    com.google.firebase.firestore.DocumentSnapshot canonical = Tasks.await(target.get(
                            com.google.firebase.firestore.Source.SERVER));
                    if (!canonical.exists()) throw new IllegalStateException("Canonical trace referenced by duplicate is missing");
                    Object canonicalIdValue = canonical.get("id");
                    if (canonicalIdValue instanceof Number) traceabilityMap.put("id", ((Number) canonicalIdValue).longValue());
                    else {
                        Long parsedId = parseTraceDocumentId(canonical.getId());
                        if (parsedId != null) traceabilityMap.put("id", parsedId);
                    }
                    applyServerIdentity(traceabilityMap, traceability, canonical);
                } else {
                    if (active.isEmpty()) {
                        target = traces.document(String.valueOf(traceability.getId()));
                    } else {
                    active.sort((left, right) -> {
                        boolean leftHasCode = hasVerificationCode(left.getString("verificationCode"));
                        boolean rightHasCode = hasVerificationCode(right.getString("verificationCode"));
                        if (leftHasCode != rightHasCode) return leftHasCode ? -1 : 1;
                        long leftCreated = left.get("createdAt") instanceof Number
                                ? numberValue(left.get("createdAt")) : Long.MAX_VALUE;
                        long rightCreated = right.get("createdAt") instanceof Number
                                ? numberValue(right.get("createdAt")) : Long.MAX_VALUE;
                        int byCreated = Long.compare(leftCreated, rightCreated);
                        return byCreated != 0 ? byCreated : left.getId().compareTo(right.getId());
                    });
                    com.google.firebase.firestore.DocumentSnapshot canonical = active.get(0);
                    String canonicalCode = canonical.getString("verificationCode");
                    for (int i = 1; i < active.size(); i++) {
                        com.google.firebase.firestore.DocumentSnapshot duplicate = active.get(i);
                        String duplicateCode = duplicate.getString("verificationCode");
                        if (hasVerificationCode(duplicateCode) && hasVerificationCode(canonicalCode)
                                && !canonicalCode.equals(duplicateCode)) {
                            Log.e(TAG, "Conflicting trace verification identities; earliest minted trace retained for "
                                    + traceability.getBatchNumber());
                        }
                        Object canonicalId = canonical.get("id");
                        if (canonicalId == null) canonicalId = parseTraceDocumentId(canonical.getId());
                        if (canonicalId != null && duplicate.get("duplicateOfTraceId") == null) {
                            Tasks.await(duplicate.getReference().update("duplicateOfTraceId", canonicalId));
                        }
                    }
                    target = canonical.getReference();
                    Object canonicalId = canonical.get("id");
                    if (canonicalId instanceof Number) traceabilityMap.put("id", ((Number) canonicalId).longValue());
                    else {
                        Long parsedId = parseTraceDocumentId(canonical.getId());
                        if (parsedId != null) traceabilityMap.put("id", parsedId);
                    }
                    applyServerIdentity(traceabilityMap, traceability, canonical);
                    }
                }
            } else {
                target = traces.document(String.valueOf(traceability.getId()));
            }
            Tasks.await(target.set(traceabilityMap, SetOptions.merge()));
            saveTraceFinance(farmId, "batch", traceability.getId(), traceability.getBatchNumber(), null,
                    traceability.getBuyer(), traceability.getDestination(), traceability.getPricePerKg(),
                    traceability.getTotalAmount(), traceability.getRevenueId(), null);
            Log.d(TAG, "Batch traceability saved: " + traceability.getBatchNumber());
        } catch (Exception e) {
            Log.e(TAG, "Error saving batch traceability", e);
            throw new Exception("Failed to save batch traceability to Firestore", e);
        }
    }

    private static boolean hasVerificationCode(String code) {
        return code != null && !code.trim().isEmpty();
    }

    private static long numberValue(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    private static Long parseTraceDocumentId(String documentId) {
        try { return Long.parseLong(documentId); } catch (NumberFormatException ignored) { return null; }
    }

    private static void applyServerIdentity(Map<String, Object> map, BatchTraceabilityEntity local,
                                            com.google.firebase.firestore.DocumentSnapshot server) {
        String serverCode = server.getString("verificationCode");
        if (!hasVerificationCode(serverCode)) return;
        map.put("verificationCode", serverCode);
        boolean sameLocalIdentity = serverCode.equals(local.getVerificationCode());
        for (String field : new String[]{"digitalSignature", "verificationUrl"}) {
            Object serverValue = server.get(field);
            if (hasVerificationCode(serverValue instanceof String ? (String) serverValue : null)) {
                map.put(field, serverValue);
            } else if (!sameLocalIdentity || !hasVerificationCode(field.equals("digitalSignature")
                    ? local.getDigitalSignature() : local.getVerificationUrl())) {
                map.put(field, serverValue);
            }
        }
        Object serverSignedAt = server.get("signedAt");
        long serverStamp = numberValue(serverSignedAt);
        if (serverStamp > 0) map.put("signedAt", serverStamp);
        else if (!sameLocalIdentity || local.getSignedAt() <= 0) map.put("signedAt", serverSignedAt == null ? 0L : serverStamp);
        if (!sameLocalIdentity) {
            Log.w(TAG, "Preserved canonical server verification identity while saving " + local.getBatchNumber());
        }
    }

    public void deleteBatchTraceability(String farmId, long traceabilityId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection("batch_traceability")
                    .document(String.valueOf(traceabilityId))
                    .delete());
            Log.d(TAG, "Batch traceability deleted: " + traceabilityId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting batch traceability", e);
            throw new Exception("Failed to delete batch traceability from Firestore", e);
        }
    }

    public Task<QuerySnapshot> getBatchTraceabilityForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection("batch_traceability")
                .get();
    }


// ========================================
// SUPPLIER COMMITMENT OPERATIONS
// ========================================

    private static final String SUBCOLLECTION_SUPPLIER_COMMITMENTS = "supplier_commitments";

    public void saveSupplierCommitment(SupplierCommitmentEntity c, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.commitmentToMap(c);
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_SUPPLIER_COMMITMENTS)
                    .document(String.valueOf(c.getId()))
                    .set(data));
            Log.d(TAG, "Commitment saved: " + c.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving commitment: " + c.getId(), e);
            throw new Exception("Failed to save commitment to Firestore", e);
        }
    }

    public void deleteSupplierCommitment(String farmId, long commitmentId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_SUPPLIER_COMMITMENTS)
                    .document(String.valueOf(commitmentId))
                    .delete());
            Log.d(TAG, "Commitment deleted: " + commitmentId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting commitment", e);
            throw new Exception("Failed to delete commitment from Firestore", e);
        }
    }

// ========================================
// SUPPLIER INSPECTION OPERATIONS
// ========================================

    private static final String SUBCOLLECTION_SUPPLIER_INSPECTIONS = "supplier_inspections";

    public void saveSupplierInspection(SupplierInspectionEntity i, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.supplierInspectionToMap(i);
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_SUPPLIER_INSPECTIONS)
                    .document(String.valueOf(i.getId()))
                    .set(data));
            Log.d(TAG, "Inspection saved: " + i.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving inspection: " + i.getId(), e);
            throw new Exception("Failed to save inspection to Firestore", e);
        }
    }

    public void deleteSupplierInspection(String farmId, long inspectionId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_SUPPLIER_INSPECTIONS)
                    .document(String.valueOf(inspectionId))
                    .delete());
            Log.d(TAG, "Inspection deleted: " + inspectionId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting inspection", e);
            throw new Exception("Failed to delete inspection from Firestore", e);
        }
    }

// ========================================
// SUPPLIER DISPUTE OPERATIONS
// ========================================

    private static final String SUBCOLLECTION_SUPPLIER_DISPUTES = "supplier_disputes";

    public void saveSupplierDispute(SupplierDisputeEntity d, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.supplierDisputeToMap(d);
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_SUPPLIER_DISPUTES)
                    .document(String.valueOf(d.getId()))
                    .set(data));
            Log.d(TAG, "Dispute saved: " + d.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving dispute: " + d.getId(), e);
            throw new Exception("Failed to save dispute to Firestore", e);
        }
    }

    public void deleteSupplierDispute(String farmId, long disputeId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_SUPPLIER_DISPUTES)
                    .document(String.valueOf(disputeId))
                    .delete());
            Log.d(TAG, "Dispute deleted: " + disputeId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting dispute", e);
            throw new Exception("Failed to delete dispute from Firestore", e);
        }
    }

// ========================================
// SNAPSHOTS (write-through for tests; the
// engine writes these portal-side in production)
// ========================================

    private static final String SUBCOLLECTION_SCORE_HISTORY = "supplier_score_history";

    public void saveScoreSnapshot(SupplierScoreSnapshotEntity s, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.supplierScoreSnapshotToMap(s);
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_SCORE_HISTORY)
                    .document(String.valueOf(s.getId()))
                    .set(data));
            Log.d(TAG, "Snapshot saved: " + s.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving snapshot: " + s.getId(), e);
            throw new Exception("Failed to save snapshot to Firestore", e);
        }
    }

// ========================================
// AD-HOC EVIDENCE PHOTO UPLOAD
// ========================================
// Mirrors PhotoRepository.uploadToFirebaseStorage's mechanics, but is not
// tied to PhotoEntity: file → Storage → download URL. Nothing is written
// back to Room from here; the caller rewrites the evidenceUrls array on its
// own record. The point of having one method is so that upload ordering
// lives in exactly one place.

    public interface EvidenceUploadCallback {
        void onSuccess(String downloadUrl);
        void onError(String error);
    }

    /**
     * Uploads one evidence file to Storage under the given record path and
     * returns the download URL. The path is structured so the portal can find
     * evidence by (farmId, entityType, entityId, filename).
     *
     * Example path:
     *   farms/1/supplier_inspections/42/evidence/1730000000_a.jpg
     */
    public void uploadEvidenceFile(File file,
                                   String farmId,
                                   String entityType,
                                   long entityId,
                                   String evidenceFileName,
                                   EvidenceUploadCallback callback) {
        String path = "farms/" + farmId
                + "/" + entityType
                + "/" + entityId
                + "/evidence/" + evidenceFileName;

        StorageReference ref = storage.getReference().child(path);
        Log.d(TAG, "Uploading evidence to: " + path);

        ref.putFile(Uri.fromFile(file))
                .addOnSuccessListener(snapshot -> ref.getDownloadUrl()
                        .addOnSuccessListener(uri -> {
                            Log.d(TAG, "Evidence uploaded: " + uri);
                            callback.onSuccess(uri.toString());
                        })
                        .addOnFailureListener(e -> callback.onError(e.getMessage())))
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Evidence upload failed", e);
                    callback.onError(e.getMessage());
                });
    }

    /** Uploads a document file to an explicit Storage path and returns its download URL. */
    public void uploadDocumentFile(File file, String storagePath, EvidenceUploadCallback callback) {
        StorageReference ref = storage.getReference().child(storagePath);
        ref.putFile(Uri.fromFile(file))
                .addOnSuccessListener(snapshot -> ref.getDownloadUrl()
                        .addOnSuccessListener(uri -> callback.onSuccess(uri.toString()))
                        .addOnFailureListener(e -> callback.onError(e.getMessage())))
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

// ========================================
// MASTER TRACEABILITY OPERATIONS
// ========================================

    public void saveMasterTraceability(MasterBatchTraceabilityEntity master, String farmId) throws Exception {
        Map<String, Object> masterMap = EntityMapper.masterTraceabilityToMap(master);

        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection("master_traceability")
                    .document(String.valueOf(master.getId()))
                    .set(masterMap, SetOptions.merge()));
            saveTraceFinance(farmId, "master", master.getId(), null, master.getMasterBatchNumber(),
                    master.getBuyer(), master.getDestination(), 0, 0, null, master.getShipmentName());
            Log.d(TAG, "Master traceability saved: " + master.getMasterBatchNumber());
        } catch (Exception e) {
            Log.e(TAG, "Error saving master traceability", e);
            throw new Exception("Failed to save master traceability to Firestore", e);
        }
    }

    private void saveTraceFinance(String farmId, String kind, long id, String batchNumber,
                                  String masterBatchNumber, String buyer, String destination,
                                  double pricePerKg, double totalAmount, Long revenueId,
                                  String shipmentName) throws Exception {
        com.google.firebase.auth.FirebaseUser current = auth.getCurrentUser();
        if (current == null) return;
        com.google.firebase.firestore.DocumentSnapshot profile = Tasks.await(
                db.collection(COLLECTION_USERS).document(current.getUid()).get());
        if (!profile.exists() || Boolean.FALSE.equals(profile.getBoolean("isActive"))) return;
        String profileFarm = String.valueOf(profile.get("farmId"));
        if (!farmId.equals(profileFarm)) return;
        String role = profile.getString("role");
        Object rolesValue = profile.get("businessRoles");
        boolean cfo = false;
        if (rolesValue instanceof java.util.List) cfo = ((java.util.List<?>) rolesValue).contains("CFO");
        else if (rolesValue instanceof String) cfo = java.util.Arrays.stream(((String) rolesValue).split(","))
                .anyMatch(value -> "CFO".equalsIgnoreCase(value.trim()));
        if (!"OWNER".equals(role) && !"CEO".equals(role) && !("MANAGER".equals(role) && cfo)) return;
        Map<String, Object> finance = new HashMap<>();
        finance.put("id", kind + "-" + id); finance.put("kind", kind); finance.put("farmId", farmId);
        finance.put("traceId", String.valueOf(id)); finance.put("batchNumber", batchNumber);
        finance.put("masterBatchNumber", masterBatchNumber); finance.put("buyer", buyer);
        finance.put("destination", destination); finance.put("pricePerKg", pricePerKg);
        finance.put("totalAmount", totalAmount); finance.put("revenueId", revenueId);
        finance.put("shipmentName", shipmentName);
        finance.put("updatedAt", System.currentTimeMillis());
        Tasks.await(db.collection(COLLECTION_FARMS).document(farmId).collection("traceability_finance")
                .document(kind + "-" + id).set(finance, SetOptions.merge()));
    }

    public void deleteMasterTraceability(String farmId, long masterId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection("master_traceability")
                    .document(String.valueOf(masterId))
                    .delete());
            Log.d(TAG, "Master traceability deleted: " + masterId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting master traceability", e);
            throw new Exception("Failed to delete master traceability from Firestore", e);
        }
    }

    public Task<QuerySnapshot> getMasterTraceabilityForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection("master_traceability")
                .get();
    }


// In FirebaseManager.java - Add certification methods

// ========================================
// CERTIFICATION OPERATIONS
// ========================================

    private static final String SUBCOLLECTION_CERTIFICATIONS = "certifications";

    public void saveCertification(CertificationEntity certification, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.certificationToMap(certification);

        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_CERTIFICATIONS)
                    .document(certification.getCertificationId())
                    .set(data));
            Log.d(TAG, "✅ Certification saved to Firestore: " + certification.getCertificationId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving certification", e);
            throw new Exception("Failed to save certification to Firestore", e);
        }
    }

    public void deleteCertification(String farmId, String certificationId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_CERTIFICATIONS)
                    .document(certificationId)
                    .delete());
            Log.d(TAG, "✅ Certification deleted from Firestore: " + certificationId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting certification", e);
            throw new Exception("Failed to delete certification from Firestore", e);
        }
    }

    public Task<QuerySnapshot> getCertificationsForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_CERTIFICATIONS)
                .get();
    }

    // ========================================
// AUDIT OPERATIONS
// ========================================

    private static final String SUBCOLLECTION_AUDITS = "audits";
    public static final String SUBCOLLECTION_ORGANIC_INPUTS = "organic_inputs";
    public static final String SUBCOLLECTION_STAGE_RECORDS = "processing_stage_records";

    public void saveStageRecord(StageRecordEntity record, String farmId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS).document(farmId)
                    .collection(SUBCOLLECTION_STAGE_RECORDS).document(record.getId())
                    .set(EntityMapper.stageRecordToMap(record)));
        } catch (ExecutionException | InterruptedException e) {
            throw new Exception("Failed to save stage record to Firestore", e);
        }
    }

    public void deleteStageRecord(String farmId, String stageRecordId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS).document(farmId)
                    .collection(SUBCOLLECTION_STAGE_RECORDS).document(stageRecordId).delete());
        } catch (ExecutionException | InterruptedException e) {
            throw new Exception("Failed to delete stage record from Firestore", e);
        }
    }

    public void saveOrganicInput(OrganicInputEntity input, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.organicInputToMap(input);
        try {
            Tasks.await(db.collection(COLLECTION_FARMS).document(farmId)
                    .collection(SUBCOLLECTION_ORGANIC_INPUTS).document(input.getInputId()).set(data));
            Log.d(TAG, "Organic input saved to Firestore: " + input.getInputId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving organic input", e);
            throw new Exception("Failed to save organic input to Firestore", e);
        }
    }

    public void deleteOrganicInput(String farmId, String inputId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS).document(farmId)
                    .collection(SUBCOLLECTION_ORGANIC_INPUTS).document(inputId).delete());
            Log.d(TAG, "Organic input deleted from Firestore: " + inputId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting organic input", e);
            throw new Exception("Failed to delete organic input from Firestore", e);
        }
    }

    public void saveOrganicInputDeletionAudit(OrganicInputDeletionAudit audit, String farmId) throws Exception {
        Map<String, Object> data = new HashMap<>();
        data.put("inputId", audit.inputId);
        data.put("certificationId", audit.certificationId);
        data.put("farmId", audit.farmId);
        data.put("inputName", audit.inputName);
        data.put("inputType", audit.inputType);
        data.put("applicationDate", audit.applicationDate);
        data.put("quantity", audit.quantity);
        data.put("unit", audit.unit);
        data.put("blockId", audit.blockId);
        data.put("operator", audit.operator);
        data.put("certificationCompliance", audit.certificationCompliance);
        data.put("reason", audit.reason);
        data.put("deletedByName", audit.deletedByName);
        data.put("deletedByUid", audit.deletedByUid);
        data.put("deletedByRole", audit.deletedByRole);
        data.put("deletedAt", audit.deletedAt);
        com.google.firebase.firestore.DocumentReference ref = db.collection(COLLECTION_FARMS)
                .document(farmId).collection("organic_input_deletions").document(audit.inputId);
        try {
            DocumentSnapshot existing = Tasks.await(ref.get());
            if (existing.exists()) {
                if (audit.deletedByUid.equals(existing.getString("deletedByUid"))
                        && audit.reason.equals(existing.getString("reason"))
                        && existing.getLong("deletedAt") != null
                        && existing.getLong("deletedAt") == audit.deletedAt) return;
                throw new IllegalStateException("A different deletion audit already exists for this input.");
            }
            Tasks.await(ref.set(data));
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving organic input deletion audit", e);
            throw new Exception("Failed to save organic input deletion audit to Firestore", e);
        }
    }

    public void saveAttendance(AttendanceEntity attendance, String farmId) throws Exception {
        Tasks.await(db.collection(COLLECTION_FARMS).document(farmId)
                .collection("attendance").document(attendance.getAttendanceId())
                .set(EntityMapper.attendanceToMap(attendance)));
    }

    public void saveAudit(AuditEntity audit, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.auditToMap(audit);

        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_AUDITS)
                    .document(audit.getAuditId())
                    .set(data));
            Log.d(TAG, "✅ Audit saved to Firestore: " + audit.getAuditId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving audit", e);
            throw new Exception("Failed to save audit to Firestore", e);
        }
    }

    // In FirebaseManager.java - add these methods if missing

    public void deleteAudit(String farmId, String auditId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection("audits")
                    .document(auditId)
                    .delete());
            Log.d(TAG, "Audit deleted from Firestore: " + auditId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting audit", e);
            throw new Exception("Failed to delete audit from Firestore", e);
        }
    }

    public Task<QuerySnapshot> getAuditsForFarm(String farmId) {
        return db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_AUDITS)
                .get();
    }

    // ========================================
// INSPECTION OPERATIONS
// ========================================

    private static final String SUBCOLLECTION_INSPECTIONS = "inspections";

    public void saveInspection(InspectionEntity inspection, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.inspectionToMap(inspection);

        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_INSPECTIONS)
                    .document(inspection.getInspectionId())
                    .set(data));
            Log.d(TAG, "Inspection saved to Firestore: " + inspection.getInspectionId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving inspection", e);
            throw new Exception("Failed to save inspection to Firestore", e);
        }
    }

    public void deleteInspection(String farmId, String inspectionId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_INSPECTIONS)
                    .document(inspectionId)
                    .delete());
            Log.d(TAG, "Inspection deleted from Firestore: " + inspectionId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting inspection", e);
            throw new Exception("Failed to delete inspection from Firestore", e);
        }
    }

    // ========================================
// VERIFICATION OPERATIONS
// ========================================

    private static final String SUBCOLLECTION_VERIFICATIONS = "verifications";

    public void saveVerification(VerificationEntity verification, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.verificationToMap(verification);

        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_VERIFICATIONS)
                    .document(verification.getVerificationId())
                    .set(data));
            Log.d(TAG, "Verification saved to Firestore: " + verification.getVerificationId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving verification", e);
            throw new Exception("Failed to save verification to Firestore", e);
        }
    }

    public void deleteVerification(String farmId, String verificationId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_VERIFICATIONS)
                    .document(verificationId)
                    .delete());
            Log.d(TAG, "Verification deleted from Firestore: " + verificationId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting verification", e);
            throw new Exception("Failed to delete verification from Firestore", e);
        }
    }


    // ========================================
// DOCUMENT OPERATIONS
// ========================================

    private static final String SUBCOLLECTION_DOCUMENTS = "documents";

    public void saveDocument(DocumentEntity document, String farmId) throws Exception {
        Map<String, Object> data = EntityMapper.documentToMap(document);

        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_DOCUMENTS)
                    .document(document.getDocumentId())
                    .set(data));
            Log.d(TAG, "✅ Document saved to Firestore: " + document.getDocumentId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error saving document", e);
            throw new Exception("Failed to save document to Firestore", e);
        }
    }

    public void deleteDocument(String farmId, String documentId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_DOCUMENTS)
                    .document(documentId)
                    .delete());
            Log.d(TAG, "✅ Document deleted from Firestore: " + documentId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting document", e);
            throw new Exception("Failed to delete document from Firestore", e);
        }
    }
    // ========================================
    // DELETE OPERATIONS - UPDATED to use subcollections
    // ========================================

    public void deleteFarm(String farmId) {
        db.collection(COLLECTION_FARMS).document(farmId).delete();
    }

    public void deleteBlock(String farmId, long blockId) {
        db.collection(COLLECTION_FARMS)
                .document(farmId)
                .collection(SUBCOLLECTION_BLOCKS)
                .document(String.valueOf(blockId))
                .delete();
    }

    public void deleteExpense(String farmId, long expenseId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_EXPENSES)
                    .document(String.valueOf(expenseId))
                    .delete());
            Log.d(TAG, "Expense deleted: " + expenseId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting expense: " + expenseId, e);
            throw new Exception("Failed to delete expense from Firestore", e);
        }
    }

    public void deleteRevenue(String farmId, long revenueId) throws Exception {
        try {
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_REVENUES)
                    .document(String.valueOf(revenueId))
                    .delete());
            Log.d(TAG, "Revenue deleted: " + revenueId);
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting revenue: " + revenueId, e);
            throw new Exception("Failed to delete revenue from Firestore", e);
        }
    }

    public void deleteTask(String farmId, long taskId, List<TaskAssignmentHistoryEntity> assignments) throws Exception {
        try {
            // Step 1: Fetch ALL assignments linked to this task from Firestore
            QuerySnapshot snapshot = Tasks.await(
                    db.collection(COLLECTION_FARMS)
                            .document(farmId)
                            .collection(SUBCOLLECTION_TASK_ASSIGNMENTS)
                            .whereEqualTo("taskId", taskId)
                            .get()
            );

            // Step 2: Delete each assignment found
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                Tasks.await(doc.getReference().delete());
                Log.d(TAG, "✅ Assignment deleted: " + doc.getId());
            }

            // Step 3: Delete the task document
            Tasks.await(
                    db.collection(COLLECTION_FARMS)
                            .document(farmId)
                            .collection(SUBCOLLECTION_TASKS)
                            .document(String.valueOf(taskId))
                            .delete()
            );

            Log.d(TAG, "✅ Task deleted: " + taskId);

        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "Error deleting task: " + taskId, e);
            throw new Exception("Failed to delete task from Firestore", e);
        }
    }

    public void saveTaskAssignment(TaskAssignmentHistoryEntity assignment, String farmId) throws Exception {
        long numericFarmId = Long.parseLong(farmId);
        assignment.setWorkArea(readParentTaskArea(farmId, assignment.getTaskId()));
        Map<String, Object> assignmentMap = new HashMap<>();
        assignmentMap.put("id", assignment.getId());
        assignmentMap.put("taskId", assignment.getTaskId());
        assignmentMap.put("assignedTo", assignment.getAssignedTo());
        assignmentMap.put("assignedAt", assignment.getAssignedAt());
        assignmentMap.put("unassignedAt", assignment.getUnassignedAt());
        assignmentMap.put("farmId", numericFarmId);
        assignmentMap.put("workArea", assignment.getWorkArea());
        assignmentMap.put("createdAt", assignment.getCreatedAt());
        assignmentMap.put("updatedAt", System.currentTimeMillis());

        try {
            // ✅ Simpler path: farms/{farmId}/task_assignments/{assignmentId}
            Tasks.await(db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection("task_assignments")  // Root-level collection under farm
                    .document(String.valueOf(assignment.getId()))
                    .set(assignmentMap));
            Log.d(TAG, "✅ Assignment saved to Firestore: " + assignment.getId());
        } catch (ExecutionException | InterruptedException e) {
            Log.e(TAG, "❌ Error saving assignment", e);
            throw new Exception("Failed to save assignment to Firestore", e);
        }
    }

    private String readParentTaskArea(String farmId, long taskId) throws Exception {
        com.google.firebase.firestore.DocumentSnapshot parent = Tasks.await(db.collection(COLLECTION_FARMS)
                .document(farmId).collection("tasks").document(String.valueOf(taskId)).get());
        String area = parent == null ? null : parent.getString("workArea");
        if (!"FIELD".equals(area) && !"NDC".equals(area)) {
            throw new IllegalStateException("Parent task has no valid workArea; cannot save assignment");
        }
        return area;
    }

    // In FirebaseManager.java - add logging
    public Task<Void> saveBlockMap(Map<String, Object> blockMap, String farmId, long blockId) {
        // ✅ Log what's being saved
        Log.d(TAG, "📤 saveBlockMap: blockId=" + blockId +
                " harvestCount=" + blockMap.get("harvestCount") +
                " totalHarvest=" + blockMap.get("totalHarvestQuantity"));

        return db.collection("farms")
                .document(farmId)
                .collection("blocks")
                .document(String.valueOf(blockId))
                .set(blockMap)
                .addOnSuccessListener(aVoid -> {
                    Log.d(TAG, "Block saved to Firestore successfully");
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Failed to save block to Firestore", e);
                });
    }


    public void deletePhoto(String farmId, long photoId, PhotoUploadCallback callback) {
        // Delete from Storage first
        StorageReference photoRef = storage.getReference()
                .child("farms")
                .child(farmId)
                .child("photos")
                .child(photoId + ".jpg");

        photoRef.delete().addOnSuccessListener(aVoid -> {
            // Then delete metadata from Firestore
            db.collection(COLLECTION_FARMS)
                    .document(farmId)
                    .collection(SUBCOLLECTION_PHOTOS)
                    .document(String.valueOf(photoId))
                    .delete()
                    .addOnSuccessListener(aVoid2 -> {
                        if (callback != null) {
                            callback.onSuccess(null);
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (callback != null) {
                            callback.onError(e.getMessage());
                        }
                    });
        }).addOnFailureListener(e -> {
            if (callback != null) {
                callback.onError(e.getMessage());
            }
        });
    }
}
