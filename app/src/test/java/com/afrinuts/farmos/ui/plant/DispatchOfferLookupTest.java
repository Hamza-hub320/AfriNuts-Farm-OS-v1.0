package com.afrinuts.farmos.ui.plant;

import org.junit.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class DispatchOfferLookupTest {
    @Test public void lookupStatesRemainDistinct() {
        assertEquals("Checking sale record…", DispatchOfferLookup.state(false, null, false));
        assertEquals("Sale lookup unavailable — offline", DispatchOfferLookup.state(true, "offline", false));
        assertEquals("Sale record not found — do not dispatch", DispatchOfferLookup.state(true, null, false));
        assertNull(DispatchOfferLookup.state(true, null, true));
    }
    @Test public void matchesDocumentedFormsOnly() {
        Map<String,String> offers = new HashMap<>();
        String offer = new String("approved");
        offers.put(DispatchOfferLookup.key("LOT-CONV-8238A4"), offer);
        assertSame(offer, DispatchOfferLookup.resolve(offers, "AFN-COOP-CONV-261217-8238A4", "CONV"));
        assertSame(offer, DispatchOfferLookup.resolve(offers, "8238A4", "CONV"));
        assertSame(offer, DispatchOfferLookup.resolve(offers, "lot-conv-8238a4", "CONV"));
        assertNull(DispatchOfferLookup.resolve(offers, "8238A4", "ORG"));
        assertNull(DispatchOfferLookup.resolve(offers, "X8238A4", "CONV"));
        assertNull(DispatchOfferLookup.resolve(offers, "LOT-CONV-8238", "CONV"));
    }
    @Test public void rejectsConflictingReferences() {
        Map<String,String> offers = new HashMap<>();
        offers.put("CONV-8238A4", new String("first"));
        offers.put("8238A4", new String("second"));
        assertNull(DispatchOfferLookup.resolve(offers, "8238A4", "CONV"));
    }
}
