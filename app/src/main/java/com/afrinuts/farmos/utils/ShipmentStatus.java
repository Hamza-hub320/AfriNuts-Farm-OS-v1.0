package com.afrinuts.farmos.utils;

/** Presentation status for seller traceability screens; planned dates never mean dispatched. */
public final class ShipmentStatus {
    private ShipmentStatus() {}

    public static String label(boolean heldOrDisposed, boolean physicallyDispatched,
                               boolean hasPlannedDate, boolean hasAcceptedOffer) {
        if (heldOrDisposed) return "Held — quality investigation";
        if (physicallyDispatched) return "Exported";
        if (hasPlannedDate || hasAcceptedOffer) return "Pending approval";
        return "Pending";
    }
}
