package com.afrinuts.farmos.data.notifications;

import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

/** Select a task head before comparing delivery times across tasks. */
public final class WarehouseNoticeOrder {
    private WarehouseNoticeOrder() {}
    public static <T> T head(List<T> rows, Function<T,String> group, ToIntFunction<T> index,
                             Predicate<T> blocked, ToLongFunction<T> time, Function<T,String> id) {
        Map<String,T> heads=new HashMap<>();
        for(T row:rows){
            String key=group.apply(row);
            T old=heads.get(key);
            if(old==null || index.applyAsInt(row)<index.applyAsInt(old)
                    || (index.applyAsInt(row)==index.applyAsInt(old) && id.apply(row).compareTo(id.apply(old))<0))
                heads.put(key,row);
        }
        T best=null;
        for(T row:heads.values()){
            if(best==null || (blocked.test(row)&&!blocked.test(best))
                    || (blocked.test(row)==blocked.test(best) && (time.applyAsLong(row)>time.applyAsLong(best)
                    || (time.applyAsLong(row)==time.applyAsLong(best) && id.apply(row).compareTo(id.apply(best))<0))))
                best=row;
        }
        return best;
    }
}
