package com.afrinuts.farmos.utils;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class ShipmentStatusTest {
    @Test public void plannedDateAloneDoesNotMeanExported() {
        assertEquals("Pending approval", ShipmentStatus.label(false, false, true, false));
    }
    @Test public void acceptedOfferRemainsPendingUntilDispatch() {
        assertEquals("Pending approval", ShipmentStatus.label(false, false, false, true));
    }
    @Test public void dispatchMeansExported() {
        assertEquals("Exported", ShipmentStatus.label(false, true, true, true));
    }
    @Test public void heldOverridesDispatchAndDate() {
        assertEquals("Held — quality investigation", ShipmentStatus.label(true, true, true, true));
    }
}
