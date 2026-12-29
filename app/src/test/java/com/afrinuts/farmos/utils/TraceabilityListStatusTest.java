package com.afrinuts.farmos.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TraceabilityListStatusTest {
    @Test public void serverDeliveredWinsWithoutLocalDispatchMove() {
        TraceabilityListStatus.Result result = TraceabilityListStatus.resolve("IN_STORE", true,
                "DELIVERED", true, false, 0, 0, "ACCEPTED");
        assertEquals("EXPORTED", result.filterState);
        assertEquals("Delivered", result.label);
    }

    @Test public void localDispatchIsOfflineFallbackOnly() {
        assertEquals("EXPORTED", TraceabilityListStatus.resolve("EXPORTED", false,
                null, false, false, 0, 0, "ACCEPTED").filterState);
        assertEquals("SALE_OFFERED", TraceabilityListStatus.resolve("EXPORTED", true,
                "INVOICED", true, false, 0, 0, "ACCEPTED").filterState);
    }

    @Test public void acceptedAwaitingUpfrontRemainsInSaleOfferedFilterWithTrueLabel() {
        TraceabilityListStatus.Result result = TraceabilityListStatus.resolve("IN_STORE", true,
                "INVOICED", true, false, 100, 0, "ACCEPTED");
        assertEquals("SALE_OFFERED", result.filterState);
        assertEquals("Approved — awaiting upfront", result.label);
    }

    @Test public void approvedAndPendingOffersUseDetailLadderLabels() {
        TraceabilityListStatus.Result approved = TraceabilityListStatus.resolve("IN_STORE", true,
                "AGREED", true, false, 0, 0, "ACCEPTED");
        assertEquals("SALE_OFFERED", approved.filterState);
        assertEquals("Approved — awaiting dispatch", approved.label);
        TraceabilityListStatus.Result pending = TraceabilityListStatus.resolve("IN_STORE", true,
                "PENDING", false, false, 0, 0, "PENDING");
        assertEquals("SALE_OFFERED", pending.filterState);
        assertEquals("Sale offered — awaiting buyer", pending.label);
    }

    @Test public void heldAndDisposedKeepPrecedenceOverSaleState() {
        assertEquals("HELD", TraceabilityListStatus.resolve("HELD", true,
                "DELIVERED", true, false, 0, 0, "ACCEPTED").filterState);
        assertEquals("DISPOSED", TraceabilityListStatus.resolve("DISPOSED", true,
                "DELIVERED", true, false, 0, 0, "ACCEPTED").filterState);
    }
}
