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
            Arrays.asList(bin("RCN-A-01-1","01",1,1500),bin("RCN-A-01-2","01",2,1500)),24,2000);
        assertEquals(2,parts.size());assertEquals(12,parts.get(0).bags);assertEquals(12,parts.get(1).bags);
        assertEquals(2000,parts.get(0).kg+parts.get(1).kg,0.00001);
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
            Arrays.asList(bin("A","01",1,1500),bin("B","01",2,6000)),24,2000);
        assertEquals(1,parts.size());assertEquals("B",parts.get(0).bin.getCode());
    }
    @Test public void twentyFiveBagsKeepExactWeightsAndProgrammeBins(){
        List<WarehouseSplitPlanner.Part> parts=WarehouseSplitPlanner.allocate(
            Arrays.asList(bin("RCN-B-01-1","01",1,1500),bin("RCN-B-01-2","01",2,1500)),25,2000);
        assertEquals(2,parts.size());
        assertEquals("RCN-B-01-1",parts.get(0).bin.getCode());
        assertEquals(13,parts.get(0).bags);assertEquals(1040,parts.get(0).kg,0.00001);
        assertEquals("RCN-B-01-2",parts.get(1).bin.getCode());
        assertEquals(12,parts.get(1).bags);assertEquals(960,parts.get(1).kg,0.00001);
    }
}
