package com.afrinuts.farmos.utils;

import static org.junit.Assert.*;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import org.junit.Test;

public class SupervisorAreaAccessTest {
    @Test public void supervisorAreaRequiresExactlyOneRoleAndSupervisorLogin() {
        assertEquals("FIELD", AccessMap.supervisorArea(UserRole.SUPERVISOR, "FIELD_SUPERVISOR"));
        assertEquals("NDC", AccessMap.supervisorArea(UserRole.SUPERVISOR, "NDC_SUPERVISOR"));
        assertNull(AccessMap.supervisorArea(UserRole.SUPERVISOR, ""));
        assertNull(AccessMap.supervisorArea(UserRole.SUPERVISOR, "FIELD_SUPERVISOR,NDC_SUPERVISOR"));
        assertNull(AccessMap.supervisorArea(UserRole.MANAGER, "FIELD_SUPERVISOR"));
    }

    @Test public void fieldAndNdcDoorsStaySeparate() {
        assertArrayEquals(new String[]{"BLOCKS", "SUPPLIERS", "TASKS", "WORKERS", "WORKFORCE"},
                AccessMap.farmTabs(UserRole.SUPERVISOR, "FIELD_SUPERVISOR"));
        assertArrayEquals(new String[]{"TASKS", "WORKERS", "WORKFORCE"},
                AccessMap.farmTabs(UserRole.SUPERVISOR, "NDC_SUPERVISOR"));
        assertFalse(AccessMap.canOpenHub(5, UserRole.SUPERVISOR, "FIELD_SUPERVISOR"));
        assertTrue(AccessMap.canOpenHub(5, UserRole.SUPERVISOR, "NDC_SUPERVISOR"));
        assertFalse(AccessMap.canOpenHub(5, UserRole.SUPERVISOR, ""));
        assertTrue(AccessMap.canUseFab("ADD_TASK", UserRole.SUPERVISOR, "FIELD_SUPERVISOR"));
        assertFalse(AccessMap.canUseFab("ADD_TASK", UserRole.SUPERVISOR, ""));
        assertTrue(AccessMap.canUseFab("WAREHOUSE_CONFIRM", UserRole.SUPERVISOR, "NDC_SUPERVISOR"));
        assertFalse(AccessMap.canUseFab("WAREHOUSE_CONFIRM", UserRole.SUPERVISOR, "FIELD_SUPERVISOR"));
    }
}
