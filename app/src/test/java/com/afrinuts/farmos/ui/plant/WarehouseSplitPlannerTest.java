package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class WarehouseSplitPlannerTest {
    private WarehouseLocationEntity bin(String code,String rack,int level,double kg){
        return new WarehouseLocationEntity(code,1,"RCN","A",rack,level,kg,"ORG","available",null,0,false);
    }
    @Test public void splitUsesWholePackagesAndStackedBins(){
        List<WarehouseSplitPlanner.Part> parts=WarehouseSplitPlanner.allocate(
            Arrays.asList(bin("RCN-A-01-1","01",1,1500),bin("RCN-A-01-2","01",2,1500)),24,1920);
        assertEquals(2,parts.size());assertEquals(18,parts.get(0).bags);assertEquals(6,parts.get(1).bags);
        assertEquals(1920,parts.get(0).kg+parts.get(1).kg,0.00001);
        assertEquals("01",parts.get(0).bin.getRack());assertEquals(2,parts.get(1).bin.getLevel());
    }
    @Test public void oddPackagesStayBalancedAndWithinCapacity(){
        List<WarehouseSplitPlanner.Part> parts=WarehouseSplitPlanner.allocate(
            Arrays.asList(bin("RCN-A-01-1","01",1,600),bin("RCN-A-01-2","01",2,600)),5,1000);
        assertEquals(2,parts.size());assertEquals(5,parts.get(0).bags+parts.get(1).bags);
        assertTrue(Math.abs(parts.get(0).bags-parts.get(1).bags)<=1);
        for(WarehouseSplitPlanner.Part p:parts)assertTrue(p.kg<=p.bin.getCapacityKg());
    }
    @Test public void refusesInsufficientCapacity(){
        assertTrue(WarehouseSplitPlanner.allocate(Arrays.asList(bin("A","01",1,400),bin("B","01",2,400)),10,1000).isEmpty());
    }
    @Test public void prefersSingleSufficientBin(){
        List<WarehouseSplitPlanner.Part> parts=WarehouseSplitPlanner.allocate(
            Arrays.asList(bin("A","01",1,1500),bin("B","01",2,6000)),24,1920);
        assertEquals(1,parts.size());assertEquals("B",parts.get(0).bin.getCode());
    }
    @Test public void twentyFiveBagsKeepExactWeightsAndProgrammeBins(){
        List<WarehouseSplitPlanner.Part> parts=WarehouseSplitPlanner.allocate(
            Arrays.asList(bin("RCN-B-01-1","01",1,1500),bin("RCN-B-01-2","01",2,1500)),25,2000);
        assertEquals(2,parts.size());
        assertEquals("RCN-B-01-1",parts.get(0).bin.getCode());
        assertEquals(18,parts.get(0).bags);assertEquals(1440,parts.get(0).kg,0.00001);
        assertEquals("RCN-B-01-2",parts.get(1).bin.getCode());
        assertEquals(7,parts.get(1).bags);assertEquals(560,parts.get(1).kg,0.00001);
    }
    @Test public void exactFillSingleAndPartialUsePracticalCapacity() {
        List<WarehouseLocationEntity> bins=Arrays.asList(bin("A","01",1,1500),bin("B","01",2,1500));
        List<WarehouseSplitPlanner.Part> exact=WarehouseSplitPlanner.allocate(bins,36,2880);
        assertEquals(2,exact.size());
        for(WarehouseSplitPlanner.Part p:exact){assertEquals(18,p.bags);assertEquals(1440,p.kg,0.00001);
            assertTrue(p.kg<=WarehouseSplitPlanner.practicalCapacity(p.bin));}
        List<WarehouseSplitPlanner.Part> single=WarehouseSplitPlanner.allocate(bins,10,800);
        assertEquals(1,single.size());assertEquals(10,single.get(0).bags);
        List<WarehouseSplitPlanner.Part> partial=WarehouseSplitPlanner.partial(bins.subList(0,1),bins,25,2000);
        assertEquals(2,partial.size());assertEquals(18,partial.get(0).bags);
        assertNull(partial.get(1).bin);assertEquals(7,partial.get(1).bags);
        assertEquals(2000,partial.stream().mapToDouble(p->p.kg).sum(),0.00001);
    }
    @Test public void physicalBagsGovernWhenWeightDiffersFromEstimate() {
        List<WarehouseLocationEntity> bins=Arrays.asList(bin("A","01",1,1500),bin("B","01",2,1500));
        List<WarehouseSplitPlanner.Part> parts=WarehouseSplitPlanner.allocate(bins,25,2050);
        assertEquals(2,parts.size());
        assertEquals(18,parts.get(0).bags);assertEquals(1476,parts.get(0).kg,0.00001);
        assertEquals(7,parts.get(1).bags);assertEquals(574,parts.get(1).kg,0.00001);
        assertTrue(WarehouseSplitPlanner.fitsPart(bins.get(0),18,1476));
        assertFalse(WarehouseSplitPlanner.fitsPart(bins.get(0),19,1400));
        List<WarehouseSplitPlanner.Part> partial=WarehouseSplitPlanner.partial(bins.subList(0,1),bins,25,2050);
        assertEquals(18,partial.get(0).bags);assertNull(partial.get(1).bin);
        assertEquals(2050,partial.stream().mapToDouble(p->p.kg).sum(),0.00001);
    }
}
