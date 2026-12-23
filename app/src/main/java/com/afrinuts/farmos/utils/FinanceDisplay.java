package com.afrinuts.farmos.utils;

import com.google.gson.*;
import java.util.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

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
    public static int balanceDueDays(JsonObject sale) {
        try {
            JsonElement value=sale.get("balanceDueDays");
            if(value==null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return 5;
            int days=value.getAsBigDecimal().intValueExact();
            return days>=0 && days<=365?days:5;
        } catch(Exception ignored) { return 5; }
    }
    private static LocalDate calendarDate(String value) {
        try {
            if(!value.matches("\\d{4}-\\d{2}-\\d{2}")) return null;
            return LocalDate.parse(value);
        } catch(Exception ignored) { return null; }
    }
    public static String balanceDueDate(JsonObject sale) {
        if(!sale.has("delivery") || !sale.get("delivery").isJsonObject()) return "";
        LocalDate delivery=calendarDate(FinanceState.str(sale.getAsJsonObject("delivery"),"deliveryDate"));
        if(delivery==null) return "";
        String explicit=FinanceState.str(sale,sale.has("agreedBalanceDueDate")?"agreedBalanceDueDate":"balanceDueDate");
        LocalDate agreed=calendarDate(explicit);
        return (agreed!=null?agreed:delivery.plusDays(balanceDueDays(sale))).toString();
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
        if(!sale.has("agreedBalanceDueDate")) {
            String explicit=FinanceState.str(sale,"balanceDueDate");
            sale.addProperty("agreedBalanceDueDate",calendarDate(explicit)==null?null:explicit);
        }
        sale.addProperty("balanceDueDays",balanceDueDays(sale));
        String due=balanceDueDate(sale);
        sale.addProperty("balanceDueDate",due.isEmpty()?null:due);
        sale.addProperty("state",FinanceState.state(!FinanceState.str(sale,"invoiceNumber").isEmpty(),
            number(sale,"dispatchedAt")>0,delivery!=null,paid,total,expected));
    }
    public static long overdueDays(JsonObject sale) {
        return overdueDays(sale,LocalDate.now(ZoneId.of("Africa/Abidjan")));
    }
    public static long overdueDays(JsonObject sale,LocalDate today) {
        if(number(sale,"outstanding")<=0) return 0;
        LocalDate date=calendarDate(balanceDueDate(sale));
        return date==null?0:Math.max(0,ChronoUnit.DAYS.between(date,today));
    }
    public static String money(long n) { return String.format(Locale.US,"%,d",n); }
}
