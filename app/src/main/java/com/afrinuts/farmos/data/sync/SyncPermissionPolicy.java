package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import com.afrinuts.farmos.data.local.entity.UserEntity;

/** Mirrors the supplier write roles in firestore.rules for queued uploads. */
final class SyncPermissionPolicy {
    private SyncPermissionPolicy() {}

    static boolean canSyncSupplier(UserEntity.UserRole role, SyncEntity.SyncAction action) {
        if (role == UserEntity.UserRole.OWNER || role == UserEntity.UserRole.CEO
                || role == UserEntity.UserRole.COMPLIANCE_OFFICER || role == UserEntity.UserRole.MANAGER)
            return true;
        return role == UserEntity.UserRole.FIELD_OFFICER && action == SyncEntity.SyncAction.CREATE;
    }

    static boolean canSyncJourneyRecord(UserEntity.UserRole role, String type, SyncEntity.SyncAction action,
                                        boolean rcn, boolean saleable) {
        return canSyncJourneyRecord(role, type, action, rcn, saleable, "");
    }

    static boolean canSyncJourneyRecord(UserEntity.UserRole role, String type, SyncEntity.SyncAction action,
                                        boolean rcn, boolean saleable, String businessRoles) {
        if ("quality_batch".equals(type) && rcn) {
            if (action == SyncEntity.SyncAction.CREATE)
                return role == UserEntity.UserRole.FIELD_OFFICER
                        || (role == UserEntity.UserRole.SUPERVISOR
                        && "FIELD".equals(com.afrinuts.farmos.utils.AccessMap.supervisorArea(role, businessRoles)));
            if (action == SyncEntity.SyncAction.UPDATE)
                return role == UserEntity.UserRole.QC_OFFICER || role == UserEntity.UserRole.OWNER
                        || role == UserEntity.UserRole.CEO
                        || (role == UserEntity.UserRole.MANAGER
                        && "CFO".equals(com.afrinuts.farmos.utils.AccessMap.financeCapacity(role, businessRoles)));
            return false;
        }
        boolean internal = role == UserEntity.UserRole.OWNER || role == UserEntity.UserRole.CEO
                || role == UserEntity.UserRole.MANAGER || role == UserEntity.UserRole.COMPLIANCE_OFFICER;
        if (internal) return true;
        if ("quality_batch".equals(type)) return false;
        return "batch_traceability".equals(type) && role == UserEntity.UserRole.QC_OFFICER
                && action == SyncEntity.SyncAction.CREATE && rcn && saleable;
    }

    static boolean canSyncIntegrityFinding(UserRole role, SyncEntity.SyncAction action,
                                           String ownerId, String sessionUid, String businessRoles) {
        if (role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER
                || role == UserRole.COMPLIANCE_OFFICER) return action != SyncEntity.SyncAction.DELETE;
        if (role == UserRole.FIELD_OFFICER)
            return action == SyncEntity.SyncAction.CREATE || action == SyncEntity.SyncAction.UPDATE;
        return role == UserRole.SUPERVISOR && action == SyncEntity.SyncAction.UPDATE
                && sessionUid != null && sessionUid.equals(ownerId)
                && com.afrinuts.farmos.utils.AccessMap.supervisorArea(role, businessRoles) != null;
    }

    static boolean canSyncTask(UserRole role, SyncEntity.SyncAction action, String workArea,
                               String type, String ownerId, String sessionUid, String businessRoles) {
        if (!taskTypeMatchesArea(workArea, type)) return false;
        boolean internal = role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER
                || role == UserRole.COMPLIANCE_OFFICER;
        if (internal) return true;
        String area = com.afrinuts.farmos.utils.AccessMap.supervisorArea(role, businessRoles);
        if (area == null || !area.equals(workArea)) return false;
        if (action == SyncEntity.SyncAction.CREATE || action == SyncEntity.SyncAction.DELETE)
            return sessionUid != null && sessionUid.equals(ownerId);
        return action == SyncEntity.SyncAction.UPDATE;
    }

    static boolean taskTypeMatchesArea(String area, String type) {
        if (area == null || type == null) return false;
        if ("FIELD".equals(area)) return java.util.Arrays.asList("CLEARING", "PLOWING", "PLANTING", "REPLACEMENT",
                "FERTILIZING", "PRUNING", "WEEDING", "HARVEST", "IRRIGATION", "MAINTENANCE", "OTHER").contains(type);
        return "NDC".equals(area) && java.util.Arrays.asList("LOADING", "UNLOADING", "CLEANING",
                "MAINTENANCE", "CONTRACTOR_WORK", "OTHER").contains(type);
    }

    static boolean canSyncFieldActivation(UserEntity.UserRole role, SyncEntity.SyncAction action, boolean active) {
        return role == UserEntity.UserRole.FIELD_OFFICER && action == SyncEntity.SyncAction.UPDATE && active;
    }

    static boolean canSyncFieldDelivery(UserEntity.UserRole role, SyncEntity.SyncAction action, boolean rcn) {
        return role == UserEntity.UserRole.FIELD_OFFICER && action == SyncEntity.SyncAction.CREATE && rcn;
    }

    static boolean isPermissionMessage(String message) {
        return message != null && (message.contains("PERMISSION_DENIED")
                || ExpenseReceiptFailures.UPLOAD_DENIED.equals(ExpenseReceiptFailures.code(message))
                || ExpenseReceiptFailures.RECORD_DENIED.equals(ExpenseReceiptFailures.code(message)));
    }

    static boolean shouldDeferPermissionFailure(SyncEntity.SyncStatus status, String message) {
        return status == SyncEntity.SyncStatus.FAILED && isPermissionMessage(message);
    }

    static String permissionRetryInstruction(UserRole role) {
        if (role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER)
            return "Retry from Sync Center.";
        if (role == UserRole.FIELD_OFFICER)
            return "Ask an authorized account to retry this item.";
        return "Retry from Settings → Sync Now.";
    }

    static String permissionError(UserRole role, String collection, String documentId) {
        return "PERMISSION_DENIED: " + collection + "/" + documentId
                + " · " + permissionRetryInstruction(role);
    }
}
