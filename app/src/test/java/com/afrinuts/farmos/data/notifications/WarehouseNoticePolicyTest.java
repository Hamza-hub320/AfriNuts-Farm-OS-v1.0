package com.afrinuts.farmos.data.notifications;
import org.junit.Test;
import static org.junit.Assert.*;
public class WarehouseNoticePolicyTest {
    @Test public void openDirectedPutawayIsVisibleForEveryZoneAndUnit(){
        assertTrue(WarehouseNoticePolicy.driverCanSee("OPEN","FORKLIFT_OPERATOR","PUTAWAY"));
        assertTrue(WarehouseNoticePolicy.driverCanSee("OPEN","FORKLIFT_OPERATOR","PICK"));
        assertTrue(WarehouseNoticePolicy.driverCanSee("OPEN","FORKLIFT_OPERATOR","DISPATCH"));
        assertTrue(WarehouseNoticePolicy.driverCanSee("OPEN","FORKLIFT_OPERATOR","EXIT"));
    }
    @Test public void managementUsesOnlyOpenDirectedEvents(){
        assertTrue(WarehouseNoticePolicy.managementCanSee("OPEN","DISPATCH"));
        assertTrue(WarehouseNoticePolicy.managementCanSee("OPEN","PUTAWAY"));
        assertFalse(WarehouseNoticePolicy.managementCanSee("DONE","DISPATCH"));
        assertFalse(WarehouseNoticePolicy.managementCanSee("CANCELLED","PUTAWAY"));
        assertFalse(WarehouseNoticePolicy.managementCanSee("OPEN","UNKNOWN"));
    }
    @Test public void closedAndOtherRecipientsStayHidden(){
        assertFalse(WarehouseNoticePolicy.driverCanSee("DONE","FORKLIFT_OPERATOR","PUTAWAY"));
        assertFalse(WarehouseNoticePolicy.driverCanSee("OPEN","SUPERVISOR","PUTAWAY"));
        assertFalse(WarehouseNoticePolicy.driverCanSee("OPEN","FORKLIFT_OPERATOR","UNKNOWN"));
    }
    @Test public void stagingIsSupervisorOnly() {
        assertTrue(WarehouseNoticePolicy.managementCanSee("OPEN","STAGING_READY"));
        assertFalse(WarehouseNoticePolicy.driverCanSee("OPEN","FORKLIFT_OPERATOR","STAGING_READY"));
        assertFalse(WarehouseNoticePolicy.managementCanSee("DONE","STAGING_READY"));
        assertFalse(WarehouseNoticePolicy.managementCanSee("ACKNOWLEDGED","STAGING_READY"));
    }
}
