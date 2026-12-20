package com.afrinuts.farmos.ui.plant;

import org.junit.Test;
import java.util.Collections;
import static org.junit.Assert.*;

public class LabelPrintLayoutTest {
    private static int occurrences(String s,String needle) {
        int count=0,at=0;
        while((at=s.indexOf(needle,at))>=0){count++;at+=needle.length();}
        return count;
    }
    @Test public void cartonsArePaginatedWithoutTrailingSheets() {
        String label="<html><head><style>body{}</style></head><body><section class='carton-page'>Carton</section></body></html>";
        String a4=LabelPrintLayout.build(Collections.nCopies(24,label),false);
        String thermal=LabelPrintLayout.build(Collections.nCopies(24,label),true);
        assertEquals(6,occurrences(a4,"class='print-sheet a4-sheet'"));
        assertEquals(24,occurrences(thermal,"class='print-sheet thermal-sheet'"));
        assertEquals(24,occurrences(a4,"<section"));
        assertEquals(24,occurrences(thermal,"<section"));
    }
    @Test public void partialA4PageKeepsCutGrid() {
        String label="<html><head></head><body><section class='label'>Batch</section></body></html>";
        String result=LabelPrintLayout.build(Collections.singletonList(label),false);
        assertEquals(1,occurrences(result,"class='print-sheet a4-sheet'"));
        assertEquals(4,occurrences(result,"<td>"));
        assertEquals(1,occurrences(result,"<section"));
    }
}
