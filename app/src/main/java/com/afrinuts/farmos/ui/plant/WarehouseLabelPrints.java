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
    private static final String STYLE="<style>body{font-family:sans-serif;color:#1c1b1a;margin:0}"
        +"section{box-sizing:border-box;padding:16px;border:2px solid #1c1b1a;border-radius:14px;margin:0 0 12px;break-inside:avoid}"
        +"h1{font-size:30px;margin:8px 0}small{font-size:12px;overflow-wrap:anywhere}p{margin:8px 0}"
        +"table{width:100%;border-collapse:collapse}td{padding:5px 0;vertical-align:top}td:last-child{text-align:right;font-weight:bold}"
        +".green{background:#0a5530;color:white;border:0;border-radius:18px;padding:20px}"
        +".green small{color:#dcece2;font-weight:bold;letter-spacing:.04em}"
        +".bay-sign{text-align:center;padding:20px}.bay-sign h1{font-size:36px;margin:10px 0}"
        +".bay-sign p{font-size:18px;font-weight:bold;letter-spacing:.05em}"
        +".rack-card{display:flex;flex-direction:column;min-height:250px}"
        +".rack-card h1{font-size:36px;overflow-wrap:anywhere}.rack-card p{font-size:17px;margin:4px 0}"
        +".rack-footer{display:flex;align-items:flex-end;justify-content:space-between;gap:10px;margin-top:22px;color:white;font-size:16px}"
        +".rack-footer strong{display:block}.qr-tile{display:flex;flex-direction:column;align-items:center;flex-shrink:0;background:white;color:#59544c;border-radius:14px;padding:8px;text-align:center;font-size:11px;font-weight:bold;line-height:1.2}.qr-tile .qr{width:100px;height:100px;display:block}.qr-caption{margin-top:4px}"
        +".carton-footer{display:flex;align-items:flex-end;justify-content:space-between;gap:8px;margin-top:14px}"
        +".carton-footer .caption{font-size:14px;font-weight:normal}.carton-footer .caption strong{display:block;font-weight:bold}"
        +".carton-footer .carton-qr{width:100px;height:100px;flex-shrink:0;image-rendering:pixelated}"
        +".band{background:#0e6b3c;color:white;padding:10px;border-radius:8px;text-align:center;font-weight:bold}"
        +".qr{width:86px;height:86px;image-rendering:pixelated}"
        +"@media print{section{break-after:auto;page-break-after:auto;margin:0}.green{width:100%;min-height:240mm;padding:12mm}.green h1{font-size:44pt}.green p{font-size:20pt}.green small{font-size:12pt}.rack-card{display:block;position:relative}.rack-footer{position:absolute;bottom:12mm;left:12mm;right:12mm;font-size:18pt}.qr-tile .qr{width:38mm;height:38mm}.qr-caption{font-size:10pt}.bay-sign{padding-top:75mm}.green+.green{break-before:page;page-break-before:always}body{-webkit-print-color-adjust:exact;print-color-adjust:exact}}"
        +"</style>";
    private WarehouseLabelPrints() {}
    private static String esc(String s){return android.text.TextUtils.htmlEncode(s==null?"—":s);}
    private static String qr(String value){
        return qr(value,2);
    }
    private static String qr(String value,int margin){
        Bitmap b=QRCodeGenerator.generateQRCode(value,margin);
        if(b==null)return "";
        ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.PNG,100,out);
        return "<img class='qr' src='data:image/png;base64,"+android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP)+"'>";
    }
    private static String row(String k,String v){return "<tr><td>"+esc(k)+"</td><td>"+esc(v)+"</td></tr>";}
    private static String date(long t){return new SimpleDateFormat("d MMM yyyy",Locale.getDefault()).format(new Date(t));}
    private static String programme(String id){String[] p=id==null?new String[0]:id.split("-");return p.length==5?p[2]:"";}
    private static String doc(String body){return "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"+STYLE
            +"<style>@media print{.carton-page{width:100%;height:125mm;padding:5mm;border:0}.carton-page+.carton-page{break-before:page;page-break-before:always}.carton-page h1{font-size:24pt}}</style>"
            +"</head><body>"+body+"</body></html>";}
    private static String zoneName(String zone){
        if(zone==null)return "";
        switch(zone.toUpperCase(Locale.ROOT)){
            case "RCN": return "RCN store";
            case "STAGING": case "STG": return "Processing staging";
            case "FINISHED": case "FIN": return "Finished kernels";
            case "HELD": return "Held / quarantine";
            case "DISPATCH": case "DSP": return "Dispatch";
            default: return zone;
        }
    }
    private static String bayCode(WarehouseLocationEntity l){
        String code=l.getCode();
        int last=code.lastIndexOf('-'), previous=last>0?code.lastIndexOf('-',last-1):-1;
        return previous>0?code.substring(0,previous):code;
    }
    private static boolean mixed(String prog){
        return !"ORG".equalsIgnoreCase(prog)&&!"CONV".equalsIgnoreCase(prog);
    }
    private static String rack(WarehouseLocationEntity l,String prog){
        String programme=mixed(prog)?"Mixed programme":LotDisplay.programmeText(prog);
        return "<section class='green rack-card'><small>RACK PLATE · PERMANENT · FIXED TO THE RACK</small><h1>"
                +esc(l.getCode())+"</h1><p>"+esc(zoneName(l.getZone())+" · Bay "+l.getBay()+" · Rack "+l.getRack()+" · Level "+l.getLevel())
                +"</p><p>"+esc(programme)+"</p><div class='rack-footer'><div>AfriNuts NDC<strong>One batch per bin</strong></div>"
                +"<span class='qr-tile'>"+qr("farmos://warehouse/bin/"+l.getCode(),4)+"<span class='qr-caption'>Internal record<br>login required</span></span></div></section>";
    }
    private static String sign(WarehouseLocationEntity l,String prog){
        String p=mixed(prog)?"MIXED":LotDisplay.programmeText(prog);
        return "<section class='green bay-sign'><small>BAY SIGN · PERMANENT · OVER THE AISLE</small><h1>BAY "
                +esc(bayCode(l))+"</h1><p>"+esc(zoneName(l.getZone()).toUpperCase(Locale.ROOT)+" · "+p)+"</p></section>";
    }
    static void rackPreview(Activity a,List<WarehouseLocationEntity> bins,String prog,boolean bay,Runnable printed){
        if(bins.isEmpty())return;
        StringBuilder html=new StringBuilder();
        if(bay)html.append(sign(bins.get(0),prog));
        for(WarehouseLocationEntity l:bins)html.append(rack(l,prog));
        preview(a,"Print rack plates",bay?"Bay sign + "+bins.size()+" bins":"Location setup · "+bins.get(0).getCode(),
                doc(html.toString()),"Later",bay?"Print sign & plates":"Print rack plate",printed);
    }
    static void singleRack(Activity a,WarehouseLocationEntity bin,String prog,Runnable printed){
        preview(a,"Print rack plate",bin.getCode(),doc(rack(bin,prog)),"Cancel","Print rack plate",printed);
    }
    static void singleSign(Activity a,WarehouseLocationEntity bin,String prog,Runnable printed){
        preview(a,"Print bay sign",bayCode(bin),doc(sign(bin,prog)),"Cancel","Print bay sign",printed);
    }
    static android.print.PrintAttributes thermalAttributes(){
        return new android.print.PrintAttributes.Builder().setMediaSize(
            new android.print.PrintAttributes.MediaSize("THERMAL_100_150","100 × 150 mm",3937,5906)).build();
    }
    static android.app.Dialog chooseFormat(Activity a,java.util.function.Consumer<Boolean> selected){
        LinearLayout options=new LinearLayout(a);options.setOrientation(LinearLayout.VERTICAL);
        float density=a.getResources().getDisplayMetrics().density;
        int pad=Math.round(16*density),gap=Math.round(10*density);
        LinearLayout[] rows=new LinearLayout[2];
        final int[] choice={0};
        String[] names={"A4","Thermal · 100 × 150 mm"};
        String[] details={"4 labels per page · 2 × 2 cut grid","1 label per page"};
        Runnable refresh=()->{
            for(int i=0;i<rows.length;i++){
                if(rows[i]==null)continue;
                android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(16*density);
                bg.setColor(i==choice[0]?0xffe3f0e7:0xfff5f0e6);
                bg.setStroke(Math.max(1,Math.round(density)),i==choice[0]?0xff0e6b3c:0xffe5dccb);
                rows[i].setBackground(bg);rows[i].setSelected(i==choice[0]);
            }
        };
        for(int i=0;i<2;i++){
            final int index=i;
            LinearLayout row=new LinearLayout(a);rows[i]=row;row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(pad,pad,pad,pad);
            TextView name=new TextView(a);name.setText(names[i]);name.setTextSize(17);
            name.setTextColor(0xff0a5530);name.setTypeface(com.afrinuts.farmos.ui.farm.FarmDialogStyle.bold(a));
            TextView detail=new TextView(a);detail.setText(details[i]);detail.setTextSize(14);detail.setTextColor(0xff59544c);
            row.addView(name);row.addView(detail);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);if(i>0)lp.topMargin=gap;
            options.addView(row,lp);row.setFocusable(true);row.setContentDescription(names[i]+" · "+details[i]);row.setOnClickListener(v->{choice[0]=index;refresh.run();});
        }
        refresh.run();
        return WarehouseSheet.show(a,"Print format","Choose paper size",options,"Cancel","Print",d->{
            selected.accept(choice[0]==1);return true;
        });
    }
    static void chooseLabelFormat(Activity a,String title,List<String> documents,Runnable printed){
        chooseFormat(a,thermal->{
            String layout=LabelPrintLayout.build(documents,thermal);
            printDocument(a,title,layout,thermal?thermalAttributes():
                new android.print.PrintAttributes.Builder().setMediaSize(android.print.PrintAttributes.MediaSize.ISO_A4).build(),printed);
        });
    }
    static void printCartons(Activity a,String title,JsonObject snapshot,boolean thermal,Runnable printed){
        PrintManager pm=(PrintManager)a.getSystemService(Context.PRINT_SERVICE);
        if(pm==null)return;
        android.print.PrintAttributes attrs=thermal?thermalAttributes():
            new android.print.PrintAttributes.Builder().setMediaSize(android.print.PrintAttributes.MediaSize.ISO_A4).build();
        PrintJob job=pm.print(title,new CartonPdfPrinter(snapshot,thermal),attrs);
        android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        handler.post(new Runnable(){int tries;public void run(){
            if(job.isCompleted())printed.run();
            else if(!job.isCancelled()&&!job.isFailed()&&++tries<=600)handler.postDelayed(this,1000);
        }});
    }
    static void printDocument(Activity a,String title,String html,android.print.PrintAttributes attributes,Runnable printed){
        PrintManager pm=(PrintManager)a.getSystemService(Context.PRINT_SERVICE);
        if(pm==null)return;
        WebView output=new WebView(a);
        output.getSettings().setBlockNetworkLoads(true);
        output.setWebViewClient(new WebViewClient(){@Override public void onPageFinished(WebView view,String url){
            PrintJob job=pm.print(title,view.createPrintDocumentAdapter(title),attributes);
            android.os.Handler h=new android.os.Handler(android.os.Looper.getMainLooper());
            h.post(new Runnable(){int tries;public void run(){
                if(job.isCompleted()){printed.run();output.destroy();}
                else if(job.isCancelled()||job.isFailed()||++tries>600)output.destroy();
                else h.postDelayed(this,1000);
            }});
        }});
        output.loadDataWithBaseURL(null,html,"text/html","UTF-8",null);
    }
    static void preview(Activity a,String title,String subtitle,String html,String cancel,String action,Runnable printed){
        preview(a,title,subtitle,html,cancel,action,printed,null);
    }
    private static void preview(Activity a,String title,String subtitle,String html,String cancel,String action,Runnable printed,JsonObject cartonSnapshot){
        LinearLayout body=new LinearLayout(a);body.setOrientation(1);
        boolean cartonPreview=title.toLowerCase(Locale.ROOT).contains("carton");
        WebView web=new WebView(a);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
        web.getSettings().setBlockNetworkLoads(true);
        int density=(int)(a.getResources().getDisplayMetrics().density*420);
        body.addView(web,new LinearLayout.LayoutParams(-1,density));
        if(cartonPreview){
            // Let the sheet scroll the entire set so the actions follow the final carton.
            web.setVerticalScrollBarEnabled(false);
            web.setHorizontalScrollBarEnabled(false);
            web.setOnTouchListener((v,event)->true);
            web.setWebViewClient(new WebViewClient(){@Override public void onPageFinished(WebView view,String url){
                view.postDelayed(()->{
                    if(view.getParent()==null)return;
                    int height=(int)Math.ceil(view.getContentHeight()*view.getScale());
                    if(height>0){ViewGroup.LayoutParams lp=view.getLayoutParams();lp.height=height+4;view.setLayoutParams(lp);}
                },200);
            }});
        }
        web.loadDataWithBaseURL(null,html,"text/html","UTF-8",null);
        WarehouseSheet.showScrollableActions(a,title,subtitle,body,cancel,action,d->{
            if(cartonSnapshot!=null){
                chooseFormat(a,thermal->printCartons(a,title,cartonSnapshot,thermal,printed));
                return true;
            }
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
        LinkedHashMap<String,Integer> gradeCounts=new LinkedHashMap<>();
        for(String g:new String[]{"W180","W240","W320","W450","Broken","Splits"}){
            JsonElement v=data.get(g+" (cartons)");
            if(v!=null&&!v.isJsonNull()&&!v.getAsString().trim().isEmpty()){
                try{gradeCounts.put(g,v.getAsBigDecimal().intValueExact());}
                catch(Exception e){throw new IllegalArgumentException("Recorded grade carton counts must be whole numbers.");}
            }
        }
        List<CartonLabels.Carton> plan=CartonLabels.allocateByGrade(stage.getOutputWeightKg(),count,gradeCounts);
        JsonObject s=new JsonObject();s.addProperty("batchNumber",b.getBatchNumber());s.addProperty("batchId",b.getId());
        s.addProperty("programme",WarehouseProgramme.of(b));s.addProperty("date",stage.getDate());
        s.addProperty("totalKg",stage.getOutputWeightKg());JsonArray rows=new JsonArray();
        for(CartonLabels.Carton c:plan){JsonObject o=new JsonObject();o.addProperty("number",c.number);o.addProperty("grade",c.grade);o.addProperty("kg",c.kg.toPlainString());rows.add(o);}
        s.add("cartons",rows);return s;
    }
    private static String cartonHtml(JsonObject s,int index){
        JsonArray rows=s.getAsJsonArray("cartons");JsonObject c=rows.get(index).getAsJsonObject();
        String full=s.get("batchNumber").getAsString(),prog=s.get("programme").getAsString();
        return "<section class='carton-page'><small>CARTON LABEL · KERNELS</small><h1>"+esc(LotDisplay.shortId(full,prog))
            +"</h1><small>"+esc(full)+"</small><hr><table>"+row("Grade",c.get("grade").getAsString())
            +row("Programme",LotDisplay.programmeText(prog))+row("Net weight",c.get("kg").getAsString()+" kg")
            +row("Packed",date(s.get("date").getAsLong()))+"</table><p class='band'>Carton "+(index+1)+" of "+rows.size()
            +"</p><div class='carton-footer'><div class='caption'>AfriNuts Export SARL<strong>Internal QR — login required</strong></div>"
            +qr("farmos://warehouse/batch/"+s.get("batchId").getAsLong(),4).replace("class='qr'","class='carton-qr'")+"</div></section>";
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
                },saved);
            });
        }).start();
    }
}
