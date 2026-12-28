package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class OrganicInputDeletionPolicyTest {
    @Test public void deleteDoorIsOwnerAndCeoOnly() {
        assertTrue(OrganicInputDeletionPolicy.canDelete(UserRole.OWNER));
        assertTrue(OrganicInputDeletionPolicy.canDelete(UserRole.CEO));
        assertFalse(OrganicInputDeletionPolicy.canDelete(UserRole.COMPLIANCE_OFFICER));
        assertFalse(OrganicInputDeletionPolicy.canDelete(UserRole.QC_OFFICER));
        assertFalse(OrganicInputDeletionPolicy.canDelete(UserRole.MANAGER));
    }

    @Test public void deleteRequiresAReasonBeforeAnyAuditCanBeCreated() {
        assertEquals("A typed reason is required", OrganicInputDeletionPolicy.reasonError("  "));
        assertNull(OrganicInputDeletionPolicy.reasonError("Test entry — not a real application"));
        assertEquals("Keep the reason under 1,000 characters", OrganicInputDeletionPolicy.reasonError(repeat('x', 1001)));
    }

    @Test public void remoteRemoveKeepsOnlyLocallyUnresolvedCreateOrUpdate() {
        SyncEntity pendingCreate = item(SyncEntity.SyncAction.CREATE, SyncEntity.SyncStatus.PENDING);
        SyncEntity failedUpdate = item(SyncEntity.SyncAction.UPDATE, SyncEntity.SyncStatus.FAILED);
        assertTrue(OrganicInputDeletionPolicy.shouldRetainForRemoteRemoval(Arrays.asList(pendingCreate, failedUpdate)));
        assertFalse(OrganicInputDeletionPolicy.shouldRetainForRemoteRemoval(Collections.singletonList(
                item(SyncEntity.SyncAction.CREATE, SyncEntity.SyncStatus.COMPLETED))));
        assertFalse(OrganicInputDeletionPolicy.shouldRetainForRemoteRemoval(Collections.singletonList(
                item(SyncEntity.SyncAction.DELETE, SyncEntity.SyncStatus.PENDING))));
        assertFalse(OrganicInputDeletionPolicy.shouldRetainForRemoteRemoval(null));
    }

    private static SyncEntity item(SyncEntity.SyncAction action, SyncEntity.SyncStatus status) {
        SyncEntity item = new SyncEntity("organic_inputs", "ORG-2026-001", "1", action);
        item.setStatus(status);
        return item;
    }

    private static String repeat(char value, int count) {
        StringBuilder text = new StringBuilder(count);
        for (int i = 0; i < count; i++) text.append(value);
        return text.toString();
    }
}
