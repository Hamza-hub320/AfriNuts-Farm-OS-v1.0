package com.afrinuts.farmos.utils;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Stable, structured identity for an automatic RCN intake journal. */
public final class IntakePostingFacts {
    public final String lot, grade, supplierRef, supplierName, narration;
    public final double weightKg;
    public final long pricePerKg, amount;

    public IntakePostingFacts(String lot,String grade,double weightKg,long pricePerKg,long amount,
                              String supplierRef,String supplierName,String narration) {
        this.lot=lot==null?"":lot; this.grade=grade==null?"Not graded":grade;
        this.weightKg=weightKg; this.pricePerKg=pricePerKg; this.amount=amount;
        this.supplierRef=supplierRef==null||supplierRef.isEmpty()?"unknown":supplierRef;
        this.supplierName=supplierName==null?"":supplierName; this.narration=narration==null?"":narration;
    }

    public String versionKey() {
        String facts=amount+"|"+grade+"|"+Double.toString(weightKg)+"|"+pricePerKg+"|"+supplierRef;
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(facts.getBytes(StandardCharsets.UTF_8));
            StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b));
            return out.toString();
        } catch(Exception impossible) { throw new IllegalStateException(impossible); }
    }

    /** Includes legacy supplier-less narrations, but still checks the posted amount and subledger. */
    public boolean matches(AccountingCore.Entry entry) {
        if(entry==null||entry.total!=amount)return false;
        boolean debit=false,credit=false;
        for(com.google.gson.JsonElement item:entry.lines) {
            JsonObject line=item.getAsJsonObject();
            if("311".equals(FinanceState.str(line,"code")) && lot.equals(FinanceState.str(line,"lotRef"))
                    && value(line,"debit")==amount && value(line,"credit")==0)debit=true;
            if("401".equals(FinanceState.str(line,"code")) && lot.equals(FinanceState.str(line,"lotRef"))
                    && supplierRef.equals(FinanceState.str(line,"subledgerRef"))
                    && value(line,"credit")==amount && value(line,"debit")==0)credit=true;
        }
        if(!debit||!credit)return false;
        String stored=entry.narration==null?"":entry.narration;
        String key=":"+versionKey()+":";
        if(entry.sourceId!=null&&(entry.sourceId.contains(key)||entry.sourceId.endsWith(":"+versionKey())))return true;
        if(stored.equals(narration)||stored.startsWith(legacyPrefix()))return true;
        // Historical “Cashew accepted” entries used the same facts in a shorter narration.
        return stored.startsWith("Cashew accepted — "+lot) && stored.contains(grade)
                && stored.contains(Math.round(weightKg)+" kg") && stored.contains(pricePerKg+" FCFA/kg");
    }
    private String legacyPrefix() {
        String suffix=supplierName.isEmpty()?"":" · supplier "+supplierName;
        if(!suffix.isEmpty()&&narration.endsWith(suffix))return narration.substring(0,narration.length()-suffix.length());
        return narration;
    }
    private static long value(JsonObject o,String key){try{return o.has(key)?o.get(key).getAsLong():0;}catch(Exception ignored){return 0;}}
}
