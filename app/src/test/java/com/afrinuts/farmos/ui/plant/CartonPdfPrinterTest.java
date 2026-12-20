package com.afrinuts.farmos.ui.plant;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CartonPdfPrinterTest {
    @Test public void a4AndThermalPageCounts() {
        assertEquals(6,CartonPdfPrinter.pages(24,false));
        assertEquals(7,CartonPdfPrinter.pages(25,false));
        assertEquals(1,CartonPdfPrinter.pages(1,false));
        assertEquals(24,CartonPdfPrinter.pages(24,true));
        assertEquals(0,CartonPdfPrinter.pages(0,false));
    }
}
