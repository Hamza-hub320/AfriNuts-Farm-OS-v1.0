package com.afrinuts.farmos.utils;

import com.google.gson.*;
import java.util.*;

public final class FinanceDisplay {
    private FinanceDisplay() {}
    public static long number(JsonObject o,String k) {
        try { return o.has(k) && !o.get(k).isJsonNull()?o.get(k).getAsLong():0; } catch(Exception e){return 0;}
    }
    public static JsonArray array(JsonObject o,String k) {
        return o.has(k) && o.get(k).isJsonArray()?o.getAsJsonArray(k):new JsonArray();
    }
    public static boolean flag(JsonObject o,String k) {
        return o.has(k) && !o.get(k).isJsonNull() && o.get(k).getAsBoolean();
    }
    public static void derive(JsonObject sale) {
        JsonArray events=array(sale,"events");
        long total=number(sale,"totalFcfa"), paid=FinanceState.received(events);
        int percent=sale.has("upfrontPercent")&&!sale.get("upfrontPercent").isJsonNull()?sale.get("upfrontPercent").getAsInt():50;
        long expected=FinanceState.upfront(total,percent);
        Set<String> reversed=new HashSet<>();
        for(JsonElement el:events) {
            JsonObject e=el.getAsJsonObject();
            if ("DELIVERY_REVERSAL".equals(FinanceState.str(e,"kind"))) reversed.add(FinanceState.str(e,"reversesId"));
        }
        JsonObject delivery=null, waiver=null;
        for(JsonElement el:events) {
            JsonObject e=el.getAsJsonObject(); String kind=FinanceState.str(e,"kind");
            if ("DELIVERY".equals(kind)&&!reversed.contains(FinanceState.str(e,"id"))) delivery=e;
            if ("WAIVER".equals(kind)) waiver=e;
        }
        sale.addProperty("received",paid); sale.addProperty("expectedUpfront",expected);
        sale.addProperty("upfrontPercent",percent); sale.addProperty("upfrontReceived",paid>=expected);
        sale.addProperty("outstanding",Math.max(0,total-paid)); sale.addProperty("credit",Math.max(0,paid-total));
        sale.addProperty("partial",paid>0&&paid<total);
        if(delivery!=null)sale.add("delivery",delivery);else sale.remove("delivery");
        if(waiver!=null)sale.add("waiver",waiver);else sale.remove("waiver");
        sale.addProperty("state",FinanceState.state(!FinanceState.str(sale,"invoiceNumber").isEmpty(),
            number(sale,"dispatchedAt")>0,delivery!=null,paid,total,expected));
    }
    public static long overdueDays(JsonObject sale) {
        if(number(sale,"outstanding")==0 || !sale.has("delivery")) return 0;
        String due=FinanceState.str(sale,"balanceDueDate");
        try {
            java.time.LocalDate date=due.isEmpty()?java.time.LocalDate.parse(FinanceState.str(sale.getAsJsonObject("delivery"),"deliveryDate")):java.time.LocalDate.parse(due);
            return Math.max(0,java.time.temporal.ChronoUnit.DAYS.between(date,java.time.LocalDate.now()));
        } catch(Exception e){return 0;}
    }
    public static String money(long n) { return String.format(Locale.US,"%,d",n); }
}
