package com.afrinuts.farmos.utils;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One source for supplier subledger balances and their delivery-date ageing. */
public final class SupplierLedgerPosition {
    public static final String UNRECORDED = "__SUPPLIER_NOT_RECORDED__";
    public static final class Position {
        public final Map<String,Long> balances=new LinkedHashMap<>();
        public final long[] buckets=new long[4];
        public final List<Map<String,Long>> byBucket=new ArrayList<>();
        public final List<Map<String,Integer>> oldestDays=new ArrayList<>();
        public long undated;
        public long detailTotal(){long total=0;for(long value:balances.values())total+=value;return total;}
        public long agedTotal(){long total=undated;for(long value:buckets)total+=value;return total;}
    }
    private static final class OpenLine {long date,amount;String lot;OpenLine(long d,long a,String l){date=d;amount=a;lot=l;}}
    private SupplierLedgerPosition() {}
    public static Position calculate(List<AccountingCore.Entry> source, LocalDate today) {
        Position result=new Position();for(int i=0;i<4;i++){result.byBucket.add(new LinkedHashMap<>());result.oldestDays.add(new HashMap<>());}
        List<AccountingCore.Entry> entries=new ArrayList<>(source);entries.sort(Comparator.comparingLong(e->e.date));Map<String,AccountingCore.Entry> byId=new HashMap<>();for(AccountingCore.Entry e:entries)if(e.id!=null)byId.put(e.id,e);Map<String,List<OpenLine>> open=new LinkedHashMap<>();
        for(AccountingCore.Entry entry:entries)if(!entry.simulation)for(JsonElement item:entry.lines){JsonObject line=item.getAsJsonObject();if(!"401".equals(FinanceState.str(line,"code")))continue;String ref=FinanceState.str(line,"subledgerRef");if(ref.isEmpty()&&entry.reversesId!=null&&!entry.reversesId.isEmpty()){AccountingCore.Entry original=byId.get(entry.reversesId);if(original!=null)for(JsonElement old:original.lines){JsonObject prior=old.getAsJsonObject();String candidate=FinanceState.str(prior,"subledgerRef");if("401".equals(FinanceState.str(prior,"code"))&&!candidate.isEmpty()){ref=candidate;break;}}}if(ref.isEmpty())ref=UNRECORDED;
            long delta=num(line,"credit")-num(line,"debit");if(delta==0)continue;result.balances.put(ref,result.balances.getOrDefault(ref,0L)+delta);List<OpenLine> lines=open.computeIfAbsent(ref,k->new ArrayList<>());
            if(delta>0){boolean intake=entry.sourceKind!=null&&entry.sourceKind.startsWith("INTAKE");lines.add(new OpenLine(intake?entry.date:0,delta,FinanceState.str(line,"lotRef")));}
            else{long reduction=-delta;String lot=FinanceState.str(line,"lotRef");for(int pass=0;pass<2&&reduction>0;pass++)for(OpenLine candidate:lines){if(candidate.amount<=0)continue;if(pass==0&&!lot.isEmpty()&&!lot.equals(candidate.lot))continue;if(pass==0&&lot.isEmpty())continue;long used=Math.min(reduction,candidate.amount);candidate.amount-=used;reduction-=used;if(reduction==0)break;}if(reduction>0)for(OpenLine candidate:lines){if(candidate.amount<=0)continue;long used=Math.min(reduction,candidate.amount);candidate.amount-=used;reduction-=used;if(reduction==0)break;}}
        }
        for(Map.Entry<String,List<OpenLine>> supplier:open.entrySet())for(OpenLine line:supplier.getValue())if(line.amount>0){if(line.date<=0){result.undated+=line.amount;continue;}LocalDate delivery=java.time.Instant.ofEpochMilli(line.date).atZone(ZoneId.systemDefault()).toLocalDate();long days=Math.max(0,ChronoUnit.DAYS.between(delivery,today));int bucket=days<=30?0:days<=60?1:days<=90?2:3;result.buckets[bucket]+=line.amount;Map<String,Long> amounts=result.byBucket.get(bucket);amounts.put(supplier.getKey(),amounts.getOrDefault(supplier.getKey(),0L)+line.amount);Map<String,Integer> ages=result.oldestDays.get(bucket);ages.put(supplier.getKey(),Math.max(ages.getOrDefault(supplier.getKey(),0),Math.toIntExact(Math.min(days,Integer.MAX_VALUE))));}
        result.balances.entrySet().removeIf(e->e.getValue()==0);return result;
    }
    private static long num(JsonObject object,String key){try{return object.has(key)?object.get(key).getAsLong():0;}catch(Exception ignored){return 0;}}
}
