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
    static double practicalCapacity(WarehouseLocationEntity bin) {
        return "RCN".equals(bin.getZone()) && bin.getCapacityKg() == 1500
                ? 18 * STANDARD_JUTE_BAG_KG : bin.getCapacityKg();
    }

    static boolean standardRcnPallet(WarehouseLocationEntity bin) {
        return "RCN".equals(bin.getZone()) && (bin.getCapacityKg() == 1500 || bin.getCapacityKg() == 18 * STANDARD_JUTE_BAG_KG);
    }

    static boolean fitsPart(WarehouseLocationEntity bin, int units, double kg) {
        return standardRcnPallet(bin) ? units > 0 && units <= 18 : kg <= bin.getCapacityKg() + 0.000001;
    }

    private static int unitsFit(WarehouseLocationEntity bin, double perUnit) {
        if (standardRcnPallet(bin)) return 18;
        return (int) Math.min(Integer.MAX_VALUE, Math.floor((practicalCapacity(bin) + 0.000001) / perUnit));
    }

    static List<Part> allocate(List<WarehouseLocationEntity> bins, int bags, double kg) {
        if (bags <= 0 || kg <= 0 || !Double.isFinite(kg)) return Collections.emptyList();
        List<WarehouseLocationEntity> candidates = new ArrayList<>(bins);
        candidates.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        double perBag = kg / bags;
        List<Part> best = Collections.emptyList();
        long bestScore = Long.MAX_VALUE;
        for (WarehouseLocationEntity anchor : candidates) {
            List<WarehouseLocationEntity> ordered = new ArrayList<>(candidates);
            ordered.sort(Comparator.comparingInt((WarehouseLocationEntity l) -> distance(anchor, l))
                    .thenComparing(WarehouseLocationEntity::getCode));
            List<Part> parts = new ArrayList<>();
            int remaining = bags;
            double used = 0;
            long score = 0;
            for (WarehouseLocationEntity bin : ordered) {
                int count = Math.min(remaining, unitsFit(bin, perBag));
                if (count <= 0) continue;
                double weight = count == remaining ? kg - used : count * perBag;
                parts.add(new Part(bin, count, weight));
                used += weight;
                remaining -= count;
                score += distance(anchor, bin);
                if (remaining == 0) break;
            }
            if (remaining == 0 && (best.isEmpty() || parts.size() < best.size()
                    || (parts.size() == best.size() && score < bestScore))) {
                best = parts;
                bestScore = score;
            }
        }
        return best;
    }

    /** Retain blocked slots when eligible physical bins cannot hold the lot. */
    static List<Part> partial(List<WarehouseLocationEntity> available, List<WarehouseLocationEntity> capacityBins,
                              int units, double kg) {
        if (units <= 0 || kg <= 0 || !Double.isFinite(kg) || capacityBins.isEmpty()) return Collections.emptyList();
        double per = kg / units;
        int maxUnits = capacityBins.stream().mapToInt(b -> unitsFit(b, per)).max().orElse(0);
        if (maxUnits < 1) return Collections.emptyList();
        List<WarehouseLocationEntity> free = new ArrayList<>(available);
        free.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        List<Part> result = new ArrayList<>();
        int remaining = units;
        double used = 0;
        for (WarehouseLocationEntity bin : free) {
            int count = Math.min(remaining, unitsFit(bin, per));
            if (count <= 0) continue;
            double weight = count == remaining ? kg - used : count * per;
            result.add(new Part(bin, count, weight));
            used += weight;
            remaining -= count;
            if (remaining == 0) return result;
        }
        while (remaining > 0) {
            int count = Math.min(remaining, maxUnits);
            double weight = count == remaining ? kg - used : count * per;
            result.add(new Part(null, count, weight));
            used += weight;
            remaining -= count;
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
