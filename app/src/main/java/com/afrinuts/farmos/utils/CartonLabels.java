package com.afrinuts.farmos.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Allocates recorded grade weights into whole cartons without losing packed weight. */
public final class CartonLabels {
    private CartonLabels() {}
    public static final class Carton {
        public final int number;
        public final String grade;
        public final BigDecimal kg;
        public Carton(int number, String grade, BigDecimal kg) {
            this.number=number; this.grade=grade; this.kg=kg;
        }
    }

    public static List<Carton> allocate(double packedKg, int count, Map<String, Double> grades) {
        if (!Double.isFinite(packedKg) || packedKg <= 0 || count <= 0 || count > 100000)
            throw new IllegalArgumentException("Recorded packed weight and carton count are required.");
        BigDecimal total=BigDecimal.valueOf(packedKg);
        List<String> names=new ArrayList<>();
        List<BigDecimal> weights=new ArrayList<>();
        BigDecimal sum=BigDecimal.ZERO;
        for (Map.Entry<String, Double> entry:grades.entrySet()) {
            Double value=entry.getValue();
            if(value==null || !Double.isFinite(value) || value<0)
                throw new IllegalArgumentException("Invalid recorded grade weight.");
            if(value>0) {
                BigDecimal weight=BigDecimal.valueOf(value);
                names.add(entry.getKey()); weights.add(weight); sum=sum.add(weight);
            }
        }
        if(names.isEmpty() || sum.subtract(total).abs().compareTo(new BigDecimal("0.000001"))>0 || names.size()>count)
            throw new IllegalArgumentException("Grade weights must equal packed weight and fit the carton count.");
        // Assign at least one carton per recorded grade, then distribute the remainder
        // by greatest proportional deficit.
        int[] cartons=new int[names.size()];
        java.util.Arrays.fill(cartons,1);
        for(int n=names.size();n<count;n++) {
            int best=0;
            for(int i=1;i<cartons.length;i++)
                if(weights.get(i).doubleValue()/ (cartons[i]+1) >
                        weights.get(best).doubleValue()/ (cartons[best]+1)) best=i;
            cartons[best]++;
        }
        List<Carton> result=new ArrayList<>();
        for(int i=0;i<cartons.length;i++) {
            BigDecimal weight=weights.get(i);
            int n=cartons[i];
            BigDecimal average=weight.divide(BigDecimal.valueOf(n),1,RoundingMode.HALF_UP);
            BigDecimal last=weight.subtract(average.multiply(BigDecimal.valueOf(n-1)));
            if(last.signum()<=0 || average.signum()<=0) {
                average=weight.divide(BigDecimal.valueOf(n),Math.max(1,weight.scale()+1),RoundingMode.DOWN);
                last=weight.subtract(average.multiply(BigDecimal.valueOf(n-1)));
            }
            for(int j=0;j<n;j++)
                result.add(new Carton(result.size()+1,names.get(i),j==n-1?last:average));
        }
        return result;
    }
}
