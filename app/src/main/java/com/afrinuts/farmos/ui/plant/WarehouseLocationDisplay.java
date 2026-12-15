package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.WarehousePartEntity;
import java.util.*;

/** Displays confirmed physical locations without changing the batch's primary code. */
final class WarehouseLocationDisplay {
    private WarehouseLocationDisplay() {}
    static List<WarehousePartEntity> confirmed(List<WarehousePartEntity> parts) {
        List<WarehousePartEntity> result=new ArrayList<>();
        if(parts!=null)for(WarehousePartEntity p:parts)if(p.confirmed)result.add(p);
        result.sort(Comparator.comparingInt(p->p.partIndex));
        return result;
    }
    static String location(QualityBatchEntity batch,List<WarehousePartEntity> parts,boolean detail) {
        List<WarehousePartEntity> confirmed=confirmed(parts);
        if(confirmed.isEmpty() || parts==null || parts.size()<2) {
            String code=batch.getLocationCode();
            return code==null||code.trim().isEmpty()?null:code;
        }
        StringJoiner labels=new StringJoiner(" + ");
        for(WarehousePartEntity p:confirmed) {
            String weight=String.format(Locale.US,p.kg==Math.rint(p.kg)?"%,.0f":"%,.2f",p.kg);
            labels.add(p.code+(detail?" ("+p.bags+(batch.isKernel()?" cartons":" bags")+" · "+weight+" kg)":""));
        }
        return labels+(detail?"":" · "+confirmed.size()+" bins");
    }
}
