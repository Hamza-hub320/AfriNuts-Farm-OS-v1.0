package com.afrinuts.farmos.ui.plant;

import java.util.*;
import java.util.function.*;

/** Orders physical parts using the earliest remaining part of each task. */
final class WarehouseTaskOrder {
    static <T> Map<String,Integer> firstParts(List<T> rows, Function<T,String> key, ToIntFunction<T> index) {
        Map<String,Integer> first=new HashMap<>();
        for(T row:rows)first.merge(key.apply(row),index.applyAsInt(row),Math::min);
        return first;
    }
    static <T> void sort(List<T> rows, Function<T,String> key, ToIntFunction<T> index,
                         Predicate<T> blocked, Comparator<T> tie) {
        Map<String,Integer> first=firstParts(rows,key,index);
        Map<String,T> heads=new HashMap<>();
        for(T row:rows)if(index.applyAsInt(row)==first.get(key.apply(row)))heads.put(key.apply(row),row);
        rows.sort((a,b)->{
            String ka=key.apply(a),kb=key.apply(b);
            if(ka.equals(kb))return Integer.compare(index.applyAsInt(a),index.applyAsInt(b));
            T ha=heads.get(ka),hb=heads.get(kb);
            int c=Boolean.compare(!blocked.test(ha),!blocked.test(hb));
            if(c!=0)return c;
            c=Boolean.compare(index.applyAsInt(a)!=first.get(ka),index.applyAsInt(b)!=first.get(kb));
            if(c!=0)return c;
            c=tie.compare(ha,hb);
            return c!=0?c:ka.compareTo(kb);
        });
    }
    private WarehouseTaskOrder(){}
}
