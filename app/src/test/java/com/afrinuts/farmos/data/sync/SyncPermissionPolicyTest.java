package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.SyncEntity.SyncAction;
import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import org.junit.Test;
import static org.junit.Assert.*;

public class SyncPermissionPolicyTest {
    @Test public void warehouseRolesCannotUploadSupplierUpdates() {
        assertFalse(SyncPermissionPolicy.canSyncSupplier(UserRole.FORKLIFT_OPERATOR, SyncAction.UPDATE));
        assertFalse(SyncPermissionPolicy.canSyncSupplier(UserRole.SUPERVISOR, SyncAction.UPDATE));
        assertTrue(SyncPermissionPolicy.canSyncSupplier(UserRole.OWNER, SyncAction.UPDATE));
        assertTrue(SyncPermissionPolicy.canSyncSupplier(UserRole.MANAGER, SyncAction.UPDATE));
    }

    @Test public void fieldOfficerCanOnlyAttemptSupplierCreation() {
        assertTrue(SyncPermissionPolicy.canSyncSupplier(UserRole.FIELD_OFFICER, SyncAction.CREATE));
        assertFalse(SyncPermissionPolicy.canSyncSupplier(UserRole.FIELD_OFFICER, SyncAction.UPDATE));
        assertFalse(SyncPermissionPolicy.canSyncSupplier(UserRole.FIELD_OFFICER, SyncAction.DELETE));
    }

    @Test public void permissionFailuresAreDistinguishedFromTransientErrors() {
        assertTrue(SyncPermissionPolicy.isPermissionMessage("PERMISSION_DENIED: suppliers/14"));
        assertTrue(SyncPermissionPolicy.isPermissionMessage("ExecutionException: PERMISSION_DENIED"));
        assertFalse(SyncPermissionPolicy.isPermissionMessage("UNAVAILABLE"));
        assertFalse(SyncPermissionPolicy.isPermissionMessage(null));
    }
}
