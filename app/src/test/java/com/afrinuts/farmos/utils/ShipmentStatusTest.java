package com.afrinuts.farmos.utils;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class ShipmentStatusTest {
    private String status(boolean held, boolean localDispatch, boolean available, String state,
                          boolean approved, boolean pending, boolean offered, boolean waived,
                          long expected, long received) {
        return ShipmentStatus.label(held, localDispatch, available, state, approved, pending,
                offered, waived, expected, received);
    }

    @Test public void heldOverridesAllSaleFacts() {
        assertEquals("Held — quality investigation", status(true, true, true, "DELIVERED",
                true, true, true, false, 100, 100));
    }
    @Test public void buyerReceiptIsDelivered() {
        assertEquals("Delivered", status(false, true, true, "DELIVERED", true,
                false, true, false, 100, 100));
    }
    @Test public void dispatchAwaitsBuyerReceipt() {
        assertEquals("Dispatched — awaiting receipt", status(false, false, true, "DISPATCHED",
                true, false, true, false, 100, 100));
    }
    @Test public void localDispatchIsSafeOfflineFallback() {
        assertEquals("Dispatched — awaiting receipt", status(false, true, false, null,
                false, false, false, false, 0, 0));
    }
    @Test public void approvedWithUpfrontReceivedAwaitsDispatch() {
        assertEquals("Approved — awaiting dispatch", status(false, false, true, "UPFRONT_RECEIVED",
                true, false, false, false, 100, 100));
    }
    @Test public void approvedWithWaiverAwaitsDispatch() {
        assertEquals("Approved — awaiting dispatch", status(false, false, true, "INVOICED",
                true, false, false, true, 100, 0));
    }
    @Test public void invoicedShortUpfrontAwaitsUpfront() {
        assertEquals("Approved — awaiting upfront", status(false, false, true, "INVOICED",
                true, false, false, false, 100, 40));
    }
    @Test public void pendingApprovalRequiresPendingAssignment() {
        assertEquals("Pending approval", status(false, false, true, "PENDING",
                false, true, false, false, 0, 0));
        assertEquals("Pending", status(false, false, true, "PENDING",
                false, false, false, false, 0, 0));
    }
    @Test public void saleOfferedAwaitsBuyer() {
        assertEquals("Sale offered — awaiting buyer", status(false, false, true, "PENDING",
                false, false, true, false, 0, 0));
    }
    @Test public void approvedNeverFallsBackToPendingApproval() {
        assertEquals("Approved — awaiting dispatch", status(false, false, true, "AGREED",
                true, true, false, false, 100, 0));
    }
    @Test public void lookupFailureDoesNotFabricateApprovalState() {
        assertEquals("Status unavailable — pull to retry", status(false, false, false, null,
                false, false, false, false, 0, 0));
    }
}
