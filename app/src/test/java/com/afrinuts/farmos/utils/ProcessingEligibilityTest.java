package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProcessingEligibilityTest {
    @Test public void onlyPlantInitiatorsCanSend() {
        assertTrue(AccessMap.canSendToProcessing(UserRole.OWNER, ""));
        assertTrue(AccessMap.canSendToProcessing(UserRole.CEO, ""));
        assertTrue(AccessMap.canSendToProcessing(UserRole.SUPERVISOR, ""));
        for (String role : new String[]{"CFO","COO","NDC_MANAGER"})
            assertTrue(AccessMap.canSendToProcessing(UserRole.MANAGER, role));
        assertFalse(AccessMap.canSendToProcessing(UserRole.MANAGER, "FARM_DIRECTOR"));
        for (UserRole role : new UserRole[]{UserRole.OPERATOR,UserRole.FORKLIFT_OPERATOR,UserRole.QC_OFFICER,UserRole.FIELD_OFFICER})
            assertFalse(AccessMap.canSendToProcessing(role, ""));
    }
}
