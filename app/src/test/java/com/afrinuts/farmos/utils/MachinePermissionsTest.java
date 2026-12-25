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
        assertFalse(AccessMap.canViewMachines(UserRole.SUPERVISOR, ""));
        assertFalse(AccessMap.canRecordDowntime(UserRole.SUPERVISOR, ""));
        assertTrue(AccessMap.canViewMachines(UserRole.SUPERVISOR, "NDC_SUPERVISOR"));
        assertTrue(AccessMap.canRecordDowntime(UserRole.SUPERVISOR, "NDC_SUPERVISOR"));
        assertFalse(AccessMap.canViewMachines(UserRole.SUPERVISOR, "FIELD_SUPERVISOR"));
        assertFalse(AccessMap.canRecordDowntime(UserRole.SUPERVISOR, "FIELD_SUPERVISOR"));
        for (UserRole role : new UserRole[]{UserRole.OPERATOR}) {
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
        for(int stage:new int[]{3,5,6})
            assertEquals(1800,MachineStore.recordedMinutes("{\"Time\":\"30\"}",stage),0);
        assertEquals(0,MachineStore.recordedMinutes("{\"Time\":30}",4),0);
        assertEquals(15,MachineStore.recordedMinutes("{\"Duration (minutes)\":15}",4),0);
        assertEquals(20,MachineStore.recordedMinutes("{\"Time (minutes)\":20}",7),0);
        assertEquals(0,MachineStore.recordedMinutes("{\"Rest time\":20}",6),0);
        assertEquals(0,MachineStore.recordedMinutes("invalid",3),0);
    }
    @Test public void stageAndCauseOrderIsStable() {
        assertEquals(9, MachineStore.STAGES.length);
        assertEquals("Stage 4 of 9 — Shelling / cutting", MachineStore.stageLabel(4));
        assertEquals("Stage not assigned", MachineStore.stageLabel(0));
        assertArrayEquals(new String[]{"Material starvation", "Power", "Machine", "Maintenance"}, MachineStore.CAUSES);
        assertEquals(MachineStore.legacyId(1,4," Sheller "), MachineStore.legacyId(1,4,"sheller"));
        assertNotEquals(MachineStore.legacyId(1,4,"sheller"), MachineStore.legacyId(2,4,"sheller"));
    }
    @Test public void downtimeEditsRespectOwnerAndStage() {
        com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity d =
                new com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity();
        d.farmId=1;d.stage=4;d.createdById="operator";
        com.afrinuts.farmos.data.local.entity.UserEntity u =
                new com.afrinuts.farmos.data.local.entity.UserEntity("operator","Operator",UserRole.OPERATOR,"","","",1);
        u.setPlantStage(4);
        assertTrue(MachineStore.canEditDowntime(u,d));
        d.createdById="other";assertFalse(MachineStore.canEditDowntime(u,d));
        u.setRole(UserRole.SUPERVISOR);assertFalse(MachineStore.canEditDowntime(u,d));
        u.setBusinessRoles("NDC_SUPERVISOR");assertTrue(MachineStore.canEditDowntime(u,d));
        u.setRole(UserRole.OWNER);assertTrue(MachineStore.canEditDowntime(u,d));
        u.setFarmId(2);assertFalse(MachineStore.canEditDowntime(u,d));
        u.setFarmId(1);d.deletedAt=1;assertFalse(MachineStore.canEditDowntime(u,d));
    }
    @Test public void editedAndDeletedDowntimeRecalculateTotals() {
        long now=System.currentTimeMillis();
        com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity d =
                new com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity();
        d.date=now;d.minutes=15;d.cause="Material starvation";
        MachineStore.Entry before=new MachineStore.Entry();MachineStore.includeDowntime(before,d,now);
        assertArrayEquals(new int[]{15,0,0,0},before.minutes);
        d.cause="Power";
        MachineStore.Entry edited=new MachineStore.Entry();MachineStore.includeDowntime(edited,d,now);
        assertArrayEquals(new int[]{0,15,0,0},edited.minutes);
        d.deletedAt=now;
        MachineStore.Entry deleted=new MachineStore.Entry();MachineStore.includeDowntime(deleted,d,now);
        assertEquals(0,deleted.total());assertTrue(deleted.records.isEmpty());
    }
    @Test public void syncAcceptsOnlyAnAncestorRevision() {
        com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity d =
                new com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity();
        d.historyJson="[{\"before\":{\"revision\":1,\"updatedAt\":100}},{\"before\":{\"revision\":2,\"updatedAt\":200}}]";
        assertTrue(MachineStore.containsRevision(d,1,100));
        assertTrue(MachineStore.containsRevision(d,2,200));
        assertFalse(MachineStore.containsRevision(d,2,201));
        assertFalse(MachineStore.containsRevision(d,3,300));
    }
}
