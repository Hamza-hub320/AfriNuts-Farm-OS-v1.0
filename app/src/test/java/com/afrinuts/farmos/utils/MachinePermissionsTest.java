package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import com.afrinuts.farmos.data.repository.MachineStore;
import org.junit.Test;
import static org.junit.Assert.*;

public class MachinePermissionsTest {
    @Test public void managementCanManageAndRecord() {
        assertTrue(AccessMap.canManageMachines(UserRole.OWNER, ""));
        assertTrue(AccessMap.canManageMachines(UserRole.CEO, ""));
        assertTrue(AccessMap.canManageMachines(UserRole.MANAGER, "CFO"));
        assertTrue(AccessMap.canManageMachines(UserRole.MANAGER, "Sales, COO"));
        assertFalse(AccessMap.canManageMachines(UserRole.MANAGER, "Sales"));
    }
    @Test public void operatingRolesHaveScopedPermissions() {
        for (UserRole role : new UserRole[]{UserRole.SUPERVISOR, UserRole.OPERATOR}) {
            assertTrue(AccessMap.canViewMachines(role, ""));
            assertTrue(AccessMap.canRecordDowntime(role, ""));
            assertFalse(AccessMap.canManageMachines(role, ""));
        }
        for (UserRole role : new UserRole[]{UserRole.QC_OFFICER, UserRole.COMPLIANCE_OFFICER,
                UserRole.FORKLIFT_OPERATOR, UserRole.FIELD_OFFICER}) {
            assertFalse(AccessMap.canViewMachines(role, ""));
            assertFalse(AccessMap.canRecordDowntime(role, ""));
        }
    }
    @Test public void throughputRequiresRecordedDuration() {
        assertEquals(30,MachineStore.recordedMinutes("{\"Time\":\"30\"}"),0);
        assertEquals(15,MachineStore.recordedMinutes("{\"Duration (minutes)\":15}"),0);
        assertEquals(0,MachineStore.recordedMinutes("{\"Rest time\":20}"),0);
        assertEquals(0,MachineStore.recordedMinutes("invalid"),0);
    }
    @Test public void stageAndCauseOrderIsStable() {
        assertEquals(9, MachineStore.STAGES.length);
        assertEquals("Stage 4 of 9 — Shelling / cutting", MachineStore.stageLabel(4));
        assertEquals("Stage not assigned", MachineStore.stageLabel(0));
        assertArrayEquals(new String[]{"Material starvation", "Power", "Machine", "Maintenance"}, MachineStore.CAUSES);
        assertEquals(MachineStore.legacyId(1,4," Sheller "), MachineStore.legacyId(1,4,"sheller"));
        assertNotEquals(MachineStore.legacyId(1,4,"sheller"), MachineStore.legacyId(2,4,"sheller"));
    }
}
