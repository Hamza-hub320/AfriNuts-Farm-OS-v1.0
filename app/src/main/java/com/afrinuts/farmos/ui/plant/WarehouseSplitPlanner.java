package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import java.util.*;

/** Whole-bag allocation. Physical capacity is always checked against each part. */
public final class WarehouseSplitPlanner {
    public static final double STANDARD_JUTE_BAG_KG = 80.0;
    static final class Part {
        final WarehouseLocationEntity bin;
        final int bags;
        final double kg;
        Part(WarehouseLocationEntity bin,int bags,double kg){this.bin=bin;this.bags=bags;this.kg=kg;}
    }
    static List<Part> allocate(List<WarehouseLocationEntity> bins,int bags,double kg){
        if(bags<=0||kg<=0||!Double.isFinite(kg))return Collections.emptyList();
        List<WarehouseLocationEntity> candidates=new ArrayList<>(bins);
        candidates.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        double perBag=kg/bags;
        for(int n=1;n<=Math.min(bags,candidates.size());n++){
            List<Part> best=null; long bestScore=Long.MAX_VALUE;
            // Prefer stacked bins, then neighboring racks in one bay, then another bay.
            for(int start=0;start<candidates.size();start++){
                WarehouseLocationEntity anchor=candidates.get(start);
                List<WarehouseLocationEntity> ordered=new ArrayList<>(candidates);
                ordered.sort(Comparator.comparingInt((WarehouseLocationEntity l)->distance(anchor,l))
                        .thenComparingDouble(WarehouseLocationEntity::getCapacityKg)
                        .thenComparing(WarehouseLocationEntity::getCode));
                List<Part> parts=new ArrayList<>();long score=0;boolean fits=true;
                for(int i=0;i<n;i++){
                    int count=bags/n+(i<bags%n?1:0);
                    double weight=i==n-1?kg-parts.stream().mapToDouble(p->p.kg).sum():perBag*count;
                    WarehouseLocationEntity bin=null;
                    for(WarehouseLocationEntity candidate:ordered){
                        boolean used=false;for(Part p:parts)if(p.bin.getCode().equals(candidate.getCode()))used=true;
                        if(!used&&candidate.getCapacityKg()+0.000001>=weight){bin=candidate;break;}
                    }
                    if(bin==null){fits=false;break;}
                    score+=distance(anchor,bin);
                    parts.add(new Part(bin,count,weight));
                }
                if(fits&&score<bestScore){best=parts;bestScore=score;}
            }
            if(best!=null){
                best.sort(Comparator.comparing((Part p)->p.bin.getBay()).thenComparing(p->p.bin.getRack()).thenComparingInt(p->p.bin.getLevel()));
                return best;
            }
        }
        return Collections.emptyList();
    }
    /** Plan whole packages against the bay's physical capacity, retaining missing slots. */
    static List<Part> partial(List<WarehouseLocationEntity> available,List<WarehouseLocationEntity> capacityBins,int units,double kg) {
        if(units<=0||kg<=0||capacityBins.isEmpty())return Collections.emptyList();
        double per=kg/units;
        double max=capacityBins.stream().mapToDouble(WarehouseLocationEntity::getCapacityKg).max().orElse(0);
        int perBin=(int)Math.floor((max+0.000001)/per);
        if(perBin<1)return Collections.emptyList();
        int count=(units+perBin-1)/perBin;
        List<WarehouseLocationEntity> free=new ArrayList<>(available);
        free.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        List<Part> result=new ArrayList<>();
        double used=0;
        for(int i=0;i<count;i++){
            int n=units/count+(i<units%count?1:0);
            double weight=i==count-1?kg-used:per*n;
            WarehouseLocationEntity chosen=null;
            for(WarehouseLocationEntity bin:free)if(bin.getCapacityKg()+0.000001>=weight){chosen=bin;break;}
            if(chosen!=null)free.remove(chosen);
            result.add(new Part(chosen,n,weight));used+=weight;
        }
        return result;
    }
    private static int distance(WarehouseLocationEntity a,WarehouseLocationEntity b){
        if(!Objects.equals(a.getBay(),b.getBay()))return 1000;
        if(Objects.equals(a.getRack(),b.getRack()))return Math.abs(a.getLevel()-b.getLevel());
        int x=number(a.getRack()),y=number(b.getRack());
        return 10+Math.abs(x-y)*2+Math.abs(a.getLevel()-b.getLevel());
    }
    private static int number(String s){try{return Integer.parseInt(s);}catch(Exception e){return 0;}}
}
