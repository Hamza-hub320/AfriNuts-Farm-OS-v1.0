package com.afrinuts.farmos.data.notifications;

import android.app.Activity;
import android.content.Intent;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;
import java.util.Locale;

/** Presentation and navigation for the Supervisor's staging arrival. */
public final class StagingNotice {
    private StagingNotice() {}
    public static boolean isStaging(Map<String,String> d) { return "STAGING_READY".equals(d.get("taskType")); }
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
