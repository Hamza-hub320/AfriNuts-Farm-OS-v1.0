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
        boolean internal = role == UserEntity.UserRole.OWNER || role == UserEntity.UserRole.CEO
                || role == UserEntity.UserRole.MANAGER || role == UserEntity.UserRole.COMPLIANCE_OFFICER;
        if (internal) return true;
        if ("quality_batch".equals(type)) {
            return (role == UserEntity.UserRole.FIELD_OFFICER && action == SyncEntity.SyncAction.CREATE && rcn)
                    || (role == UserEntity.UserRole.QC_OFFICER && action == SyncEntity.SyncAction.UPDATE && rcn);
        }
        return "batch_traceability".equals(type) && role == UserEntity.UserRole.QC_OFFICER
                && action == SyncEntity.SyncAction.CREATE && rcn && saleable;
    }

    static boolean canSyncFieldActivation(UserEntity.UserRole role, SyncEntity.SyncAction action, boolean active) {
        return role == UserEntity.UserRole.FIELD_OFFICER && action == SyncEntity.SyncAction.UPDATE && active;
    }

    static boolean canSyncFieldDelivery(UserEntity.UserRole role, SyncEntity.SyncAction action, boolean rcn) {
        return role == UserEntity.UserRole.FIELD_OFFICER && action == SyncEntity.SyncAction.CREATE && rcn;
    }

    static boolean isPermissionMessage(String message) {
        return message != null && message.contains("PERMISSION_DENIED");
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
