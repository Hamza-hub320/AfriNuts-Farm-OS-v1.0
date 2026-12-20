package com.afrinuts.farmos.utils;

import org.junit.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.Assert.*;

public class LotLabelsTest {
    @Test public void namesAndSearchKeepProgramme() {
        String full="AFN-COOP-CONV-251219-8238A4";
        assertEquals("LOT-CONV-8238A4",LotDisplay.shortId(full));
        assertEquals("LOT-ORG-8238A4",LotDisplay.shortId("8238A4","ORG"));
        assertEquals("MB-20261220-833",LotDisplay.shortId("MB-20261220-833"));
        assertEquals("DSP-C01-01-1",LotDisplay.shortId("DSP-C01-01-1"));
        for(String q:Arrays.asList("8238A4","LOT-CONV-8238A4",full))
            assertTrue(LotDisplay.matches(full,"CONV",q));
        assertFalse(LotDisplay.matches(full,"CONV","LOT-ORG-8238A4"));
        assertEquals("ORG (in conversion)",LotDisplay.programmeText("ORG"));
    }
    @Test public void cartonRemainderMatchesPackedWeight() {
        List<CartonLabels.Carton> cartons=CartonLabels.allocate(530,24,Collections.singletonMap("W320",530d));
        assertEquals(24,cartons.size());
        BigDecimal sum=BigDecimal.ZERO;
        for(int i=0;i<cartons.size();i++){
            CartonLabels.Carton c=cartons.get(i);
            assertEquals(i+1,c.number);assertEquals("W320",c.grade);
            assertEquals(i==23?new BigDecimal("21.7"):new BigDecimal("22.1"),c.kg);
            sum=sum.add(c.kg);
        }
        assertEquals(0,sum.compareTo(new BigDecimal("530")));
    }
    @Test public void mixedGradesRemainSeparateAndReconcile() {
        Map<String,Double> grades=new LinkedHashMap<>();grades.put("W320",300d);grades.put("W450",230d);
        List<CartonLabels.Carton> cartons=CartonLabels.allocate(530,24,grades);
        Map<String,BigDecimal> sums=new HashMap<>();
        for(CartonLabels.Carton c:cartons){assertTrue(c.kg.signum()>0);sums.merge(c.grade,c.kg,BigDecimal::add);}
        assertEquals(0,sums.get("W320").compareTo(new BigDecimal("300")));
        assertEquals(0,sums.get("W450").compareTo(new BigDecimal("230")));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsUnreconciledGrades(){
        CartonLabels.allocate(530,24,Collections.singletonMap("W320",2000d));
    }
}
