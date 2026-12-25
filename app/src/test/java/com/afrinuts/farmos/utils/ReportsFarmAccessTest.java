package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReportsFarmAccessTest {
    private static final String[] CEO_TABS = {"QUALITY", "TRACEABILITY", "BULK", "REPORTS"};

    @Test public void reportsHubMatrixMatchesAgreedRoles() {
        assertTrue(AccessMap.canOpenReportsHub(UserRole.OWNER, ""));
        assertTrue(AccessMap.canOpenReportsHub(UserRole.CEO, ""));
        assertTrue(AccessMap.canOpenReportsHub(UserRole.MANAGER, "CFO"));
        assertTrue(AccessMap.canOpenReportsHub(UserRole.MANAGER, "COMMERCIAL_DIRECTOR"));
        assertTrue(AccessMap.canOpenReportsHub(UserRole.MANAGER, "FARM_DIRECTOR"));
        assertTrue(AccessMap.canOpenReportsHub(UserRole.MANAGER, "NDC_MANAGER"));
        assertTrue(AccessMap.canOpenReportsHub(UserRole.MANAGER, ""));
        assertTrue(AccessMap.canOpenReportsHub(UserRole.COMPLIANCE_OFFICER, ""));
        assertTrue(AccessMap.canOpenReportsHub(UserRole.QC_OFFICER, ""));
        assertFalse(AccessMap.canOpenReportsHub(UserRole.WORKER, ""));
        assertFalse(AccessMap.canOpenReportsHub(UserRole.INVESTOR, ""));
        assertFalse(AccessMap.canOpenReportsHub(UserRole.FIELD_OFFICER, ""));

        assertArrayEquals(CEO_TABS, AccessMap.hubTabs(3, UserRole.OWNER, ""));
        assertArrayEquals(CEO_TABS, AccessMap.hubTabs(3, UserRole.MANAGER, "CFO"));
        assertArrayEquals(new String[]{"TRACEABILITY", "BULK"}, AccessMap.hubTabs(3, UserRole.MANAGER, "COMMERCIAL_DIRECTOR"));
        assertArrayEquals(new String[]{"QUALITY", "TRACEABILITY", "BULK"}, AccessMap.hubTabs(3, UserRole.MANAGER, "FARM_DIRECTOR"));
        assertArrayEquals(new String[]{"QUALITY", "TRACEABILITY", "BULK"}, AccessMap.hubTabs(3, UserRole.MANAGER, "NDC_MANAGER"));
        assertArrayEquals(new String[]{"QUALITY", "TRACEABILITY"}, AccessMap.hubTabs(3, UserRole.MANAGER, ""));
        assertArrayEquals(new String[]{"QUALITY", "TRACEABILITY"}, AccessMap.hubTabs(3, UserRole.COMPLIANCE_OFFICER, ""));
        assertArrayEquals(new String[]{"QUALITY", "TRACEABILITY"}, AccessMap.hubTabs(3, UserRole.QC_OFFICER, ""));
    }

    @Test public void reportCapabilitiesAreChiefOnlyExceptIntakeQc() {
        assertTrue(AccessMap.canViewFinancialReports(UserRole.OWNER, ""));
        assertTrue(AccessMap.canViewFinancialReports(UserRole.CEO, ""));
        assertTrue(AccessMap.canViewFinancialReports(UserRole.MANAGER, "CFO"));
        assertFalse(AccessMap.canViewFinancialReports(UserRole.MANAGER, ""));
        assertFalse(AccessMap.canViewFinancialReports(UserRole.MANAGER, "COMMERCIAL_DIRECTOR"));
        assertFalse(AccessMap.canViewFinancialReports(UserRole.COMPLIANCE_OFFICER, ""));
        assertFalse(AccessMap.canViewFinancialReports(UserRole.WORKER, ""));
        assertFalse(AccessMap.canViewFinancialReports(UserRole.INVESTOR, ""));
        assertFalse(AccessMap.canViewFinancialReports(UserRole.QC_OFFICER, ""));
        assertFalse(AccessMap.canManageFinancialRecords(UserRole.MANAGER, "CFO"));
        assertTrue(AccessMap.canManageFinancialRecords(UserRole.CEO, ""));
        assertTrue(AccessMap.canCreateIntakeQc(UserRole.QC_OFFICER));
        assertTrue(AccessMap.canCreateIntakeQc(UserRole.OWNER));
        assertTrue(AccessMap.canCreateIntakeQc(UserRole.CEO));
        assertFalse(AccessMap.canCreateIntakeQc(UserRole.MANAGER));
    }

    @Test public void traceAndBulkActionsAreOwnerCeoOnly() {
        assertTrue(AccessMap.canEditTraceability(UserRole.CEO));
        assertTrue(AccessMap.canCreateMasterTraceability(UserRole.OWNER));
        assertFalse(AccessMap.canEditTraceability(UserRole.MANAGER));
        assertFalse(AccessMap.canCreateMasterTraceability(UserRole.QC_OFFICER));
        assertTrue(AccessMap.canDeleteTraceability(UserRole.OWNER));
        assertFalse(AccessMap.canDeleteTraceability(UserRole.CEO));
    }

    @Test public void farmSeeOnlyRolesKeepReadAccessButLoseMutationDoors() {
        assertTrue(AccessMap.isFarmSeeOnly(UserRole.MANAGER, "CFO"));
        assertTrue(AccessMap.isFarmSeeOnly(UserRole.MANAGER, "COMMERCIAL_DIRECTOR"));
        assertTrue(AccessMap.isFarmSeeOnly(UserRole.MANAGER, "NDC_MANAGER"));
        assertTrue(AccessMap.isFarmSeeOnly(UserRole.MANAGER, ""));
        assertTrue(AccessMap.isFarmSeeOnly(UserRole.COMPLIANCE_OFFICER, ""));
        assertFalse(AccessMap.isFarmSeeOnly(UserRole.MANAGER, "FARM_DIRECTOR"));
        assertFalse(AccessMap.isFarmSeeOnly(UserRole.CEO, ""));
        for (String action : new String[]{"ADD_BLOCK", "ADD_SUPPLIER"}) {
            assertFalse(action, AccessMap.canUseFab(action, UserRole.MANAGER, "CFO"));
            assertFalse(action, AccessMap.canUseFab(action, UserRole.MANAGER, "COMMERCIAL_DIRECTOR"));
            assertFalse(action, AccessMap.canUseFab(action, UserRole.MANAGER, "NDC_MANAGER"));
            assertFalse(action, AccessMap.canUseFab(action, UserRole.MANAGER, ""));
            assertFalse(action, AccessMap.canUseFab(action, UserRole.COMPLIANCE_OFFICER, ""));
        }
        for (String role : new String[]{"CFO", "COMMERCIAL_DIRECTOR", "NDC_MANAGER", ""})
            assertTrue("Managers may create tasks in their assigned/default area",
                    AccessMap.canUseFab("ADD_TASK", UserRole.MANAGER, role));
        assertFalse(AccessMap.canUseFab("ADD_TASK", UserRole.COMPLIANCE_OFFICER, ""));
        assertTrue(AccessMap.canUseFab("ADD_BLOCK", UserRole.MANAGER, "FARM_DIRECTOR"));
        assertTrue(AccessMap.canUseFab("ADD_SUPPLIER", UserRole.FIELD_OFFICER, ""));
        assertTrue(AccessMap.canUseFab("ADD_TASK", UserRole.WORKER, ""));
        assertFalse(AccessMap.canManageFinancialRecords(UserRole.MANAGER, "CFO"));
    }
}
