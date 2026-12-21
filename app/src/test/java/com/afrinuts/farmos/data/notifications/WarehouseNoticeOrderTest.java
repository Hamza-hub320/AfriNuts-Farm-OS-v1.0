package com.afrinuts.farmos.data.notifications;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class WarehouseNoticeOrderTest {
    static class Notice {
        final String group,id;
        final int part;
        final long time;
        final boolean blocked;
        Notice(String group,int part,long time,boolean blocked){
            this.group=group;this.part=part;this.time=time;this.blocked=blocked;
            this.id=group+"-"+part;
        }
    }
    private Notice head(List<Notice> rows){
        return WarehouseNoticeOrder.head(rows,n->n.group,n->n.part,n->n.blocked,n->n.time,n->n.id);
    }
    @Test public void laterRemindersCannotSkipTheFirstOfFive(){
        List<Notice> rows=new ArrayList<>();
        for(int i=5;i>=1;i--)rows.add(new Notice("lot:PUTAWAY",i,i*100,false));
        for(int i=1;i<=5;i++){
            Notice next=head(rows);
            assertEquals(i,next.part);
            rows.remove(next);
        }
        assertNull(head(rows));
    }
    @Test public void blockedHeadAndIndependentTasksRemainVisible(){
        Notice first=new Notice("a:PUTAWAY",1,1,false);
        Notice later=new Notice("a:PUTAWAY",2,100,true);
        Notice blocked=new Notice("b:PUTAWAY",1,2,true);
        List<Notice> rows=Arrays.asList(later,first,blocked);
        assertSame(blocked,head(rows));
        assertSame(first,head(Arrays.asList(later,first)));
    }
}
