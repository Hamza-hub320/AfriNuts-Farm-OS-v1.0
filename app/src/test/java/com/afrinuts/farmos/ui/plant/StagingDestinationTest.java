package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import com.afrinuts.farmos.data.local.entity.WarehousePartEntity;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class StagingDestinationTest {
    private WarehouseLocationEntity bin(String code,String bay,String programme,Long occupied){
        return new WarehouseLocationEntity(code,1,"STAGING",bay,"01",1,1500,programme,
                occupied==null?"available":"full",occupied,0,false);
    }
    @Test public void releasedBinIsAvailableOnlyToItsProgramme(){
        List<WarehouseLocationEntity> bins=Arrays.asList(
                bin("STG-B-01-1","B","CONV",null),
                bin("STG-A-01-1","A","ORG",null),
                bin("STG-B-02-1","B","CONV",9L));
        WarehousePartEntity part=new WarehousePartEntity("p",1,2,"RCN-B-01-1",1,1,15,1200,true,0,null,null,null,null,0,null,null);
        List<WarehouseLocationEntity> conv=WarehousePartMoves.destinations(Collections.singletonList(part),bins,"STAGING","CONV",Collections.emptySet());
        List<WarehouseLocationEntity> org=WarehousePartMoves.destinations(Collections.singletonList(part),bins,"STAGING","ORG",Collections.emptySet());
        assertEquals("STG-B-01-1",conv.get(0).getCode());
        assertEquals("STG-A-01-1",org.get(0).getCode());
        assertTrue(WarehousePartMoves.destinations(Collections.singletonList(part),bins,"STAGING","ORG",
                Collections.singleton("STG-A-01-1")).isEmpty());
    }
}
