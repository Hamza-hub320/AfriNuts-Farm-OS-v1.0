package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;

import java.util.List;

/** Shared rules for the chief-only organic-input delete door and remote removal reconciliation. */
public final class OrganicInputDeletionPolicy {
    private OrganicInputDeletionPolicy() {}

    public static boolean canDelete(UserEntity.UserRole role) {
        return AccessMap.canDeleteCerts(role);
    }

    /** Returns null when the typed reason is valid; otherwise returns the user-facing error. */
    public static String reasonError(String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.isEmpty()) return "A typed reason is required";
        if (value.length() > 1000) return "Keep the reason under 1,000 characters";
        return null;
    }

    public static boolean shouldRetainForRemoteRemoval(List<SyncEntity> records) {
        if (records == null) return false;
        for (SyncEntity record : records) {
            if (record != null && record.getAction() != SyncEntity.SyncAction.DELETE
                    && record.getStatus() != SyncEntity.SyncStatus.COMPLETED) return true;
        }
        return false;
    }
}
