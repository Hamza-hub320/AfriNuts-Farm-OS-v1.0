package com.afrinuts.farmos.ui.plant;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.print.PrintJob;
import android.print.PrintManager;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.utils.QRCodeGenerator;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.function.Consumer;

/** Phone sheets for physical parts. No action changes stock until its confirmation callback. */
final class WarehouseMultiBinSheets {
    interface SplitConfirm { void accept(List<WarehouseSplitPlanner.Part> parts,String reason); }
    interface LabelPrinted { void accept(WarehousePartEntity part,String snapshot,boolean reprint); }
    private static final int INK=0xff1c1b1a,GREEN=0xff0e6b3c,TINT=0xffe2f0e7,SAND=0xfff6f1e7,MUTED=0xff59544c;
    private final Activity a;
    WarehouseMultiBinSheets(Activity a){this.a=a;}
    private int dp(float n){return Math.round(a.getResources().getDisplayMetrics().density*n);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(a);v.setOrientation(1);return v;}
    private TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));return v;}
    private GradientDrawable round(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    private void add(LinearLayout parent,View child,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);parent.addView(child,p);}
    private TextView box(String s){TextView v=text(s,16,INK,false);v.setPadding(dp(14),dp(12),dp(14),dp(12));v.setBackground(round(SAND,16));return v;}
    private Button pill(String s,boolean green){Button b=new Button(a);b.setText(s);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(green?0xffffffff:INK);b.setBackground(round(green?GREEN:0xfff3ead8,99));b.setStateListAnimator(null);b.setPadding(dp(6),0,dp(6),0);
        b.setSingleLine(true);b.setHorizontallyScrolling(false);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(b,10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);return b;}
    private String kg(double n){return String.format(Locale.US,n==Math.rint(n)?"%,.0f":"%,.2f",n);}
    private String path(WarehouseLocationEntity l){return zone(l.getZone())+" · Bay "+l.getBay()+" · Rack "+l.getRack()+" · Level "+l.getLevel();}
    private String zone(String z){switch(z){case "RCN":return "RCN store";case "STAGING":return "Processing staging";case "FINISHED":return "Finished kernels";case "HELD":return "Held / quarantine";default:return "Dispatch";}}
    private LinearLayout card(LinearLayout body,String heading,String code,String description,String amount,int index,int total){
        LinearLayout c=column();c.setPadding(dp(16),dp(14),dp(16),dp(14));c.setBackground(round(TINT,18));
        TextView h=text(heading+"     ·     "+index+" of "+total,13,GREEN,true);add(c,h,0);
        add(c,text(code,23,INK,true),5);add(c,text(description,14,0xff244331,false),5);
        if(amount!=null)add(c,text(amount,14,INK,true),10);add(body,c,10);return c;
    }
    private void field(LinearLayout body,String label,View v){add(body,text(label,14,MUTED,true),14);add(body,v,5);}
    private String summary(String id,String programme,String grade,int bags,double kg,boolean kernel){
        return id+" · "+programme+" · "+grade+" · "+bags+(kernel?" cartons":" bags")+" · "+kg(kg)+" kg";
    }
    static View capacityBar(Context context,double fraction) {
        return new View(context) {
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                float radius=getHeight()/2f;
                paint.setColor(0xffeee5d5);
                canvas.drawRoundRect(0,0,getWidth(),getHeight(),radius,radius,paint);
                float width=(float)(getWidth()*Math.max(0,Math.min(1,fraction)));
                if(width>0) {
                    paint.setColor(GREEN);
                    canvas.drawRoundRect(0,0,width,getHeight(),radius,radius,paint);
                }
            }
            @Override protected void onMeasure(int width,int height) {
                int h=Math.round(getResources().getDisplayMetrics().density*8);
                setMeasuredDimension(MeasureSpec.getSize(width),resolveSize(h,height));
            }
        };
    }
    void countBags(String subtitle,double weight,int minimum,boolean kernel,int recordedCartons,Consumer<Integer> callback){
        LinearLayout body=column();EditText count=new EditText(a);count.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        if(kernel&&recordedCartons>0){
            count.setText(String.valueOf(recordedCartons));count.setSelection(count.length());
        } else if(!kernel) {
            count.setText(String.valueOf(Math.round(weight/WarehouseSplitPlanner.STANDARD_JUTE_BAG_KG)));
            count.setSelection(count.length());
        }
        count.setHint(kernel?"Counted whole cartons":"Counted whole bags");field(body,"Physical package count",count);
        add(body,text(kernel?"Record the actual carton count for "+kg(weight)+" kg.":
                "Prefilled at "+kg(WarehouseSplitPlanner.STANDARD_JUTE_BAG_KG)+" kg/bag — correct it to the counted bags.",14,MUTED,false),10);
        WarehouseSheet.show(a,"Count packages",subtitle,body,"Cancel","Continue",d->{
            try{int n=Integer.parseInt(count.getText().toString());if(n<minimum)throw new NumberFormatException();callback.accept(n);return true;}
            catch(NumberFormatException e){count.setError("Enter the actual count, at least "+minimum);return false;}
        });
    }
    void split(String subtitle,String id,String programme,String grade,int bags,double weight,
               boolean kernel,List<WarehouseSplitPlanner.Part> proposed,List<List<WarehouseSplitPlanner.Part>> alternatives,SplitConfirm confirm){
        LinearLayout body=column();field(body,"Batch to store — needs "+proposed.size()+" bins",box(summary(id,programme,grade,bags,weight,kernel)));
        add(body,text("Split evenly by whole packages. Each part uses its physical bin capacity. One batch occupies all the bins.",14,MUTED,false),10);
        LinearLayout cards=column();add(body,cards,0);
        Consumer<List<WarehouseSplitPlanner.Part>> draw=parts->{
            cards.removeAllViews();
            for(int i=0;i<parts.size();i++){
                WarehouseSplitPlanner.Part p=parts.get(i);
                LinearLayout c=card(cards,"PROPOSED BIN · LEVEL "+p.bin.getLevel(),p.bin.getCode(),path(p.bin)+" — "+programme+", "+("HELD".equals(p.bin.getZone())?"Held":"Ready")+", empty.",
                        p.bags+(kernel?" cartons · ":" bags · ")+kg(p.kg)+" of "+kg(p.bin.getCapacityKg())+" kg",i+1,parts.size());
                add(c,capacityBar(a,p.kg/p.bin.getCapacityKg()),6);
            }
        };
        draw.accept(proposed);add(body,box(bags+(kernel?" cartons":" bags")+" · parts sum to the batch      "+kg(weight)+" kg"),10);
        List<List<WarehouseSplitPlanner.Part>> options=new ArrayList<>();options.add(proposed);options.addAll(alternatives);
        String[] labels=new String[options.size()];labels[0]="No override — use proposed bins";
        for(int i=1;i<labels.length;i++){StringJoiner j=new StringJoiner(" + ");for(WarehouseSplitPlanner.Part p:options.get(i))j.add(p.bin.getCode());labels[i]=j.toString();}
        Spinner spinner=new Spinner(a);spinner.setAdapter(new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,labels));field(body,"Override bins",spinner);
        EditText reason=new EditText(a);reason.setHint("Why not the proposed bins?");reason.setMinLines(2);reason.setGravity(Gravity.TOP);field(body,"Reason (required if overriding)",reason);
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int pos,long l){draw.accept(options.get(pos));}
        });
        add(body,text("Only eligible empty "+programme+" bins are listed. Each part is confirmed at its bin. The batch remains part-confirmed until all parts are stored.",13,MUTED,false),10);
        WarehouseSupervisorOverride.Gate gate=new WarehouseSupervisorOverride.Gate(a,new com.afrinuts.farmos.utils.SessionManager(a),body);
        WarehouseSheet.show(a,"Split putaway",subtitle,body,"Cancel","Confirm split putaway",d->{
            int pos=spinner.getSelectedItemPosition();String why=reason.getText().toString().trim();
            if(pos>0&&why.isEmpty()){reason.setError("An override reason is required");return false;}
            String audit=gate.apply(pos==0?"Directed bins accepted":why);
            if(audit==null)return false;
            confirm.accept(options.get(Math.max(0,pos)),audit);return true;
        },gate::bind);
    }
    void confirmPart(String subtitle,String summary,WarehousePartEntity part,WarehouseLocationEntity bin,boolean kernel,Consumer<String> confirm){
        LinearLayout body=column();field(body,"Batch to store",box(summary));
        card(body,"PROPOSED BIN",bin.getCode(),path(bin),part.bags+(kernel?" cartons · ":" bags · ")+kg(part.kg)+" of "+kg(bin.getCapacityKg())+" kg",part.partIndex,part.totalParts);
        WarehouseSupervisorOverride.Gate gate=new WarehouseSupervisorOverride.Gate(a,new com.afrinuts.farmos.utils.SessionManager(a),body);
        WarehouseSheet.show(a,"Confirm putaway",subtitle,body,"Cancel","Confirm putaway",d->{
            String audit=gate.apply("Split putaway · "+part.partIndex+" of "+part.totalParts);
            if(audit==null)return false;
            confirm.accept(audit);return true;
        },gate::bind);
    }
    void pick(String subtitle,String summary,String why,boolean kernel,List<WarehousePartEntity> parts,
              Map<String,WarehouseLocationEntity> bins,String destination,Runnable confirm){
        LinearLayout body=column();field(body,"Batch to pick — "+why+" · pick all "+parts.size()+" bins",box(summary));
        boolean[] checked=new boolean[parts.size()];Button[] finalButton={null};
        TextView progress=box("");Runnable update=()->{int count=0;double kg=0;int bags=0;for(int i=0;i<checked.length;i++)if(checked[i]){count++;kg+=parts.get(i).kg;bags+=parts.get(i).bags;}
            progress.setText(count+" of "+parts.size()+" bins confirmed · "+bags+(kernel?" cartons · ":" bags · ")+kg(kg)+" kg");if(finalButton[0]!=null){boolean ready=count==parts.size();finalButton[0].setEnabled(ready);finalButton[0].setAlpha(ready?1f:.45f);}};
        for(int i=0;i<parts.size();i++){
            final int index=i;WarehousePartEntity p=parts.get(i);WarehouseLocationEntity bin=bins.get(p.code);
            if(bin==null)return;
            LinearLayout c=card(body,"PICK FROM BIN · LEVEL "+bin.getLevel(),p.code,path(bin)+" — "+p.bags+(kernel?" cartons · ":" bags · ")+kg(p.kg)+" kg. Check the pallet label reads “"+p.partIndex+" of "+p.totalParts+" — pick all "+p.totalParts+" bins”.",null,p.partIndex,p.totalParts);
            Button b=pill("Confirm picked — "+p.code,false);add(c,b,10);
            b.setOnClickListener(v->{checked[index]=!checked[index];b.setText(checked[index]?"Picked ✓ — "+p.code:"Confirm picked — "+p.code);
                b.setBackground(round(checked[index]?GREEN:0xfff3ead8,99));b.setTextColor(checked[index]?0xffffffff:INK);update.run();});
        }
        add(body,progress,10);field(body,"Deliver to",box(destination));
        add(body,text("Whole batch only. If a pallet is missing or damaged, cancel and escalate. No bin empties until every pallet is confirmed.",14,GREEN,true),12);
        update.run();
        WarehouseSheet.show(a,"Pick all "+parts.size()+" bins",subtitle,body,"Cancel","Confirm pick — all "+parts.size()+" bins",d->{
            for(boolean flag:checked)if(!flag)return false;confirm.run();return true;
        },b->{finalButton[0]=b;b.setEnabled(false);b.setAlpha(.45f);});
    }

    /** Print the permanent rack plates for a newly created module in one print job. */
    void rackPlates(java.util.List<WarehouseLocationEntity> bins,String programme,Runnable printed){
        if(bins.isEmpty())return;
        LinearLayout body=column();
        add(body,text(bins.size()+" rack plates · "+bins.get(0).getCode()+" … "+bins.get(bins.size()-1).getCode(),16,MUTED,false),0);
        add(body,text("Print the generated codes and fix each plate to its rack.",14,MUTED,false),10);
        WarehouseSheet.show(a,"Print rack plates","Warehouse setup · "+programme,body,"Later","Print plates",dialog->{
            PrintManager pm=(PrintManager)a.getSystemService(Context.PRINT_SERVICE);if(pm==null)return false;
            WebView doc=new WebView(a);doc.getSettings().setBlockNetworkLoads(true);
            doc.setWebViewClient(new WebViewClient(){@Override public void onPageFinished(WebView view,String url){
                PrintJob job=pm.print("Warehouse rack plates",view.createPrintDocumentAdapter("Warehouse rack plates"),null);
                android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
                handler.post(new Runnable(){int tries;public void run(){if(job.isCompleted()){printed.run();doc.destroy();}
                    else if(job.isCancelled()||job.isFailed()||++tries>600)doc.destroy();else handler.postDelayed(this,1000);}});
            }});
            StringBuilder html=new StringBuilder("<html><body style='font-family:sans-serif'>");
            for(WarehouseLocationEntity bin:bins)html.append("<section style='page-break-after:always'><h3>RACK PLATE · PERMANENT</h3><h1>")
                    .append(escape(bin.getCode())).append("</h1><p>").append(escape(path(bin)+" · "+programme)).append("</p></section>");
            html.append("</body></html>");doc.loadDataWithBaseURL(null,html.toString(),"text/html","UTF-8",null);return true;
        });
    }
    void rackPlate(WarehouseLocationEntity bin,String programme,Runnable printed){
        LinearLayout body=column();
        LinearLayout plate=column();plate.setPadding(dp(18),dp(18),dp(18),dp(18));plate.setBackground(round(0xff0a5530,18));
        add(plate,text("RACK PLATE · PERMANENT",13,0xffdceee2,true),0);
        add(plate,text(bin.getCode(),26,0xffffffff,true),5);
        add(plate,text(path(bin)+" · "+programme,15,0xffffffff,false),5);add(body,plate,0);
        add(body,text("Fix the plate to the rack. Reprint only when the plate is damaged or lost.",14,MUTED,false),12);
        WarehouseSheet.show(a,"Print rack plate","Location setup · "+bin.getCode(),body,"Cancel","Print rack plate",d->{
            PrintManager pm=(PrintManager)a.getSystemService(Context.PRINT_SERVICE);if(pm==null)return false;
            WebView doc=new WebView(a);doc.getSettings().setBlockNetworkLoads(true);
            doc.setWebViewClient(new WebViewClient(){@Override public void onPageFinished(WebView view,String url){
                PrintJob job=pm.print("Warehouse rack plate",view.createPrintDocumentAdapter("Warehouse rack plate"),null);
                android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
                handler.post(new Runnable(){int tries;public void run(){if(job.isCompleted()){printed.run();doc.destroy();}
                    else if(job.isCancelled()||job.isFailed()||++tries>600)doc.destroy();else handler.postDelayed(this,1000);}});
            }});
            String html="<html><body style='font-family:sans-serif'><h3>RACK PLATE · PERMANENT</h3><h1>"+escape(bin.getCode())+"</h1><p>"+escape(path(bin)+" · "+programme)+"</p></body></html>";
            doc.loadDataWithBaseURL(null,html,"text/html","UTF-8",null);return true;
        });
    }
    private static String escape(String s){return s==null?"—":android.text.TextUtils.htmlEncode(s);}
    private static String amount(double n){return String.format(Locale.US,n==Math.rint(n)?"%,.0f":"%,.2f",n);}
    private String labelHtml(QualityBatchEntity b,WarehousePartEntity p,List<WarehousePartEntity> parts,WarehouseLocationEntity bin,String programme,String grade,String supplier,String failure,String date,boolean packed){
        String qrData="farmos://warehouse/batch/"+b.getId();
        Bitmap qr=QRCodeGenerator.generateQRCode(qrData);String encoded="";
        if(qr!=null){ByteArrayOutputStream out=new ByteArrayOutputStream();qr.compress(Bitmap.CompressFormat.PNG,100,out);encoded=android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP);}
        StringBuilder others=new StringBuilder();for(WarehousePartEntity other:parts)if(!other.code.equals(p.code)){if(others.length()>0)others.append(", ");others.append(other.code);}
        String prog="ORG".equals(programme)?"ORG (in conversion)":programme;
        boolean held="HELD".equals(bin.getZone());
        String unit=packed?"cartons":"bags";
        String style="body{font-family:sans-serif;color:#1c1b1a;margin:0}"
                +"section{padding:18px;border-radius:16px;margin:0 0 12px;box-sizing:border-box}"
                +".rack{background:#0a5530;color:white}.label{border:2px solid #1c1b1a}"
                +"small{font-weight:700;color:inherit;overflow-wrap:anywhere}"
                +"h1{font-size:30px;margin:8px 0}h2{font-size:26px;margin:8px 0;overflow-wrap:anywhere}"
                +"p{margin:8px 0}.rows{width:100%;border-collapse:collapse;margin:12px 0}"
                +".rows td{vertical-align:top;padding:5px 0;font-size:15px;overflow-wrap:anywhere}"
                +".rows td:first-child{width:42%;color:#59544c}.rows td:last-child{text-align:right;font-weight:700}"
                +".band{background:"+(held?"#b3402a":"#0e6b3c")+";color:white;padding:12px;border-radius:10px;text-align:center;font-weight:bold}"
                +".foot{width:100%;border-collapse:collapse;margin-top:14px}.foot td{vertical-align:bottom}"
                +".qr{text-align:center;width:110px;font-size:12px;font-weight:700;color:#59544c}"
                +"img{width:86px;height:86px;image-rendering:pixelated}"
                +"@media print{section{border-radius:0;break-inside:avoid}.rack{display:none}.label{break-after:page;border:0;padding:5mm;min-height:130mm}body{margin:0}}";
        return "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>"+style+"</style></head><body>"
                +"<section class='rack'><small>RACK PLATE · PERMANENT · FIXED TO THE RACK</small><h1>"+escape(p.code)+"</h1><p>"+escape(path(bin)+" · "+prog)+"</p></section>"
                +"<section class='label' style='"+(held?"border-color:#b3402a":"")+"'><small>BATCH LABEL · TEMPORARY · ON THE PALLET</small>"
                +"<h2>"+escape(shortId(b.getBatchNumber()))+"</h2><small>"+escape(b.getBatchNumber())+"</small><hr>"
                +"<table class='rows'>"
                +row("Supplier",supplier)+row("Programme · grade",held?"HELD — FAIL":prog+" · "+grade)
                +row("In this bin",p.bags+" "+unit+" · "+amount(p.kg)+" kg")
                +row("Batch total",parts.stream().mapToInt(x->x.bags).sum()+" "+unit+" · "+amount(parts.stream().mapToDouble(x->x.kg).sum())+" kg")
                +row("Putaway",date+" · "+p.shift)+"</table>"
                +(held?"<p class='band'>HELD — FAIL · "+escape(failure)+"</p>":"")
                +(p.totalParts>1?"<p class='band'>"+p.partIndex+" of "+p.totalParts+" — pick all "+p.totalParts+" bins<br>Other bin: "+escape(others.toString())+"</p>":"")
                +"<table class='foot'><tr><td>Belongs in bin<br><h2>"+escape(p.code)+"</h2></td>"
                +"<td class='qr'><img src='data:image/png;base64,"+encoded+"'><br>Internal record<br>login required</td></tr></table></section></body></html>";
    }
    private static String row(String label,String value){return "<tr><td>"+escape(label)+"</td><td>"+escape(value)+"</td></tr>";}
    private static String shortId(String id){if(id==null)return "—";return id.length()>24?"LOT-"+id.substring(id.length()-6):id;}
    void labels(String subtitle,QualityBatchEntity batch,List<WarehousePartEntity> parts,Map<String,WarehouseLocationEntity> bins,
                String programme,String grade,String supplier,String failure,boolean packed,boolean reprint,String focus,LabelPrinted printed){
        if(parts.isEmpty())return;
        LinearLayout body=column(),switcher=new LinearLayout(a);
        switcher.setPadding(dp(4),dp(4),dp(4),dp(4));switcher.setBackground(round(0xffeeeeee,99));
        if(parts.size()>1){
            HorizontalScrollView tabs=new HorizontalScrollView(a);tabs.setHorizontalScrollBarEnabled(true);tabs.setScrollbarFadingEnabled(false);
            tabs.addView(switcher,new FrameLayout.LayoutParams(-2,-2));add(body,tabs,0);
        }
        WebView web=new WebView(a);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
        web.getSettings().setBlockNetworkLoads(true);web.setMinimumHeight(dp(470));
        web.setWebViewClient(new WebViewClient(){@Override public void onPageFinished(WebView view,String url){
            view.postDelayed(()->{int height=Math.round(view.getContentHeight()*view.getScale());
                if(height>0){android.view.ViewGroup.LayoutParams lp=view.getLayoutParams();lp.height=Math.max(dp(470),height+dp(4));view.setLayoutParams(lp);}
            },300);
        }});add(body,web,10);
        add(body,text("The rack plate stays on the rack. The batch label goes on the pallet and is removed when the bin empties. Reprints use the saved label contents.",13,MUTED,false),10);
        final int[] selected={0};final String[] html=new String[parts.size()];
        final boolean[] identicalReprint=new boolean[parts.size()];
        if(focus!=null)for(int i=0;i<parts.size();i++)if(focus.equals(parts.get(i).code))selected[0]=i;
        for(int i=0;i<parts.size();i++){
            WarehousePartEntity p=parts.get(i);WarehouseLocationEntity bin=bins.get(p.code);if(bin==null)return;
            String date=new java.text.SimpleDateFormat("d MMM yyyy",Locale.getDefault()).format(new Date(p.confirmedAt>0?p.confirmedAt:System.currentTimeMillis()));
            identicalReprint[i]=reprint&&p.labelSnapshot!=null&&!(packed&&p.labelSnapshot.contains(" bags"));
            html[i]=identicalReprint[i]?p.labelSnapshot:labelHtml(batch,p,parts,bin,programme,grade,supplier,failure,date,packed);
        }
        Runnable redraw=()->{web.loadDataWithBaseURL(null,html[selected[0]],"text/html","UTF-8",null);
            for(int i=0;i<switcher.getChildCount();i++){TextView v=(TextView)switcher.getChildAt(i);
                boolean active=i==selected[0];v.setBackground(round(active?0xffffffff:0xffeeeeee,99));
                v.setTextColor(active?GREEN:MUTED);v.setElevation(active?dp(2):0);}};
        if(parts.size()>1)for(int i=0;i<parts.size();i++){final int ix=i;TextView b=text(parts.get(i).partIndex+" of "+parts.size()+" · "+parts.get(i).code,13,MUTED,true);
            b.setGravity(Gravity.CENTER);b.setPadding(dp(4),0,dp(4),0);
            b.setMinWidth(dp(150));switcher.addView(b,new LinearLayout.LayoutParams(-2,dp(52)));b.setEnabled(parts.get(ix).confirmed);b.setOnClickListener(v->{selected[0]=ix;redraw.run();});}
        redraw.run();
        int printCount=focus==null?(int)parts.stream().filter(p->p.confirmed).count():1;
        WarehouseSheet.showScrollableActions(a,"Print labels",subtitle+" · "+printCount+" batch label"+(printCount==1?"":"s"),body,"Cancel","Print "+printCount+" batch label"+(printCount==1?"":"s"),d->{
            PrintManager pm=(PrintManager)a.getSystemService(Context.PRINT_SERVICE);if(pm==null)return false;
            // A separate document contains every part, regardless of the active preview tab.
            StringBuilder document=new StringBuilder("<html><body>");
            for(int i=0;i<html.length;i++){if((focus!=null&&i!=selected[0])||!parts.get(i).confirmed)continue;String h=html[i];int start=h.indexOf("<body>")+6,end=h.indexOf("</body>");document.append(h,start,end).append("<div style='page-break-after:always'></div>");}
            WebView doc=new WebView(a);doc.getSettings().setBlockNetworkLoads(true);
            doc.setWebViewClient(new WebViewClient(){@Override public void onPageFinished(WebView view,String url){
                PrintJob job=pm.print("Warehouse batch labels",view.createPrintDocumentAdapter("Warehouse batch labels"),null);
                android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
                handler.post(new Runnable(){int tries;public void run(){if(job.isCompleted()){for(int i=0;i<parts.size();i++)if(parts.get(i).confirmed&&(focus==null||i==selected[0]))printed.accept(parts.get(i),html[i],identicalReprint[i]);doc.destroy();}
                    else if(job.isCancelled()||job.isFailed()||++tries>600){doc.destroy();}else handler.postDelayed(this,1000);}});
            }});
            // Preserve the preview styles in the printed document.
            String style=html[0].substring(html[0].indexOf("<style>"),html[0].indexOf("</style>")+8);
            doc.loadDataWithBaseURL(null,document.toString().replace("<html><body>","<html><head>"+style+"</head><body>")+"</body></html>","text/html","UTF-8",null);
            return true;
        });
    }
}
