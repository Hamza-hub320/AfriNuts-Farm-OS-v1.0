package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.WarehousePartEntity;
import java.util.*;
import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity;

/** Displays confirmed physical locations without changing the batch's primary code. */
public final class WarehouseLocationDisplay {
    private WarehouseLocationDisplay() {}
    static List<WarehousePartEntity> confirmed(List<WarehousePartEntity> parts) {
        List<WarehousePartEntity> result=new ArrayList<>();
        if(parts!=null)for(WarehousePartEntity p:parts)if(p.confirmed)result.add(p);
        result.sort(Comparator.comparingInt(p->p.partIndex));
        return result;
    }
    public static boolean dispatched(long batchId,List<WarehouseMoveEntity> moves) {
        if(moves==null)return false;
        for(WarehouseMoveEntity m:moves)if(m.getBatchId()==batchId && m.getFromCode()!=null
                && m.getFromCode().startsWith("DSP-") && m.getToCode()==null)return true;
        return false;
    }
    public static long dispatchedAt(long batchId,List<WarehouseMoveEntity> moves) {
        long latest=0;
        if(moves!=null)for(WarehouseMoveEntity m:moves)if(m.getBatchId()==batchId && m.getFromCode()!=null
                && m.getFromCode().startsWith("DSP-") && m.getToCode()==null)latest=Math.max(latest,m.getMovedAt());
        return latest;
    }
    static String stockLocation(QualityBatchEntity batch,List<WarehousePartEntity> parts,
                                List<WarehouseLocationEntity> bins,boolean packed,boolean detail) {
        if(!packed)return location(batch,parts,detail);
        StringJoiner codes=new StringJoiner(" + ");
        int count=0;
        if(bins!=null){
            List<String> found=new ArrayList<>();
            for(WarehouseLocationEntity bin:bins)if(Objects.equals(bin.getCurrentBatchId(),batch.getId())
                    && ("FINISHED".equals(bin.getZone())||"HELD".equals(bin.getZone())||"DISPATCH".equals(bin.getZone())))
                found.add(bin.getCode());
            Collections.sort(found);
            for(String code:found){codes.add(code);count++;}
        }
        if(count>0)return codes+(count>1?" · "+count+" bins":"");
        String verdict=batch.getKernelQcVerdict();
        return "Packing area · awaiting "+("PASS".equalsIgnoreCase(verdict)?"Finished putaway":
                "FAIL".equalsIgnoreCase(verdict)?"Held putaway":"Kernel QC");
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
