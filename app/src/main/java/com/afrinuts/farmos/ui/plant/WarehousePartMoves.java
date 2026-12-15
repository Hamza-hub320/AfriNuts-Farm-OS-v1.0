package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import java.util.*;

/** Plans whole-batch destinations and commits all physical parts in one local transaction. */
final class WarehousePartMoves {
    static List<WarehouseLocationEntity> destinations(List<WarehousePartEntity> parts,List<WarehouseLocationEntity> bins,
                                                     String zone,String programme,Set<String> reserved){
        List<WarehouseLocationEntity> eligible=new ArrayList<>();
        for(WarehouseLocationEntity b:bins)if(zone.equals(b.getZone())&&b.getCurrentBatchId()==null
                &&!"blocked".equalsIgnoreCase(b.getStatus())&&!reserved.contains(b.getCode())
                &&("ANY".equals(b.getProgrammeRestriction())||programme.equals(b.getProgrammeRestriction())))eligible.add(b);
        List<WarehouseLocationEntity> best=Collections.emptyList();double bestScore=Double.MAX_VALUE;
        for(WarehouseLocationEntity anchor:eligible){
            List<WarehouseLocationEntity> ordered=new ArrayList<>(eligible);
            ordered.sort(Comparator.comparingInt((WarehouseLocationEntity l)->Objects.equals(anchor.getBay(),l.getBay())?0:1)
                    .thenComparingInt(l->Objects.equals(anchor.getRack(),l.getRack())?0:1)
                    .thenComparingDouble(WarehouseLocationEntity::getCapacityKg).thenComparing(WarehouseLocationEntity::getCode));
            List<WarehouseLocationEntity> result=new ArrayList<>();Set<String> used=new HashSet<>();double score=0;
            // Match larger parts first to preserve capacity for them.
            List<Integer> indices=new ArrayList<>();for(int i=0;i<parts.size();i++)indices.add(i);
            indices.sort((a,b)->Double.compare(parts.get(b).kg,parts.get(a).kg));
            for(int i=0;i<parts.size();i++)result.add(null);
            for(int i:indices){WarehouseLocationEntity found=null;for(WarehouseLocationEntity l:ordered)
                if(!used.contains(l.getCode())&&l.getCapacityKg()+0.000001>=parts.get(i).kg){found=l;break;}
                if(found==null)break;result.set(i,found);used.add(found.getCode());
                score+=(Objects.equals(anchor.getBay(),found.getBay())?0:1000)+(Objects.equals(anchor.getRack(),found.getRack())?0:10);
                score+=found.getCapacityKg()/1000000.0;
            }
            if(!result.contains(null)&&score<bestScore){bestScore=score;best=result;}
        }
        return best;
    }
    private WarehousePartMoves(){}
}
