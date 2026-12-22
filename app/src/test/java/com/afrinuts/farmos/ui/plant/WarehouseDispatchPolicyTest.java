package com.afrinuts.farmos.ui.plant;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class WarehouseDispatchPolicyTest {
    @Test public void normalApprovedPick() {
        assertTrue(WarehouseDispatchPolicy.normalPick("Dispatch pick · Buyer · INV-1","INV-1"));
    }
    @Test public void exceptionAndMissingAuditRequireOverride() {
        assertFalse(WarehouseDispatchPolicy.normalPick("Dispatch pick · INV-1 · FIFO override: urgent","INV-1"));
        assertFalse(WarehouseDispatchPolicy.normalPick(null,"INV-1"));
        assertFalse(WarehouseDispatchPolicy.normalPick("Manual move · INV-1","INV-1"));
        assertFalse(WarehouseDispatchPolicy.normalPick("Dispatch pick · INV-2","INV-1"));
    }
    @Test public void partialDispatchIsNotNormal() {
        assertFalse(WarehouseDispatchPolicy.allNormal(Collections.singletonList("Dispatch pick · INV-1"),2,"INV-1"));
        assertTrue(WarehouseDispatchPolicy.allNormal(Arrays.asList("Dispatch pick · INV-1","Dispatch pick · INV-1"),2,"INV-1"));
    }
}
