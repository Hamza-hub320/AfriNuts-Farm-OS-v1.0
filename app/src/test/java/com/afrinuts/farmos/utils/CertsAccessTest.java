package com.afrinuts.farmos.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;

import org.junit.Test;

public class CertsAccessTest {
    @Test public void appCertsRoleMatrixAndPlantBoundary() {
        for (UserRole role : new UserRole[]{UserRole.OWNER, UserRole.CEO, UserRole.COMPLIANCE_OFFICER,
                UserRole.MANAGER, UserRole.QC_OFFICER}) {
            assertTrue(role.name(), AccessMap.canOpenHub(4, role));
            assertTrue(role.name(), AccessMap.canOpenScreen("ComplianceHubActivity", role));
            assertArrayEquals(role.name(), new String[]{"PROGRAMMES", "CHECKS", "DOCUMENTS", "DUE_EXPIRING"},
                    AccessMap.hubTabs(4, role));
        }
        for (UserRole role : new UserRole[]{UserRole.SUPERVISOR, UserRole.FIELD_OFFICER,
                UserRole.OPERATOR, UserRole.FORKLIFT_OPERATOR, UserRole.WORKER, UserRole.INVESTOR}) {
            assertFalse(role.name(), AccessMap.canOpenHub(4, role));
            assertFalse(role.name(), AccessMap.canOpenScreen("CertificationDetailActivity", role));
        }
        assertFalse(AccessMap.canOpenHub(5, UserRole.COMPLIANCE_OFFICER));
        assertTrue(AccessMap.canOpenScreen("InventoryDetailActivity", UserRole.COMPLIANCE_OFFICER));
        assertEquals("Certs is only accessible to Owners, CEO, Compliance Officers, Managers and QC Officers.",
                AccessMap.hubDeniedMessage(4));
    }

    @Test public void onlyOwnerCeoAndComplianceOfficerCanEditCerts() {
        for (UserRole role : new UserRole[]{UserRole.OWNER, UserRole.CEO, UserRole.COMPLIANCE_OFFICER}) {
            assertTrue(role.name(), AccessMap.canEditCerts(role));
            assertTrue(role.name(), AccessMap.canEditOrganicInputs(role));
            assertTrue(role.name(), AccessMap.canUseFab("ADD_CERTIFICATION", role));
            assertTrue(role.name(), AccessMap.canUseFab("ADD_AUDIT", role));
            assertTrue(role.name(), AccessMap.canUseFab("ADD_INSPECTION", role));
            assertTrue(role.name(), AccessMap.canUseFab("ADD_VERIFICATION", role));
            assertTrue(role.name(), AccessMap.canUseFab("ADD_DOCUMENT", role));
        }
        for (UserRole role : new UserRole[]{UserRole.MANAGER, UserRole.QC_OFFICER, UserRole.SUPERVISOR,
                UserRole.FIELD_OFFICER, UserRole.OPERATOR, UserRole.FORKLIFT_OPERATOR, UserRole.WORKER, UserRole.INVESTOR}) {
            assertFalse(role.name(), AccessMap.canEditCerts(role));
            assertFalse(role.name(), AccessMap.canEditOrganicInputs(role));
            assertFalse(role.name(), AccessMap.canUseFab("ADD_CERTIFICATION", role));
            assertFalse(role.name(), AccessMap.canUseFab("ADD_AUDIT", role));
            assertFalse(role.name(), AccessMap.canUseFab("ADD_INSPECTION", role));
            assertFalse(role.name(), AccessMap.canUseFab("ADD_VERIFICATION", role));
            assertFalse(role.name(), AccessMap.canUseFab("ADD_DOCUMENT", role));
        }
        assertTrue(AccessMap.canDeleteCerts(UserRole.OWNER));
        assertTrue(AccessMap.canDeleteCerts(UserRole.CEO));
        assertFalse(AccessMap.canDeleteCerts(UserRole.COMPLIANCE_OFFICER));
        assertFalse(AccessMap.canDeleteCerts(UserRole.MANAGER));
        assertTrue(AccessMap.canChangeCertificationStatus(UserRole.COMPLIANCE_OFFICER));
        assertFalse(AccessMap.canChangeCertificationStatus(UserRole.MANAGER));
    }
}
