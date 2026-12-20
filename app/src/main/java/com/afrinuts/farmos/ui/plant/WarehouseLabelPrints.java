package com.afrinuts.farmos.ui.plant;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.print.PrintJob;
import android.print.PrintManager;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.*;
import com.google.gson.*;
import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.*;

final class WarehouseLabelPrints {
    private static final String CARTONS="CARTON_LABEL ";
    private static final String STYLE="<style>body{font-family:sans-serif;color:#1c1b1a;margin:0}section{box-sizing:border-box;padding:16px;border:2px solid #1c1b1a;border-radius:14px;margin:0 0 12px;break-inside:avoid}h1{font-size:30px;margin:8px 0}small{font-size:12px;overflow-wrap:anywhere}p{margin:8px 0}table{width:100%;border-collapse:collapse}td{padding:5px 0;vertical-align:top}td:last-child{text-align:right;font-weight:bold}.green{background:#0a5530;color:white;border:0}.band{background:#0e6b3c;color:white;padding:10px;border-radius:8px;text-align:center;font-weight:bold}.qr{width:86px;height:86px;image-rendering:pixelated} @media print{section{break-after:page;border-radius:0;margin:0;min-height:0}body{-webkit-print-color-adjust:exact;print-color-adjust:exact}}</style>";
    private WarehouseLabelPrints() {}
    private static String esc(String s){return android.text.TextUtils.htmlEncode(s==null?"—":s);}
    private static String qr(String value){
        Bitmap b=QRCodeGenerator.generateQRCode(value);
        if(b==null)return "";
        ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.PNG,100,out);
        return "<img class='qr' src='data:image/png;base64,"+android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP)+"'>";
    }
    private static String row(String k,String v){return "<tr><td>"+esc(k)+"</td><td>"+esc(v)+"</td></tr>";}
    private static String date(long t){return new SimpleDateFormat("d MMM yyyy",Locale.getDefault()).format(new Date(t));}
    private static String programme(String id){String[] p=id==null?new String[0]:id.split("-");return p.length==5?p[2]:"";}
    private static String doc(String body){return "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"+STYLE+"</head><body>"+body+"</body></html>";}
    private static String rack(WarehouseLocationEntity l,String prog){
        return "<section class='green'><small>RACK PLATE · PERMANENT · FIXED TO THE RACK</small><h1>"+esc(l.getCode())+"</h1><p>"
                +esc(l.getZone()+" · Bay "+l.getBay()+" · Rack "+l.getRack()+" · Level "+l.getLevel())
                +"</p><p>"+esc(LotDisplay.programmeText(prog))+"</p><table><tr><td>AfriNuts NDC<br>One batch per bin</td><td>"
                +qr("farmos://warehouse/bin/"+l.getCode())+"<br><small>Internal · login required</small></td></tr></table></section>";
    }
    private static String sign(WarehouseLocationEntity l,String prog){
        String zone=l.getZone();
        String p="ORG".equalsIgnoreCase(prog)||"CONV".equalsIgnoreCase(prog)
                ?LotDisplay.programmeText(prog):"MIXED";
        return "<section class='green'><small>BAY SIGN · PERMANENT · OVER THE AISLE</small><h1>BAY "
                +esc(l.getCode().substring(0,l.getCode().lastIndexOf("-",l.getCode().lastIndexOf("-")-1)))+"</h1><p>"+esc(zone+" · "+p)+"</p></section>";
    }
    static void rackPreview(Activity a,List<WarehouseLocationEntity> bins,String prog,boolean bay,Runnable printed){
        if(bins.isEmpty())return;
        StringBuilder html=new StringBuilder();
        if(bay)html.append(sign(bins.get(0),prog));
        for(WarehouseLocationEntity l:bins)html.append(rack(l,prog));
        preview(a,"Print rack plates",bay?"Bay created · "+bins.size()+" bins":"Location setup · "+bins.get(0).getCode(),
                doc(html.toString()),"Later","Print rack plates ("+bins.size()+")",printed);
    }
    static void singleRack(Activity a,WarehouseLocationEntity bin,String prog,Runnable printed){
        preview(a,"Print rack plate",bin.getCode(),doc(rack(bin,prog)),"Cancel","Print rack plate",printed);
    }
    static android.print.PrintAttributes thermalAttributes(){
        return new android.print.PrintAttributes.Builder().setMediaSize(
            new android.print.PrintAttributes.MediaSize("THERMAL_100_150","100 × 150 mm",3937,5906)).build();
    }
    static void preview(Activity a,String title,String subtitle,String html,String cancel,String action,Runnable printed){
        LinearLayout body=new LinearLayout(a);body.setOrientation(1);
        WebView web=new WebView(a);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
        web.getSettings().setBlockNetworkLoads(true);
        int density=(int)(a.getResources().getDisplayMetrics().density*420);
        body.addView(web,new LinearLayout.LayoutParams(-1,density));
        web.loadDataWithBaseURL(null,html,"text/html","UTF-8",null);
        WarehouseSheet.showScrollableActions(a,title,subtitle,body,cancel,action,d->{
            PrintManager pm=(PrintManager)a.getSystemService(Context.PRINT_SERVICE);if(pm==null)return false;
            WebView output=new WebView(a);output.getSettings().setBlockNetworkLoads(true);
            output.setWebViewClient(new WebViewClient(){@Override public void onPageFinished(WebView view,String url){
                PrintJob job=pm.print(title,view.createPrintDocumentAdapter(title),title.toLowerCase(Locale.ROOT).contains("carton")||title.contains("HELD")?thermalAttributes():
                    new android.print.PrintAttributes.Builder().setMediaSize(android.print.PrintAttributes.MediaSize.ISO_A4).build());
                android.os.Handler h=new android.os.Handler(android.os.Looper.getMainLooper());
                h.post(new Runnable(){int tries;public void run(){
                    if(job.isCompleted()){printed.run();output.destroy();}
                    else if(job.isCancelled()||job.isFailed()||++tries>600)output.destroy();
                    else h.postDelayed(this,1000);
                }});
            }});
            output.loadDataWithBaseURL(null,html,"text/html","UTF-8",null);return true;
        });
    }
    private static JsonObject snapshot(QualityBatchEntity b,StageRecordEntity stage){
        if(stage==null||stage.getStage()!=9)throw new IllegalArgumentException("Stage 9 packing is required.");
        JsonObject data=JsonParser.parseString(stage.getStageDataJson()).getAsJsonObject();
        int count;
        try {count=data.get("Carton count").getAsBigDecimal().intValueExact();}
        catch(Exception e){throw new IllegalArgumentException("A whole Stage 9 carton count is required.");}
        LinkedHashMap<String,Double> grades=new LinkedHashMap<>();
        for(String g:new String[]{"W180","W240","W320","W450","Broken","Splits"}){
            JsonElement v=data.get(g+" (kg)");
            grades.put(g,v==null||v.isJsonNull()||v.getAsString().isEmpty()?0:v.getAsDouble());
        }
        List<CartonLabels.Carton> plan=CartonLabels.allocate(stage.getOutputWeightKg(),count,grades);
        JsonObject s=new JsonObject();s.addProperty("batchNumber",b.getBatchNumber());s.addProperty("batchId",b.getId());
        s.addProperty("programme",WarehouseProgramme.of(b));s.addProperty("date",stage.getDate());
        s.addProperty("totalKg",stage.getOutputWeightKg());JsonArray rows=new JsonArray();
        for(CartonLabels.Carton c:plan){JsonObject o=new JsonObject();o.addProperty("number",c.number);o.addProperty("grade",c.grade);o.addProperty("kg",c.kg.toPlainString());rows.add(o);}
        s.add("cartons",rows);return s;
    }
    private static String cartonHtml(JsonObject s,int index){
        JsonArray rows=s.getAsJsonArray("cartons");JsonObject c=rows.get(index).getAsJsonObject();
        String full=s.get("batchNumber").getAsString(),prog=s.get("programme").getAsString();
        return "<section><small>CARTON LABEL · KERNELS</small><h1>"+esc(LotDisplay.shortId(full,prog))
            +"</h1><small>"+esc(full)+"</small><hr><table>"+row("Grade",c.get("grade").getAsString())
            +row("Programme",LotDisplay.programmeText(prog))+row("Net weight",c.get("kg").getAsString()+" kg")
            +row("Packed",date(s.get("date").getAsLong()))+"</table><p class='band'>Carton "+(index+1)+" of "+rows.size()
            +"</p><table><tr><td>AfriNuts Export SARL<br><small>Internal QR · login required</small></td><td>"
            +qr("farmos://warehouse/batch/"+s.get("batchId").getAsLong())+"</td></tr></table></section>";
    }
    // Movement records are synced audit records. A later physical move invalidates the snapshot.
    static WarehouseMoveEntity lastCartonPrint(List<WarehouseMoveEntity> moves,long batch){
        for(WarehouseMoveEntity m:moves)if(m.getBatchId()==batch){
            String r=m.getReason()==null?"":m.getReason();
            if(r.startsWith(CARTONS))return m;
            if(m.getFromCode()!=null&&m.getToCode()!=null&&!m.getFromCode().equals(m.getToCode()))return null;
        }
        return null;
    }
    static int count(StageRecordEntity stage){
        try{return JsonParser.parseString(stage.getStageDataJson()).getAsJsonObject().get("Carton count").getAsBigDecimal().intValueExact();}
        catch(Exception e){return 0;}
    }
    static void cartons(Activity a,QualityBatchEntity b,StageRecordEntity stage,String roles,Runnable refreshed){
        SessionManager session=new SessionManager(a);
        if(!AccessMap.canPrintWarehouseLabels(session.getUserRole(),roles))return;
        android.content.Context app=a.getApplicationContext();
        new Thread(()->{
            AppDatabase db=AppDatabase.getInstance(app);
            WarehouseMoveEntity previous=lastCartonPrint(db.warehouseDao().moves(b.getFarmId()),b.getId());
            JsonObject s;
            try{s=previous==null?snapshot(b,stage):JsonParser.parseString(previous.getReason().substring(CARTONS.length())).getAsJsonObject();}
            catch(Exception e){a.runOnUiThread(()->android.widget.Toast.makeText(a,e.getMessage(),android.widget.Toast.LENGTH_LONG).show());return;}
            final JsonObject saved=s;boolean again=previous!=null;
            a.runOnUiThread(()->{
                if(a.isFinishing()||a.isDestroyed())return;
                JsonArray rows=saved.getAsJsonArray("cartons");StringBuilder all=new StringBuilder();
                for(int i=0;i<rows.size();i++)all.append(cartonHtml(saved,i));
                preview(a,again?"Reprint carton labels":"Print carton labels",rows.size()+" cartons",doc(all.toString()),
                        "Cancel",again?"Reprint "+rows.size()+" labels":"Print "+rows.size()+" labels",()->{
                    long now=System.currentTimeMillis();
                    WarehouseMoveEntity m=new WarehouseMoveEntity(UUID.randomUUID().toString(),b.getFarmId(),b.getId(),null,null,
                        CARTONS+saved,session.getUserName(),stage.getShift(),now,false);
                    new Thread(()->{db.warehouseDao().addMove(m);WarehouseFragment.syncWarehouseMove(b.getFarmId(),m);
                        SyncManager.getInstance(app).triggerAutoSync();a.runOnUiThread(refreshed);}).start();
                });
            });
        }).start();
    }
}
