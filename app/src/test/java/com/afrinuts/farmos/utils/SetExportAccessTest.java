package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SetExportAccessTest {
    @Test public void setExportIsLimitedToChiefsAndCommercialDirector() {
        assertTrue(AccessMap.canSetExport(UserRole.OWNER, ""));
        assertTrue(AccessMap.canSetExport(UserRole.CEO, ""));
        assertTrue(AccessMap.canSetExport(UserRole.MANAGER, "COMMERCIAL_DIRECTOR"));
        assertTrue(AccessMap.canSetExport(UserRole.MANAGER, "[\"COMMERCIAL_DIRECTOR\"]"));

        assertFalse(AccessMap.canSetExport(UserRole.MANAGER, ""));
        assertFalse(AccessMap.canSetExport(UserRole.MANAGER, "FARM_DIRECTOR"));
        assertFalse(AccessMap.canSetExport(UserRole.MANAGER, "NDC_MANAGER"));
        assertFalse(AccessMap.canSetExport(UserRole.MANAGER, "CFO"));
        assertFalse(AccessMap.canSetExport(UserRole.COMPLIANCE_OFFICER, "COMMERCIAL_DIRECTOR"));
        assertFalse(AccessMap.canSetExport(UserRole.QC_OFFICER, "COMMERCIAL_DIRECTOR"));
        assertFalse(AccessMap.canSetExport(UserRole.SUPERVISOR, "COMMERCIAL_DIRECTOR"));
        assertFalse(AccessMap.canSetExport(UserRole.FIELD_OFFICER, "COMMERCIAL_DIRECTOR"));
        assertFalse(AccessMap.canSetExport(UserRole.WORKER, "COMMERCIAL_DIRECTOR"));

        assertFalse(AccessMap.canEditTraceability(UserRole.MANAGER));
        assertFalse(AccessMap.canCreateMasterTraceability(UserRole.MANAGER));
        assertFalse(AccessMap.canDeleteTraceability(UserRole.MANAGER));
    }
}
