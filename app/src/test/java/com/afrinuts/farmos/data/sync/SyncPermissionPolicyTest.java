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

    @Test public void fieldOfficerActivationIsNarrow() {
        assertTrue(SyncPermissionPolicy.canSyncFieldActivation(UserRole.FIELD_OFFICER, SyncAction.UPDATE, true));
        assertFalse(SyncPermissionPolicy.canSyncFieldActivation(UserRole.FIELD_OFFICER, SyncAction.UPDATE, false));
        assertFalse(SyncPermissionPolicy.canSyncFieldActivation(UserRole.FIELD_OFFICER, SyncAction.DELETE, true));
        assertFalse(SyncPermissionPolicy.canSyncFieldActivation(UserRole.SUPERVISOR, SyncAction.UPDATE, true));
    }

    @Test public void fieldOfficerCanOnlyCreateRcnDeliveries() {
        assertTrue(SyncPermissionPolicy.canSyncFieldDelivery(UserRole.FIELD_OFFICER, SyncAction.CREATE, true));
        assertFalse(SyncPermissionPolicy.canSyncFieldDelivery(UserRole.FIELD_OFFICER, SyncAction.UPDATE, true));
        assertFalse(SyncPermissionPolicy.canSyncFieldDelivery(UserRole.FIELD_OFFICER, SyncAction.DELETE, true));
        assertFalse(SyncPermissionPolicy.canSyncFieldDelivery(UserRole.FIELD_OFFICER, SyncAction.CREATE, false));
    }

    @Test public void deliveryDialogUsesOnboardingGate() {
        for (UserRole role : new UserRole[]{UserRole.OWNER, UserRole.MANAGER, UserRole.CEO, UserRole.FIELD_OFFICER})
            assertTrue(com.afrinuts.farmos.utils.AccessMap.canOnboardSuppliers(role));
        for (UserRole role : UserRole.values()) {
            if (role != UserRole.OWNER && role != UserRole.MANAGER && role != UserRole.CEO && role != UserRole.FIELD_OFFICER)
                assertFalse(com.afrinuts.farmos.utils.AccessMap.canOnboardSuppliers(role));
        }
    }

    @Test public void permissionFailuresAreDistinguishedFromTransientErrors() {
        assertTrue(SyncPermissionPolicy.isPermissionMessage("PERMISSION_DENIED: suppliers/14"));
        assertTrue(SyncPermissionPolicy.isPermissionMessage("ExecutionException: PERMISSION_DENIED"));
        assertFalse(SyncPermissionPolicy.isPermissionMessage("UNAVAILABLE"));
        assertFalse(SyncPermissionPolicy.isPermissionMessage(null));
    }
    @Test public void journeyWritesFollowRoleAndAction() {
        assertTrue(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.QC_OFFICER,"quality_batch",SyncAction.UPDATE,true,true));
        assertTrue(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.QC_OFFICER,"batch_traceability",SyncAction.CREATE,true,true));
        assertFalse(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.QC_OFFICER,"quality_batch",SyncAction.CREATE,true,true));
        assertFalse(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.QC_OFFICER,"batch_traceability",SyncAction.UPDATE,true,true));
        assertFalse(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.QC_OFFICER,"master_traceability",SyncAction.CREATE,true,true));
        assertFalse(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.FIELD_OFFICER,"quality_batch",SyncAction.UPDATE,true,true));
        assertFalse(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.FORKLIFT_OPERATOR,"quality_batch",SyncAction.UPDATE,true,true));
        assertFalse(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.MANAGER,"quality_batch",SyncAction.CREATE,true,true));
        assertTrue(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.FIELD_OFFICER,"quality_batch",SyncAction.CREATE,true,true));
        assertTrue(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.QC_OFFICER,"quality_batch",SyncAction.UPDATE,true,true));
        assertFalse(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.MANAGER,"quality_batch",SyncAction.UPDATE,true,true));
        assertTrue(SyncPermissionPolicy.canSyncJourneyRecord(UserRole.MANAGER,"quality_batch",SyncAction.UPDATE,true,true,"CFO"));
    }

    @Test public void taskWritesFollowInternalAndSupervisorAreaRules() {
        assertTrue(SyncPermissionPolicy.canSyncTask(UserRole.MANAGER, SyncAction.CREATE,
                "NDC", "LOADING", "other", "manager", "COMMERCIAL_DIRECTOR"));
        assertFalse(SyncPermissionPolicy.canSyncTask(UserRole.MANAGER, SyncAction.CREATE,
                "NDC", "HARVEST", "other", "manager", "COMMERCIAL_DIRECTOR"));
        assertTrue(SyncPermissionPolicy.canSyncTask(UserRole.SUPERVISOR, SyncAction.CREATE,
                "FIELD", "HARVEST", "sup", "sup", "FIELD_SUPERVISOR"));
        assertFalse(SyncPermissionPolicy.canSyncTask(UserRole.SUPERVISOR, SyncAction.CREATE,
                "NDC", "LOADING", "sup", "sup", "FIELD_SUPERVISOR"));
        assertFalse(SyncPermissionPolicy.canSyncTask(UserRole.SUPERVISOR, SyncAction.CREATE,
                "FIELD", "HARVEST", "other", "sup", "FIELD_SUPERVISOR"));
    }

    @Test public void integrityWritesFollowInternalFieldAndOwnerSupervisorRules() {
        assertTrue(SyncPermissionPolicy.canSyncIntegrityFinding(UserRole.MANAGER, SyncAction.CREATE,
                null, "manager", "COMMERCIAL_DIRECTOR"));
        assertTrue(SyncPermissionPolicy.canSyncIntegrityFinding(UserRole.FIELD_OFFICER, SyncAction.CREATE,
                null, "field", ""));
        assertTrue(SyncPermissionPolicy.canSyncIntegrityFinding(UserRole.SUPERVISOR, SyncAction.UPDATE,
                "sup", "sup", "NDC_SUPERVISOR"));
        assertFalse(SyncPermissionPolicy.canSyncIntegrityFinding(UserRole.SUPERVISOR, SyncAction.UPDATE,
                "other", "sup", "NDC_SUPERVISOR"));
        assertFalse(SyncPermissionPolicy.canSyncIntegrityFinding(UserRole.SUPERVISOR, SyncAction.CREATE,
                null, "sup", "NDC_SUPERVISOR"));
    }
}
