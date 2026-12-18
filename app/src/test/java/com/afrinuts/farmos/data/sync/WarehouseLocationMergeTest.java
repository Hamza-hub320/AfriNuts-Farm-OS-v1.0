package com.afrinuts.farmos.data.sync;

import org.junit.Test;
import static org.junit.Assert.*;

public class WarehouseLocationMergeTest {
    @Test public void acknowledgedServerWinsDespiteDeviceClockSkew() {
        assertTrue(WarehouseLocationMerge.shouldApply(true, true, false));
    }

    @Test public void cachedOrPendingStateCannotOverwriteLocalChanges() {
        assertFalse(WarehouseLocationMerge.shouldApply(false, true, false));
        assertFalse(WarehouseLocationMerge.shouldApply(true, false, false));
        assertFalse(WarehouseLocationMerge.shouldApply(true, true, true));
    }
}
