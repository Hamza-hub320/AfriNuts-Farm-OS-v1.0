package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import org.junit.Test;
import static org.junit.Assert.*;

public class PlantAccessTest {
    @Test public void plantManagerAccessUsesWholeBusinessRoleTokens() {
        for (String role : new String[]{"CFO", "COO", "NDC_MANAGER", "FARM_DIRECTOR, ndc_manager"}) {
            assertTrue(AccessMap.canOpenHub(5, UserRole.MANAGER, role));
            assertArrayEquals(new String[]{"LINE","INVENTORY","MACHINES","WAREHOUSE"},
                    AccessMap.hubTabs(5, UserRole.MANAGER, role));
            assertTrue(AccessMap.canViewMachines(UserRole.MANAGER, role));
        }
        for (String role : new String[]{"", "FARM_DIRECTOR", "COMMERCIAL_DIRECTOR", "NDC_MANAGER_ASSISTANT"}) {
            assertFalse(AccessMap.canOpenHub(5, UserRole.MANAGER, role));
            assertFalse(AccessMap.canOpenScreen("PlantHubActivity", UserRole.MANAGER, role));
        }
    }
    @Test public void ndcAccessDoesNotGrantMutationCapabilities() {
        assertFalse(AccessMap.canUseFab("RECORD_STAGE", UserRole.MANAGER, "NDC_MANAGER"));
        assertTrue(AccessMap.canUseFab("WAREHOUSE_CONFIRM", UserRole.MANAGER, "NDC_MANAGER"));
        assertTrue(AccessMap.canUseFab("WAREHOUSE_SETUP", UserRole.MANAGER, "NDC_MANAGER"));
        assertTrue(AccessMap.canRecordDowntime(UserRole.MANAGER, "NDC_MANAGER"));
        assertFalse(AccessMap.canRecordDowntime(UserRole.MANAGER, "FARM_DIRECTOR"));
        assertFalse(AccessMap.canUseFab("WAREHOUSE_SETUP", UserRole.MANAGER, "FARM_DIRECTOR"));
        assertFalse(AccessMap.canManageMachines(UserRole.MANAGER, "NDC_MANAGER"));
        assertArrayEquals(new String[]{"WAREHOUSE"}, AccessMap.hubTabs(5, UserRole.FORKLIFT_OPERATOR));
        assertFalse(AccessMap.canOpenHub(5, UserRole.FIELD_OFFICER));
        assertFalse(AccessMap.canOpenHub(5, UserRole.COMPLIANCE_OFFICER));
        assertTrue(AccessMap.canOpenHub(5, UserRole.OWNER));
        assertTrue(AccessMap.canOpenHub(5, UserRole.CEO));
        assertFalse(AccessMap.canOpenHub(5, UserRole.SUPERVISOR));
        assertTrue(AccessMap.canOpenHub(5, UserRole.SUPERVISOR, "NDC_SUPERVISOR"));
        assertFalse(AccessMap.canOpenHub(5, UserRole.SUPERVISOR, "FIELD_SUPERVISOR"));
        assertTrue(AccessMap.canOpenHub(5, UserRole.QC_OFFICER));
        assertTrue(AccessMap.canOpenHub(5, UserRole.OPERATOR));
    }
}
