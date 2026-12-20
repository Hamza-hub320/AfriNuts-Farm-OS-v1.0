package com.afrinuts.farmos.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Allocates packed weight to physical cartons. Grade weights do not identify cartons. */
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

    public static List<Carton> allocate(double packedKg, int count, Map<String, Double> gradeWeights) {
        // A kilogram breakdown alone cannot identify the grade of an individual carton.
        return allocateByGrade(packedKg,count,null);
    }

    public static List<Carton> allocateByGrade(double packedKg, int count, Map<String, Integer> cartonCounts) {
        if (!Double.isFinite(packedKg) || packedKg <= 0 || count <= 0 || count > 100000)
            throw new IllegalArgumentException("Recorded packed weight and carton count are required.");
        Map<String,Integer> grades=new LinkedHashMap<>();
        long sum=0;
        if(cartonCounts!=null) for(Map.Entry<String,Integer> e:cartonCounts.entrySet()) {
            Integer n=e.getValue();
            if(n==null || n<0 || e.getKey()==null || e.getKey().trim().isEmpty())
                throw new IllegalArgumentException("Invalid carton grade count.");
            if(n>0){grades.put(e.getKey(),n);sum+=n;}
        }
        if(grades.isEmpty()) grades.put("Mixed grade",count);
        else if(sum!=count) throw new IllegalArgumentException("Grade carton counts must equal the packed carton count.");
        BigDecimal total=BigDecimal.valueOf(packedKg).stripTrailingZeros();
        int scale=Math.max(1,total.scale());
        BigDecimal average=total.divide(BigDecimal.valueOf(count),scale,RoundingMode.HALF_UP);
        BigDecimal last=total.subtract(average.multiply(BigDecimal.valueOf(count-1)));
        if(average.signum()<=0 || last.signum()<=0){
            scale=Math.max(scale,8);
            average=total.divide(BigDecimal.valueOf(count),scale,RoundingMode.DOWN);
            last=total.subtract(average.multiply(BigDecimal.valueOf(count-1)));
        }
        List<Carton> result=new ArrayList<>(count);
        for(Map.Entry<String,Integer> e:grades.entrySet()) for(int i=0;i<e.getValue();i++){
            int number=result.size()+1;
            result.add(new Carton(number,e.getKey(),number==count?last:average));
        }
        return result;
    }
}
