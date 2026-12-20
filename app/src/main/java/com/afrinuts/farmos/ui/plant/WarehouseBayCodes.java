package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.*;
import java.util.*;

final class WarehouseBayCodes {
    static String next(String zone,String prefix,String programme,List<WarehouseLocationEntity> locations,List<WarehouseMoveEntity> history){
        String letter="ANY".equals(programme)?"M":"ORG".equals(programme)?"O":"C";
        int highest=0;
        Set<String> legacy=new HashSet<>();
        for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone())){
            highest=Math.max(highest,sequence(l.getBay(),letter));
            String p=l.getProgrammeRestriction()==null?"ANY":l.getProgrammeRestriction().toUpperCase(Locale.ROOT);
            if(programme.equals(p)&&l.getBay()!=null&&l.getBay().length()==1)legacy.add(l.getBay());
        }
        for(WarehouseMoveEntity m:history)if(m.getReason()!=null&&m.getReason().startsWith("Warehouse setup · ")&&m.getToCode()!=null){
            String[] p=m.getToCode().split("-");
            if(p.length>=4&&p[0].equals(prefix))highest=Math.max(highest,sequence(p[1],letter));
        }
        return letter+String.format(Locale.ROOT,"%02d",Math.max(highest,legacy.size())+1);
    }
    private static int sequence(String bay,String letter){
        if(bay==null||!bay.startsWith(letter))return 0;
        try{return Integer.parseInt(bay.substring(1));}catch(NumberFormatException e){return 0;}
    }
    private WarehouseBayCodes(){}
}
