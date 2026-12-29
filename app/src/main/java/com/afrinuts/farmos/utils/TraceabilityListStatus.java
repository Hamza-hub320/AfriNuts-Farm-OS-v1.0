package com.afrinuts.farmos.utils;

import java.util.Locale;

/** Status projection for Reports → Trace; server sale state wins, local dispatch is its offline fallback. */
public final class TraceabilityListStatus {
    private TraceabilityListStatus() {}

    public static Result resolve(String localState, boolean saleStateAvailable, String saleState,
                                 boolean approved, boolean upfrontWaived, long expectedUpfront,
                                 long receivedUpfront, String offerStatus) {
        String local = normalize(localState);
        if ("DISPOSED".equals(local) || "HELD".equals(local)) return new Result(local, local);

        String sale = normalize(saleState);
        if (saleStateAvailable && ("DISPATCHED".equals(sale) || "DELIVERED".equals(sale)
                || "BALANCE_RECEIVED".equals(sale))) {
            String label = ShipmentStatus.label(false, true, true, sale, approved, false,
                    true, upfrontWaived, expectedUpfront, receivedUpfront);
            return new Result("EXPORTED", label);
        }

        if (!saleStateAvailable && "EXPORTED".equals(local)) {
            return new Result("EXPORTED", ShipmentStatus.label(false, true, false, "", false,
                    false, false, false, 0, 0));
        }

        String offer = normalize(offerStatus);
        boolean activeOffer = "PENDING".equals(offer) || "SENT".equals(offer) || "ACCEPTED".equals(offer);
        if (activeOffer) {
            String label = ShipmentStatus.label(false, false, saleStateAvailable, sale, approved,
                    false, "PENDING".equals(offer) || "SENT".equals(offer), upfrontWaived,
                    expectedUpfront, receivedUpfront);
            if ("Pending".equals(label)) label = "Sale offered — awaiting buyer";
            return new Result("SALE_OFFERED", label);
        }
        return new Result(local, local.replace('_', ' '));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    public static final class Result {
        public final String filterState;
        public final String label;
        Result(String filterState, String label) { this.filterState = filterState; this.label = label; }
    }
}
