package com.afrinuts.farmos.data.notifications;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;

/** Presentation and navigation for the Supervisor's staging notice. */
public final class StagingNotice {
    private StagingNotice() {}
    public static boolean isStaging(Map<String,String> d) { return "STAGING_READY".equals(d.get("taskType")); }
    public static boolean ready(Map<String,String> d) { return "true".equals(d.get("ready")); }
    private static JsonArray array(String value) {
        try { return JsonParser.parseString(value).getAsJsonArray(); }
        catch (RuntimeException e) { return new JsonArray(); }
    }
    public static String nextBin(Map<String,String> d) {
        JsonArray released=array(d.get("releasedBins"));
        for(com.google.gson.JsonElement e:array(d.get("parts")))try {
            String bin=e.getAsJsonObject().get("bin").getAsString();
            boolean done=false;for(com.google.gson.JsonElement r:released)if(bin.equals(r.getAsString()))done=true;
            if(!done)return bin;
        } catch(RuntimeException ignored) {}
        return null;
    }
    public static String details(Map<String,String> d) {
        StringBuilder out=new StringBuilder(WarehouseTaskNotice.value(d,"lot","Lot"))
            .append(" · ").append(WarehouseTaskNotice.value(d,"programme",""))
            .append(" · ").append(WarehouseTaskNotice.value(d,"grade",""))
            .append(" · Line ").append(WarehouseTaskNotice.value(d,"plantLine","1"));
        for(com.google.gson.JsonElement e:array(d.get("parts")))try {
            JsonObject p=e.getAsJsonObject();
            out.append("\nPart ").append(p.get("index").getAsInt()).append(" · ").append(p.get("bin").getAsString())
                .append(" · ").append(p.get("bags").getAsInt()).append(" bags · ").append(p.get("kg").getAsDouble()).append(" kg");
            if(p.has("driver")&&!p.get("driver").getAsString().isEmpty())out.append(" · ").append(p.get("driver").getAsString());
            long at=p.get("confirmedAt").getAsLong();
            if(at>0)out.append(" · ").append(java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(at)));
        }catch(RuntimeException ignored) {}
        return out.toString();
    }
    public static void open(Activity a,Map<String,String> d,boolean release) {
        String bin=nextBin(d);
        if(bin==null){Toast.makeText(a,"No staging bin remains.",Toast.LENGTH_SHORT).show();return;}
        Intent i=new Intent(a,com.afrinuts.farmos.ui.plant.PlantHubActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setAction("staging:"+d.get("eventId"));
        for(Map.Entry<String,String> e:d.entrySet())i.putExtra("wh_"+e.getKey(),e.getValue());
        i.putExtra("wh_stagingBin",bin);i.putExtra("wh_stagingAction",release?"release":"view");
        a.startActivity(i);
    }
    public static void acknowledge(Activity a,Map<String,String> d) {
        if(!ready(d))return;
        String farm=d.get("farmId"),id=d.get("eventId"),uid=d.get("uid");
        if(farm==null||id==null||uid==null)return;
        java.util.Map<String,Object> update=new java.util.HashMap<>();
        update.put("state","ACKNOWLEDGED");update.put("acknowledgedBy",uid);update.put("acknowledgedAt",System.currentTimeMillis());
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("farms").document(farm)
            .collection("warehouse_notification_events").document(id).update(update)
            .addOnFailureListener(e->Toast.makeText(a,"Could not acknowledge staging. Please retry.",Toast.LENGTH_LONG).show());
    }
}
