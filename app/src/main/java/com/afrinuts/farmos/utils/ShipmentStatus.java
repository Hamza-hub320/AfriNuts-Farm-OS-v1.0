package com.afrinuts.farmos.utils;

import java.util.Locale;

/** One seller-facing status ladder shared by phone and tablet trace details. */
public final class ShipmentStatus {
    private ShipmentStatus() {}

    public static String label(boolean heldOrDisposed, boolean physicallyDispatched,
                               boolean statusAvailable, String saleState, boolean approved,
                               boolean pendingAssignment, boolean saleOffered,
                               boolean upfrontWaived, long expectedUpfront, long receivedUpfront) {
        if (heldOrDisposed) return "Held — quality investigation";
        if (statusAvailable) {
            String state = saleState == null ? "" : saleState.trim().toUpperCase(Locale.ROOT);
            if ("DELIVERED".equals(state) || "BALANCE_RECEIVED".equals(state)) return "Delivered";
            if ("DISPATCHED".equals(state)) return "Dispatched — awaiting receipt";
            if (approved && !upfrontWaived && "INVOICED".equals(state) && expectedUpfront > receivedUpfront)
                return "Approved — awaiting upfront";
            if (approved) return "Approved — awaiting dispatch";
            if ("INVOICED".equals(state) && expectedUpfront > receivedUpfront)
                return "Approved — awaiting upfront";
            if (pendingAssignment) return "Pending approval";
            if (saleOffered) return "Sale offered — awaiting buyer";
            return "Pending";
        }
        // An offline local dispatch remains a safe fallback; it never claims buyer receipt.
        if (physicallyDispatched) return "Dispatched — awaiting receipt";
        return "Status unavailable — pull to retry";
    }
}
