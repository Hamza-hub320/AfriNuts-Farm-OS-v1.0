package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.data.warehouse.WarehouseBaySafety;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class WarehouseBaySafetyTest {
    private WarehouseLocationEntity bin(String bay,int rack,Long batch){
        return new WarehouseLocationEntity("HELD-"+bay+"-0"+rack+"-1",1,"HELD",bay,"0"+rack,1,1500,"ANY","held",batch,0,false);
    }
    @Test public void mixedFitsBothProgrammesAndRetiredCodesStayRetired(){
        List<WarehouseLocationEntity> bins=Arrays.asList(bin("M01",1,null),bin("M01",2,null));
        assertTrue(WarehouseProgramme.fits(bins.get(0),"ORG",bins));
        assertTrue(WarehouseProgramme.fits(bins.get(1),"CONV",bins));
        WarehouseMoveEntity retired=new WarehouseMoveEntity("id",1,0,null,"HELD-M02-01-1","Warehouse setup · Delete bay · ANY\nCodes: HELD-M02-01-1\n","user","Setup",0,false);
        assertEquals("M03",WarehouseBayCodes.next("HELD","HELD","ANY",bins,Collections.singletonList(retired)));
        assertEquals("O01",WarehouseBayCodes.next("HELD","HELD","ORG",bins,Collections.singletonList(retired)));
    }
    @Test public void heldAndReadyRemainSeparateInMixedBays(){
        List<WarehouseLocationEntity> held=Arrays.asList(bin("M01",1,1L),bin("M01",2,null));
        assertTrue(WarehouseProgramme.readyHeldCompatible(held.get(1),false,"FAIL",held));
        assertFalse(WarehouseProgramme.readyHeldCompatible(held.get(1),false,"PASS",held));
        WarehouseLocationEntity ready=new WarehouseLocationEntity("FIN-M01-01-1",1,"FINISHED","M01","01",1,1500,"ANY","available",null,0,false);
        assertFalse(WarehouseProgramme.readyHeldCompatible(ready,false,"FAIL",Collections.singletonList(ready)));
        assertTrue(WarehouseProgramme.readyHeldCompatible(ready,false,"PASS",Collections.singletonList(ready)));
    }
    @Test public void deletionNamesEveryKindOfBlocker(){
        List<WarehouseLocationEntity> bins=Arrays.asList(bin("M01",1,null),bin("M01",2,3L));
        assertTrue(WarehouseBaySafety.localBlock("HELD-M01",bins,Collections.emptyList(),Collections.emptySet()).contains("HELD-M01-02-1"));
        bins=Collections.singletonList(bin("M01",1,null));
        assertTrue(WarehouseBaySafety.localBlock("HELD-M01",bins,Collections.emptyList(),Collections.singleton("HELD-M01-01-1")).contains("open warehouse task"));
        assertNull(WarehouseBaySafety.localBlock("HELD-M01",bins,Collections.emptyList(),Collections.emptySet()));
        WarehousePartEntity part=new WarehousePartEntity("p",1,1,"HELD-M01-01-1",1,1,1,80,true,0,null,null,null,null,0,null,null);
        assertTrue(WarehouseBaySafety.localBlock("HELD-M01",bins,Collections.singletonList(part),Collections.emptySet()).contains("warehouse part"));
    }
}
