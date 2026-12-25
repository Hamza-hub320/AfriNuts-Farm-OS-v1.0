package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import com.afrinuts.farmos.utils.SessionManager;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class WarehouseSupervisorOverrideTest {
    @Test public void supervisorRequiresTypedReason() {
        SessionManager session=mock(SessionManager.class);
        when(session.getUserRole()).thenReturn(UserRole.SUPERVISOR);
        when(session.isNdcSupervisor()).thenReturn(true);
        assertFalse(WarehouseSupervisorOverride.valid(session,null));
        assertFalse(WarehouseSupervisorOverride.valid(session,"Directed putaway"));
        assertFalse(WarehouseSupervisorOverride.valid(session,"Supervisor override:  "));
        String reason=WarehouseSupervisorOverride.append("Directed putaway","Forklift unavailable");
        assertTrue(WarehouseSupervisorOverride.valid(session,reason));
        assertTrue(reason.contains("Forklift unavailable"));
        assertTrue(reason.contains("Role: SUPERVISOR"));
        assertFalse(WarehouseSupervisorOverride.valid(session,"Supervisor override:  · Role: SUPERVISOR"));
    }
    @Test public void fieldAndUnassignedSupervisorsDoNotNeedWarehouseOverride() {
        SessionManager session=mock(SessionManager.class);
        when(session.getUserRole()).thenReturn(UserRole.SUPERVISOR);
        when(session.isNdcSupervisor()).thenReturn(false);
        assertTrue(WarehouseSupervisorOverride.valid(session,null));
        assertTrue(WarehouseSupervisorOverride.valid(session,"Directed putaway"));
    }
    @Test public void driverDoesNotNeedOverride() {
        SessionManager session=mock(SessionManager.class);
        when(session.getUserRole()).thenReturn(UserRole.FORKLIFT_OPERATOR);
        assertTrue(WarehouseSupervisorOverride.valid(session,"Directed putaway"));
    }
}
