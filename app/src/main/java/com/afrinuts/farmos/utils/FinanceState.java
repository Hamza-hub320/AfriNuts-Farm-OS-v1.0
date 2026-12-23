package com.afrinuts.farmos.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Set;

public final class FinanceState {
    private FinanceState() {}
    public static long wholeFcfa(double amount) {
        if (!Double.isFinite(amount) || amount < 0) throw new IllegalArgumentException("Invalid amount");
        return BigDecimal.valueOf(amount).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
    public static long upfront(long total, int percent) {
        return BigDecimal.valueOf(total).multiply(BigDecimal.valueOf(percent))
            .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
    }
    public static long received(JsonArray events) {
        Set<String> reversed = new HashSet<>();
        for (int i=0;i<events.size();i++) {
            JsonObject e=events.get(i).getAsJsonObject();
            if ("RECEIPT_REVERSAL".equals(str(e,"kind"))) reversed.add(str(e,"reversesId"));
        }
        long amount=0;
        for (int i=0;i<events.size();i++) {
            JsonObject e=events.get(i).getAsJsonObject();
            if ("RECEIPT".equals(str(e,"kind")) && !reversed.contains(str(e,"id")) && e.has("amountFcfa"))
                amount=Math.addExact(amount,e.get("amountFcfa").getAsLong());
        }
        return amount;
    }
    public static String str(JsonObject o,String key) {
        return o != null && o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }
    public static boolean dispatchNeedsAttention(boolean approved,long expected,long received,long dispatchedAt,boolean waived) {
        return approved && expected > received && dispatchedAt == 0 && !waived;
    }
    public static String state(boolean invoice, boolean dispatched, boolean delivered, long received, long total, long upfront) {
        if (invoice && total > 0 && received >= total) return "BALANCE_RECEIVED";
        if (dispatched && delivered) return "DELIVERED";
        if (dispatched) return "DISPATCHED";
        if (invoice && received >= upfront) return "UPFRONT_RECEIVED";
        return invoice ? "INVOICED" : "AGREED";
    }
}
