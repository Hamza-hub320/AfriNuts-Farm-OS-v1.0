package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity;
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

    static boolean canSyncFieldActivation(UserEntity.UserRole role, SyncEntity.SyncAction action, boolean active) {
        return role == UserEntity.UserRole.FIELD_OFFICER && action == SyncEntity.SyncAction.UPDATE && active;
    }

    static boolean canSyncFieldDelivery(UserEntity.UserRole role, SyncEntity.SyncAction action, boolean rcn) {
        return role == UserEntity.UserRole.FIELD_OFFICER && action == SyncEntity.SyncAction.CREATE && rcn;
    }

    static boolean isPermissionMessage(String message) {
        return message != null && message.contains("PERMISSION_DENIED");
    }
}
