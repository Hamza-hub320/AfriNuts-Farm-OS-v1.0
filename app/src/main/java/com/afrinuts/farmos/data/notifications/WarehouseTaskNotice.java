package com.afrinuts.farmos.data.notifications;

import com.google.firebase.firestore.DocumentSnapshot;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.text.DecimalFormat;

/** Shared presentation of a warehouse event across push, inbox and the in-app banner. */
public final class WarehouseTaskNotice {
    private WarehouseTaskNotice() {}
    public static String value(Map<String,String> m,String key,String fallback) {
        String v=m.get(key);return v==null||v.isEmpty()?fallback:v;
    }
    public static Map<String,String> from(DocumentSnapshot d,String uid,String farm) {
        Map<String,String> m=new HashMap<>();
        m.put("uid",uid);m.put("farmId",farm);m.put("eventId",d.getId());
        String[][] fields={{"batchId","batchId"},{"type","taskType"},{"partIndex","partIndex"},
            {"totalParts","totalParts"},{"units","units"},{"unit","unit"},{"kg","kg"},
            {"programme","programme"},{"grade","grade"},{"from","from"},{"to","to"},
            {"zone","zone"},{"buyer","buyer"},{"offer","offer"},{"reason","reason"},{"createdAt","createdAt"}};
        for(String[] f:fields)if(d.get(f[0])!=null)m.put(f[1],String.valueOf(d.get(f[0])));
        m.put("lot",com.afrinuts.farmos.utils.LotDisplay.shortId(d.getString("lot"),d.getString("programme")));
        if ("DISPATCH_READY".equals(d.getString("type"))) {
            m.put("dispatchBins",new com.google.gson.Gson().toJson(d.get("dispatchBins")));
        }
        if ("STAGING_READY".equals(d.getString("type"))) {
            com.google.gson.Gson gson=new com.google.gson.Gson();
            m.put("stagingBins",gson.toJson(d.get("stagingBins")));
            m.put("plantLine",String.valueOf(d.get("plantLine")));
        }
        Long rev=d.getLong("revision"),seq=d.getLong("deliverySequence"),seen=d.getLong("seenAt");
        m.put("delivery",(rev==null?0:rev)+"-"+(seq==null?0:seq));
        Long count=d.getLong("reminderCount");
        m.put("reminderCount",String.valueOf(count==null?(seq!=null&&seq>0?1:0):count));
        m.put("blocked",String.valueOf(Boolean.TRUE.equals(d.getBoolean("blocked"))));
        m.put("seen",String.valueOf(seen!=null&&seen>0));
        m.put("estimatedUnits",String.valueOf(Boolean.TRUE.equals(d.getBoolean("estimatedUnits"))));
        Map<String,String> override=WarehouseNotificationRuntime.noticeOverride(d.getId());
        if(override!=null)m.putAll(override);
        return m;
    }
    public static String type(Map<String,String> m) {
        switch(value(m,"taskType","")) {
            case "DISPATCH_READY":return "Dispatch ready";
            case "STAGING_READY":return "In staging";
            case "PUTAWAY":return "Putaway";case "PICK":return "Pick";
            case "DISPATCH":return "Dispatch pick";case "EXIT":return "Exit pick";
            default:return "Warehouse task";
        }
    }
    public static String title(Map<String,String> m) {
        if("DISPATCH_READY".equals(m.get("taskType")))return "In Dispatch — ready to confirm";
        if("STAGING_READY".equals(m.get("taskType")))return "Lot in staging — ready for crew";
        if(blocked(m))return "Warehouse task blocked";
        if(sequence(m)>0)return "Warehouse reminder";
        switch(value(m,"taskType","")) {
            case "PUTAWAY":return "New putaway task";case "PICK":return "New pick task";
            case "DISPATCH":return "Dispatch pick";case "EXIT":return "Exit pick";
            default:return "New warehouse task";
        }
    }
    public static boolean blocked(Map<String,String> m){return "true".equals(m.get("blocked"));}
    public static int sequence(Map<String,String> m){
        try{return Integer.parseInt(value(m,"delivery","0-0").split("-")[1]);}catch(Exception e){return 0;}
    }
    public static int reminderNumber(Map<String,String> m){
        try{return Math.max(1,Math.min(3,Integer.parseInt(value(m,"reminderCount","1"))));}
        catch(Exception e){return 1;}
    }
    public static String part(Map<String,String> m){return "Part "+value(m,"partIndex","1")+" of "+value(m,"totalParts","1");}
    public static String quantity(Map<String,String> m){
        String units=value(m,"units","0"), kg=value(m,"kg","0");
        try{kg=new DecimalFormat("#,##0.##").format(Double.parseDouble(kg));}catch(Exception ignored){}
        boolean estimated="true".equals(m.get("estimatedUnits"));
        if("0".equals(units) && "bags".equals(m.get("unit"))){
            try{units=String.valueOf(Math.max(1,Math.round(Double.parseDouble(m.get("kg"))/com.afrinuts.farmos.ui.plant.WarehouseSplitPlanner.STANDARD_JUTE_BAG_KG)));estimated=true;}catch(Exception ignored){}
        }
        String count="0".equals(units)?"Cartons to count":units+" "+value(m,"unit","units")+(estimated?" (est.)":"");
        return count+" · "+kg+" kg";
    }
    public static String routeFrom(Map<String,String> m){return value(m,"from","PUTAWAY".equals(m.get("taskType"))?"Intake":"Source");}
    public static String routeTo(Map<String,String> m){return value(m,"to","No bin yet");}
    public static String zone(String code) {
        if(code.startsWith("RCN-"))return "RCN store";
        if(code.startsWith("STG-"))return "Processing staging";
        if(code.startsWith("FIN-"))return "Finished kernels";
        if(code.startsWith("DSP-"))return "Dispatch";
        if(code.startsWith("HLD-"))return "Held / quarantine";
        if("Intake".equals(code))return "RCN received";
        return code;
    }
    public static String routeDescription(String code,String programme) {
        String[] p=code.split("-");
        if(p.length==4)return zone(code)+" · Bay "+p[1]+" · "+programme;
        return zone(code);
    }
}
