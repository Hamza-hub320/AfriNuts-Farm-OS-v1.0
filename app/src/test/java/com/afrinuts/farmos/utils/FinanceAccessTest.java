package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import org.junit.Test;
import static org.junit.Assert.*;

public class FinanceAccessTest {
    @Test public void financeRolesAndPrecedence() {
        assertEquals("CEO",AccessMap.financeCapacity(UserRole.OWNER,""));
        assertEquals("CEO",AccessMap.financeCapacity(UserRole.CEO,""));
        assertEquals("CFO",AccessMap.financeCapacity(UserRole.MANAGER,"COMMERCIAL_DIRECTOR,CFO"));
        assertEquals("COMMERCIAL_DIRECTOR",AccessMap.financeCapacity(UserRole.MANAGER,"COMMERCIAL_DIRECTOR"));
        assertFalse(AccessMap.canOpenFinance(UserRole.MANAGER,""));
        assertTrue(AccessMap.canOpenHub(2,UserRole.MANAGER,"COMMERCIAL_DIRECTOR"));
        assertTrue(AccessMap.canOpenHub(2,UserRole.MANAGER,"CFO"));
        assertFalse(AccessMap.canOpenHub(2,UserRole.MANAGER,""));
        assertFalse(AccessMap.canOpenFinance(UserRole.SUPERVISOR,"CFO"));
        assertFalse(AccessMap.canRecordReceipt(UserRole.MANAGER,"COMMERCIAL_DIRECTOR"));
        assertArrayEquals(new String[]{"SALE_PAYMENTS","EXPENSES"},AccessMap.hubTabs(2,UserRole.MANAGER,"COMMERCIAL_DIRECTOR"));
        assertArrayEquals(new String[]{"EXPENSES"},AccessMap.hubTabs(2,UserRole.MANAGER,"FARM_DIRECTOR"));
        assertArrayEquals(new String[]{"EXPENSES"},AccessMap.hubTabs(2,UserRole.MANAGER,"NDC_MANAGER"));
        assertEquals("COMPLIANCE_HR",AccessMap.financeCapacity(UserRole.COMPLIANCE_OFFICER,""));
    }
}
