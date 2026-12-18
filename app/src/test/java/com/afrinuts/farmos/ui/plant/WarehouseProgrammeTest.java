package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class WarehouseProgrammeTest {
    private WarehouseLocationEntity bin(String bay,int rack,String programme) {
        return new WarehouseLocationEntity("RCN-"+bay+"-0"+rack+"-1",1,"RCN",bay,"0"+rack,1,1500,programme,"available",null,0,false);
    }
    @Test public void explicitProgrammeAndBaySegregation() {
        String programme=WarehouseProgramme.of("AFN-COOP-ORG-261218-65D030",null);
        assertEquals("ORG",programme);
        List<WarehouseLocationEntity> bins=new ArrayList<>();
        for(int i=1;i<=4;i++)bins.add(bin("A",i,"ORG"));
        bins.add(bin("A",5,"ANY"));
        bins.add(bin("B",1,"CONV"));
        bins.add(bin("B",2,"ANY"));
        assertTrue(WarehouseProgramme.fits(bins.get(4),programme,bins));
        assertFalse(WarehouseProgramme.fits(bins.get(5),programme,bins));
        assertFalse(WarehouseProgramme.fits(bins.get(6),programme,bins));
    }
    @Test public void fourFreeOrganicBinsLeaveFifthPartBlocked() {
        List<WarehouseLocationEntity> capacity=new ArrayList<>();
        for(int i=1;i<=5;i++)capacity.add(bin("A",i,"ORG"));
        List<WarehouseSplitPlanner.Part> parts=WarehouseSplitPlanner.partial(capacity.subList(0,4),capacity,90,7200);
        assertEquals(5,parts.size());
        assertEquals(7200,parts.stream().mapToDouble(p->p.kg).sum(),0.00001);
        assertEquals(90,parts.stream().mapToInt(p->p.bags).sum());
        for(int i=0;i<4;i++)assertNotNull(parts.get(i).bin);
        assertNull(parts.get(4).bin);
    }
}
