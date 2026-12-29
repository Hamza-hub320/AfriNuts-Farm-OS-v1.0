package com.afrinuts.farmos.utils;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class DispatchedPriceShareTest {
    @Test public void fullyDispatchedDecreaseMovesWholeDeltaToCostOfSales() {
        assertEquals(-600_000L, AccountingCore.dispatchedPriceShare(3_000_000, 2_400_000, 3_000_000));
    }

    @Test public void fullyDispatchedIncreaseMovesWholeDeltaToCostOfSales() {
        assertEquals(600_000L, AccountingCore.dispatchedPriceShare(2_400_000, 3_000_000, 2_400_000));
    }

    @Test public void partialDispatchAllocatesFortyPercentInBothDirections() {
        assertEquals(-240_000L, AccountingCore.dispatchedPriceShare(3_000_000, 2_400_000, 1_200_000));
        assertEquals(240_000L, AccountingCore.dispatchedPriceShare(2_400_000, 3_000_000, 960_000));
    }

    @Test public void noDispatchLeavesEntireCorrectionInStock() {
        assertEquals(0L, AccountingCore.dispatchedPriceShare(3_000_000, 2_400_000, 0));
    }

    @Test public void dispatchedShareIsCappedToCostAlreadyDispatched() {
        assertEquals(-100L, AccountingCore.dispatchedPriceShare(1_000, 0, 100));
        assertEquals(100L, AccountingCore.dispatchedPriceShare(100, 1_000, 100));
    }

    @Test public void eachCorrectionVersionHasStableDistinctAdjustmentSource() {
        String first = AccountingCore.dispatchedAdjustmentSource("LOT-A", "correction-one");
        assertEquals(first, AccountingCore.dispatchedAdjustmentSource("LOT-A", "correction-one"));
        org.junit.Assert.assertNotEquals(first, AccountingCore.dispatchedAdjustmentSource("LOT-A", "correction-two"));
    }

    @Test public void adjustmentFlagFollowsRealDispatchForRealIntake() {
        assertEquals(false, AccountingCore.preferSimulationDispatch(3_000_000, 0, true));
    }

    @Test public void adjustmentFlagFollowsSimDispatchEvenWhenIntakeIsReal() {
        assertEquals(true, AccountingCore.preferSimulationDispatch(0, 3_000_000, false));
    }

    @Test public void adjustmentFlagFollowsSimDispatchForSimIntake() {
        assertEquals(true, AccountingCore.preferSimulationDispatch(0, 3_000_000, true));
    }

    @Test public void largerDispatchFlagWinsAndOriginalCostIgnoresAdjustmentNet() {
        assertEquals(true, AccountingCore.preferSimulationDispatch(1_000, 2_000, false));
        assertEquals(3_000L, AccountingCore.originalDispatchedCost(1_000, 2_000));
        assertEquals(true, AccountingCore.countsAsOriginalDispatchCost("DISPATCH"));
        assertEquals(false, AccountingCore.countsAsOriginalDispatchCost("INTAKE_PRICE_DISPATCH_ADJUSTMENT"));
        assertEquals(false, AccountingCore.countsAsOriginalDispatchCost("INTAKE_PRICE_DISPATCH_ADJUSTMENT_REPAIR_REVERSAL"));
    }

    @Test public void wrongFlagIsRepairedOnceAndCorrectFlagIsNotRepaired() {
        assertEquals(true, AccountingCore.needsAdjustmentFlagRepair(false, 0, 3_000_000, false));
        assertEquals(false, AccountingCore.needsAdjustmentFlagRepair(true, 0, 3_000_000, false));
        assertEquals(false, AccountingCore.needsAdjustmentFlagRepair(false, 0, 3_000_000, true));
    }

    @Test public void backfillTreatsOriginalOrRepairPairAsAlreadyHandled() {
        assertEquals(true, AccountingCore.adjustmentAlreadyHandled(true, false, false));
        assertEquals(true, AccountingCore.adjustmentAlreadyHandled(false, true, false));
        assertEquals(true, AccountingCore.adjustmentAlreadyHandled(false, false, true));
        assertEquals(false, AccountingCore.adjustmentAlreadyHandled(false, false, false));
    }
}
