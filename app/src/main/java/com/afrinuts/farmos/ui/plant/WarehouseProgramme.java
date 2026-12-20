package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** The programme in a delivery ID takes precedence over the supplier type. */
public final class WarehouseProgramme {
    public static String of(String number, QualityBatchEntity.SourceType source) {
        if(number!=null) {
            String[] tokens=number.trim().toUpperCase(Locale.ROOT).split("-");
            for(String token:tokens) if("ORG".equals(token)||"CONV".equals(token))return token;
        }
        return source!=null&&source.isOrganicStream()?"ORG":"CONV";
    }
    public static String of(QualityBatchEntity batch) {
        return of(batch.getBatchNumber(),batch.getSourceType());
    }
    public static boolean fits(WarehouseLocationEntity bin,String programme,List<WarehouseLocationEntity> bins) {
        String designation=null;
        for(WarehouseLocationEntity other:bins) {
            if(!Objects.equals(bin.getZone(),other.getZone())||!Objects.equals(bin.getBay(),other.getBay()))continue;
            String p=other.getProgrammeRestriction();
            if(p==null||"ANY".equalsIgnoreCase(p))continue;
            if(designation!=null&&!designation.equalsIgnoreCase(p))return false;
            designation=p;
        }
        return designation==null||designation.equalsIgnoreCase(programme);
    }
    static boolean readyHeldCompatible(WarehouseLocationEntity bin,boolean reject,String verdict,List<WarehouseLocationEntity> locations) {
        if(reject&&!"HELD".equals(bin.getZone()))return false;
        boolean batchHeld="FAIL".equalsIgnoreCase(verdict);
        boolean destinationHeld="HELD".equals(bin.getZone());
        if(batchHeld!=destinationHeld)return false;
        for(WarehouseLocationEntity x:locations){
            if(!Objects.equals(x.getZone(),bin.getZone())||!Objects.equals(x.getBay(),bin.getBay())||x.getCurrentBatchId()==null)continue;
            boolean otherHeld="HELD".equals(x.getZone());
            if(batchHeld!=otherHeld)return false;
        }
        return true;
    }
    private WarehouseProgramme(){}
}
