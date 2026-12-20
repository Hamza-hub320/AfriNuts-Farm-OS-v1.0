package com.afrinuts.farmos.ui.plant;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class WarehouseTaskOrderTest {
    static class Task {
        final String key;final int part;final boolean blocked;final int notice;
        Task(String key,int part,boolean blocked,int notice){this.key=key;this.part=part;this.blocked=blocked;this.notice=notice;}
    }
    private void sort(List<Task> rows){
        WarehouseTaskOrder.sort(rows,t->t.key,t->t.part,t->t.blocked,Comparator.comparingInt((Task t)->-t.notice));
    }
    @Test public void newerSecondPartCannotOutrankFirstAndPromotesAfterConfirmation(){
        Task first=new Task("lot:PICK",1,false,1),second=new Task("lot:PICK",2,false,9);
        Task other=new Task("other:PUTAWAY",1,false,0),blocked=new Task("blocked:PUTAWAY",1,true,0);
        List<Task> rows=new ArrayList<>(Arrays.asList(second,other,first,blocked));
        sort(rows);
        assertSame(blocked,rows.get(0));
        assertTrue(rows.indexOf(first)<rows.indexOf(second));
        assertTrue(rows.indexOf(other)<rows.indexOf(second));
        assertEquals(Integer.valueOf(1),WarehouseTaskOrder.firstParts(rows,t->t.key,t->t.part).get("lot:PICK"));
        rows.remove(first);sort(rows);
        assertEquals(Integer.valueOf(2),WarehouseTaskOrder.firstParts(rows,t->t.key,t->t.part).get("lot:PICK"));
    }
    @Test public void putawayAndDispatchForSameLotRemainIndependent(){
        Task put2=new Task("lot:PUTAWAY",2,false,10),put1=new Task("lot:PUTAWAY",1,false,0);
        Task dispatch=new Task("lot:DISPATCH",1,false,3);
        List<Task> rows=new ArrayList<>(Arrays.asList(put2,dispatch,put1));sort(rows);
        assertSame(put2,rows.get(2));
        assertEquals(2,WarehouseTaskOrder.firstParts(rows,t->t.key,t->t.part).size());
    }
}
