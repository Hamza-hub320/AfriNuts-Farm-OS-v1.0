package com.afrinuts.farmos.ui.suppliers;

import org.junit.Test;
import static org.junit.Assert.*;

public class BagCountInputTest {
    @Test public void requiresPositiveWholeCount() {
        assertEquals(25,BagCountInput.parse(" 25 ",false));
        for(String s:new String[]{"","0","2.5","-1","2147483648"}) {
            try { BagCountInput.parse(s,false); fail("Accepted "+s); }
            catch(IllegalArgumentException expected) { }
        }
    }
    @Test public void permitsMissingOnlyForLegacy() {
        assertEquals(0,BagCountInput.parse("",true));
        assertEquals(0,BagCountInput.parse("0",true));
        assertEquals(25,BagCountInput.parse("25",true));
    }
}
