package com.afrinuts.farmos.data.notifications;

import android.app.Activity;
import android.content.Intent;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Presentation and navigation for the Supervisor's staging arrival. */
public final class StagingNotice {
    private StagingNotice() {}
    public static boolean isStaging(Map<String,String> d) { return "STAGING_READY".equals(d.get("taskType")); }
    public static final class Bin {
        public final String code;
        public final int partIndex, totalParts, bags;
        public final double kg;
        private Bin(String code,int partIndex,int totalParts,int bags,double kg) {
            this.code=code;this.partIndex=partIndex;this.totalParts=totalParts;this.bags=bags;this.kg=kg;
        }
        public String part() { return "Part "+partIndex+" of "+totalParts; }
        public String weight() { return String.format(Locale.US,"%,.0f kg",kg); }
        public String quantity() { return bags+" bags"; }
        public String description() { return code+", "+part()+", "+quantity()+", "+weight(); }
    }
    /** Returns an empty list for incomplete or malformed payloads. */
    public static List<Bin> bins(Map<String,String> d) {
        List<Bin> result=new ArrayList<>();
        try {
            JsonArray array=JsonParser.parseString(d.get("stagingBins")).getAsJsonArray();
            for(com.google.gson.JsonElement element:array) {
                JsonObject p=element.getAsJsonObject();
                String code=p.get("code").getAsString().trim();
                int index=p.get("partIndex").getAsInt(),total=p.get("totalParts").getAsInt(),bags=p.get("bags").getAsInt();
                double kg=p.get("kg").getAsDouble();
                if(code.isEmpty()||index<1||total<index||bags<0||!Double.isFinite(kg)||kg<0)return Collections.emptyList();
                result.add(new Bin(code,index,total,bags,kg));
            }
            Collections.sort(result,(a,b)->Integer.compare(a.partIndex,b.partIndex));
        } catch(RuntimeException e) { return Collections.emptyList(); }
        return result;
    }
    public static String total(List<Bin> bins) {
        long bags=0;double kg=0;
        for(Bin bin:bins){bags+=bin.bags;kg+=bin.kg;}
        return String.format(Locale.US,"%,d bags · %,.0f kg",bags,kg);
    }
    public static String details(Map<String,String> d) {
        StringBuilder out=new StringBuilder();
        try {
            JsonArray bins=JsonParser.parseString(d.get("stagingBins")).getAsJsonArray();
            for(com.google.gson.JsonElement e:bins){
                JsonObject p=e.getAsJsonObject();
                if(out.length()>0)out.append("\n");
                out.append(p.get("code").getAsString()).append(" · Part ").append(p.get("partIndex").getAsInt())
                    .append(" of ").append(p.get("totalParts").getAsInt()).append(" · ")
                    .append(p.get("bags").getAsInt()).append(" bags · ")
                    .append(String.format(Locale.US,"%,.0f",p.get("kg").getAsDouble())).append(" kg");
            }
        }catch(RuntimeException ignored){}
        out.append("\n").append(WarehouseTaskNotice.value(d,"programme","")).append(" · ")
            .append(WarehouseTaskNotice.value(d,"grade","")).append(" · Line ")
            .append(WarehouseTaskNotice.value(d,"plantLine","1"));
        return out.toString();
    }
    public static void open(Activity a,Map<String,String> d) {
        WarehouseNotificationRuntime.markSeen(d.get("farmId"),d.get("eventId"));
        Intent i=new Intent(a,com.afrinuts.farmos.ui.plant.PlantHubActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setAction("staging:"+d.get("eventId"));
        for(Map.Entry<String,String> e:d.entrySet())i.putExtra("wh_"+e.getKey(),e.getValue());
        i.putExtra("wh_zone","STAGING");a.startActivity(i);
    }
}
