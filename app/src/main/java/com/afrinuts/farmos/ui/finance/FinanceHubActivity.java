package com.afrinuts.farmos.ui.finance;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.BaseHubActivity;
import com.afrinuts.farmos.ui.auth.LoginActivity;
import com.afrinuts.farmos.ui.settings.SettingsActivity;
import com.afrinuts.farmos.ui.users.UsersListActivity;
import com.afrinuts.farmos.ui.farm.FarmDialogStyle;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.utils.*;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.*;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;

public class FinanceHubActivity extends BaseHubActivity {
    public static final String EXTRA_FINANCE_SALE_ID="finance_sale_id";
    public static final String EXTRA_OPEN_RECORD_TYPE="finance_open_record_type", EXTRA_OPEN_RECORD_ID="finance_open_record_id";
    private static final int INK=0xff1c1b1a, MUTED=0xff59544c, GREEN=0xff0e6b3c, SAND=0xffefe8d8,
        AMBER=0xfff2e6c9, RED=0xfff5dfd9, WHITE=0xffffffff;
    private final PortalApiClient api=new PortalApiClient();
    private JsonObject data=new JsonObject();
    private LinearLayout content;
    private TabLayout tabs;
    private FloatingActionButton fab;
    private String capacity="";
    private String[] keys;
    private String filter="All";
    private long farm=1;
    private boolean loaded=false, offline=false, openedFromLink=false;
    private Dialog detailDialog;
    private JsonObject selected;
    private FrameLayout detailPane;
    private java.io.File pendingEvidence;
    private String pendingEvidenceName;
    private TextView evidencePicker;
    private void evidenceField(LinearLayout form) {
        pendingEvidence=null; pendingEvidenceName=null;
        evidencePicker=label("Attach PDF or photo (optional)",15,GREEN,true);
        evidencePicker.setPadding(dp(12),dp(12),dp(12),dp(12));
        evidencePicker.setBackground(bg(SAND,14));
        field(form,"Attachment",evidencePicker);
        evidencePicker.setOnClickListener(v->{
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            pick.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","image/*"});
            startActivityForResult(pick,4721);
        });
    }
    @Override protected void onActivityResult(int request,int result,Intent intent) {
        super.onActivityResult(request,result,intent);
        if(request!=4721 || result!=RESULT_OK || intent==null || intent.getData()==null)return;
        android.net.Uri uri=intent.getData();
        TextView target=evidencePicker;
        new Thread(()->{
            try {
                String name="Bank advice";
                try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)) {
                    if(c!=null && c.moveToFirst())name=c.getString(0);
                }
                java.io.File dir=new java.io.File(getFilesDir(),"finance-evidence");dir.mkdirs();
                java.io.File file=new java.io.File(dir,UUID.randomUUID().toString());
                try(java.io.InputStream in=getContentResolver().openInputStream(uri);
                    java.io.OutputStream out=new java.io.FileOutputStream(file)) {
                    if(in==null)throw new java.io.IOException("Unable to read attachment");
                    byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                }
                String display=name;
                runOnUiThread(()->{pendingEvidence=file;pendingEvidenceName=display;if(target!=null)target.setText(display);});
            } catch(Exception e) {runOnUiThread(()->Toast.makeText(this,"Could not attach file",Toast.LENGTH_LONG).show());}
        }).start();
    }
    private void addEvidence(JsonObject fields) {
        if(pendingEvidence!=null) {
            fields.addProperty("attachmentLocalPath",pendingEvidence.getAbsolutePath());
            fields.addProperty("attachmentId",pendingEvidence.getName());
            fields.addProperty("attachmentName",pendingEvidenceName);
        }
    }
    private void openEvidence(JsonObject record) {
        String local=FinanceState.str(record,"attachmentLocalPath"), id=FinanceState.str(record,"attachmentId");
        new Thread(()->{
            try {
                java.io.File file=local.isEmpty()?new java.io.File(getCacheDir(),"finance-"+id):new java.io.File(local);
                if(!file.exists()) {
                    if(id.isEmpty())throw new java.io.IOException("Attachment missing");
                    com.google.android.gms.tasks.Tasks.await(com.google.firebase.storage.FirebaseStorage.getInstance().getReference()
                        .child("farms/"+farm+"/documents/finance/"+id).getFile(file),60,java.util.concurrent.TimeUnit.SECONDS);
                }
                android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",file);
                String name=FinanceState.str(record,"attachmentName");
                String mime=name.toLowerCase(Locale.ROOT).endsWith(".pdf")?"application/pdf":"image/*";
                runOnUiThread(()->{try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(Exception e){Toast.makeText(this,"No viewer available",Toast.LENGTH_LONG).show();}});
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Could not open attachment",Toast.LENGTH_LONG).show());}
        }).start();
    }
    @Override protected int getLayoutResourceId(){return R.layout.activity_finance_hub;}
    @Override protected int getCurrentNavItem(){return 2;}
    @Override protected boolean checkRoleAccess(){
        return AccessMap.canOpenScreen("FinanceHubActivity",sessionManager.getUserRole(),sessionManager.getBusinessRoles());
    }
    @Override protected String getAccessDeniedMessage(){return AccessMap.hubDeniedMessage(2);}
    @Override protected void onHubCreate(Bundle state) {
        capacity=AccessMap.financeCapacity(sessionManager.getUserRole(),sessionManager.getBusinessRoles());
        keys=AccessMap.hubTabs(2,sessionManager.getUserRole(),sessionManager.getBusinessRoles());
        if(keys.length==0){finish();return;}
        TextView date=findViewById(R.id.financeDateText);
        if(date!=null)date.setText(new SimpleDateFormat("EEE, MMM d",Locale.getDefault()).format(new Date()));
        wireNotificationBell(R.id.financeNotificationButton);
        View profile=findViewById(R.id.financeProfileButton);
        if(profile instanceof TextView)((TextView)profile).setText(new com.afrinuts.farmos.data.local.entity.UserEntity(sessionManager.getUserName(),null,null,null,null).getInitials());
        if(profile!=null)profile.setOnClickListener(v->showAccountMenu(profile));
        tabs=findViewById(R.id.tabLayout); fab=findViewById(R.id.fabAdd);
        detailPane=findViewById(R.id.detailContainer);
        View pager=findViewById(R.id.viewPager);
        ViewGroup parent=(ViewGroup)pager.getParent();
        int index=parent.indexOfChild(pager);
        ViewGroup.LayoutParams params=pager.getLayoutParams();
        parent.removeView(pager);
        ScrollView scroll=new ScrollView(this);
        content=column(); content.setPadding(0,dp(12),0,dp(84));
        scroll.addView(content); parent.addView(scroll,index,params);
        for(String key:keys)tabs.addTab(tabs.newTab().setText(key.equals("SALE_PAYMENTS")?"Sale payments":key.equals("FINANCE_AUDIT")?"Audit":"Overview"));
        if(keys.length==1)tabs.setVisibility(View.GONE);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener(){
            public void onTabSelected(TabLayout.Tab t){render();}
            public void onTabUnselected(TabLayout.Tab t){}
            public void onTabReselected(TabLayout.Tab t){render();}
        });
        fab.setOnClickListener(v->receiptDialog(null));
        load();
    }
    private boolean chief(){return capacity.equals("CEO")||capacity.equals("CFO");}
    private void load() {
        String uid=sessionManager.getUserUid();
        new Thread(()->{
            try {
                com.afrinuts.farmos.data.local.entity.UserEntity u=AppDatabase.getInstance(this).userDao().getUserByUid(uid);
                if(u!=null && u.getFarmId()>0)farm=u.getFarmId();
                FinanceStore store=new FinanceStore(this,farm);
                JsonObject cached=store.cached();
                JsonObject local=store.withLocal(cached);
                runOnUiThread(()->{if(!isFinishing()){data=local;render();}});
                api.financeSales(new PortalApiClient.FinanceCallback(){
                    public void onSuccess(JsonObject response){
                        new Thread(()->{
                            store.cache(response);
                            JsonObject merged=store.withLocal(response.deepCopy());
                            runOnUiThread(()->{if(!isFinishing()){data=merged;loaded=true;offline=false;render();}});
                        }).start();
                    }
                    public void onError(String message){
                        runOnUiThread(()->{if(!isFinishing()){loaded=true;offline=true;render();}});
                    }
                });
            }catch(Exception e){runOnUiThread(()->{loaded=true;offline=true;render();});}
        }).start();
    }
    private void render(){
        if(content==null||tabs==null||keys==null)return;
        content.removeAllViews();
        int pos=Math.max(0,tabs.getSelectedTabPosition());
        String key=keys[Math.min(pos,keys.length-1)];
        boolean add=(key.equals("OVERVIEW")||key.equals("SALE_PAYMENTS"))&&chief();
        fab.setVisibility(add?View.VISIBLE:View.GONE);
        fab.setContentDescription("Record receipt");
        if(offline)content.addView(label("Offline · showing saved sales",14,MUTED,true));
        if(!loaded&&!data.has("sales")){
            content.addView(label("Loading finance…",15,MUTED,false));
            if(!key.equals("OVERVIEW"))return;
        }
        if(key.equals("OVERVIEW"))overview();
        else if(key.equals("SALE_PAYMENTS"))salesList();
        else auditList(null,content);
        String link=getIntent().getStringExtra(EXTRA_FINANCE_SALE_ID);
        if(loaded && !openedFromLink && link!=null && !link.isEmpty()) {
            openedFromLink=true;
            for(JsonObject sale:sales()) if(link.equals(FinanceState.str(sale,"offerId"))) {
                content.post(()->detail(sale)); break;
            }
        }
    }
    private List<JsonObject> sales(){
        List<JsonObject> list=new ArrayList<>();
        for(JsonElement e:FinanceDisplay.array(data,"sales")) if(e.isJsonObject()) list.add(e.getAsJsonObject());
        return list;
    }
    private void overview(){
        long outstanding=0, upfront=0, overdue=0, month=0, oldest=0; int invoices=0, pending=0, late=0;
        List<JsonObject> attention=new ArrayList<>();
        String current=LocalDate.now().toString().substring(0,7);
        for(JsonObject s:sales()){
            if(FinanceDisplay.flag(s,"isSimulation"))continue;
            long due=FinanceDisplay.number(s,"outstanding"), expected=FinanceDisplay.number(s,"expectedUpfront"), paid=FinanceDisplay.number(s,"received");
            if(!FinanceState.str(s,"invoiceNumber").isEmpty()){outstanding+=due;if(due>0)invoices++;}
            long shortfall=Math.max(0,expected-paid);
            if(shortfall>0 && FinanceDisplay.flag(s,"approved") && FinanceDisplay.number(s,"dispatchedAt")==0){upfront+=shortfall;pending++;attention.add(s);}
            long days=FinanceDisplay.overdueDays(s);
            if(days>0){overdue+=due;late++;oldest=Math.max(oldest,days);if(shortfall==0)attention.add(s);}
            Set<String> reversed=new HashSet<>();
            for(JsonElement e:FinanceDisplay.array(s,"events")) if("RECEIPT_REVERSAL".equals(FinanceState.str(e.getAsJsonObject(),"kind")))reversed.add(FinanceState.str(e.getAsJsonObject(),"reversesId"));
            for(JsonElement e:FinanceDisplay.array(s,"events")){
                JsonObject r=e.getAsJsonObject();
                if("RECEIPT".equals(FinanceState.str(r,"kind"))&&!reversed.contains(FinanceState.str(r,"id"))&&FinanceState.str(r,"valueDate").startsWith(current))
                    month+=FinanceDisplay.number(r,"amountFcfa");
            }
        }
        String monthName=LocalDate.now().getMonth().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH);
        metricPair("Receivables outstanding",outstanding,
            invoices==0?"no invoiced sales unpaid":invoices+" invoiced "+plural(invoices,"sale","sales")+" unpaid",GREEN,
            "Received this month",month,month==0?"no receipts yet in "+monthName:"by bank value date",WHITE);
        metricPair("Upfront pending",upfront,
            pending==0?"no dispatch held":pending+" "+plural(pending,"sale","sales")+" · dispatch held until recorded received",AMBER,
            "Overdue",overdue,late==0?"nothing overdue":late+" "+plural(late,"balance","balances")+" · oldest "+oldest+" "+plural(oldest,"day","days")+" past due",RED);
        LinearLayout headingRow=row();
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        headingRow.setPadding(0,dp(8),0,dp(4));
        headingRow.addView(label("Needs attention",20,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        headingRow.addView(label(String.valueOf(attention.size()),15,MUTED,true));
        content.addView(headingRow);
        attention.sort((a,b)->{
            boolean ap=!FinanceDisplay.flag(a,"upfrontReceived"),bp=!FinanceDisplay.flag(b,"upfrontReceived");
            if(ap!=bp)return ap?-1:1;
            return Long.compare(FinanceDisplay.overdueDays(b),FinanceDisplay.overdueDays(a));
        });
        if(attention.isEmpty())content.addView(cardText("Nothing needs attention",WHITE));
        for(JsonObject s:attention){
            LinearLayout card=card(WHITE);
            card.addView(label(!FinanceDisplay.flag(s,"upfrontReceived")?"Dispatch blocked":"Balance overdue",17,INK,true));
            card.addView(label(FinanceState.str(s,"buyerName")+" · "+shortLot(s),14,MUTED,false));
            card.addView(label(money(!FinanceDisplay.flag(s,"upfrontReceived")?Math.max(0,FinanceDisplay.number(s,"expectedUpfront")-FinanceDisplay.number(s,"received")):FinanceDisplay.number(s,"outstanding")),16,GREEN,true));
            card.setOnClickListener(v->detail(s));content.addView(card);
        }
    }
    private String plural(long count,String one,String many){return count==1?one:many;}
    private void metricPair(String a,long av,String sub,int color,String b,long bv,String sub2,int color2){
        LinearLayout row=new LinearLayout(this) {
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                super.onMeasure(widthSpec,heightSpec);
                if(getChildCount()!=3)return;
                View leftCard=getChildAt(0),rightCard=getChildAt(2);
                int height=Math.max(leftCard.getMeasuredHeight(),rightCard.getMeasuredHeight());
                for(View card:new View[]{leftCard,rightCard})
                    card.measure(View.MeasureSpec.makeMeasureSpec(card.getMeasuredWidth(),View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            }
        };
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);
        left.setMargins(0,dp(6),0,dp(6));
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);
        right.setMargins(0,dp(6),0,dp(6));
        row.addView(metric(a,av,sub,color),left);
        row.addView(new View(this),dp(8),1);
        row.addView(metric(b,bv,sub2,color2),right);
        content.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private LinearLayout metric(String title,long value,String sub,int color){
        LinearLayout box=card(color);int fg=color==GREEN?WHITE:INK;
        box.setMinimumHeight(dp(color==AMBER || color==RED ? 190 : 144));
        if(color==GREEN){
            GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff147747,GREEN});
            gradient.setCornerRadius(dp(22));box.setBackground(gradient);
        } else if(color==AMBER || color==RED) {
            GradientDrawable outline=bg(color,22);
            outline.setStroke(dp(1),color==AMBER?0xffe2d3a8:0xffe3b4a7);
            box.setBackground(outline);
        }
        box.addView(label(title,14,fg,true));
        TextView amount=label(FinanceDisplay.money(value),24,color==RED?0xffb3402a:fg,true);
        amount.setMaxLines(1);
        amount.setHorizontallyScrolling(false);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            amount,12,24,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        box.addView(amount);
        if(color==AMBER || color==RED){
            TextView currency=label("FCFA",13,fg,false);
            LinearLayout.LayoutParams currencyParams=new LinearLayout.LayoutParams(-1,-2);
            currencyParams.topMargin=dp(10);
            box.addView(currency,currencyParams);
            TextView status=label(sub,13,fg,false);
            LinearLayout.LayoutParams statusParams=new LinearLayout.LayoutParams(-1,-2);
            statusParams.topMargin=dp(12);
            box.addView(status,statusParams);
        } else {
            box.addView(label("FCFA · "+sub,13,fg,false));
        }
        return box;
    }
    private void salesList(){
        List<JsonObject> all=sales();
        LinearLayout chips=row(); HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);
        for(String name:new String[]{"All","Upfront pending","Overdue","Closed"}){
            int count=0;for(JsonObject s:all)if(matches(s,name))count++;
            TextView chip=label(name+" "+count,13,filter.equals(name)?WHITE: MUTED,true);
            chip.setPadding(dp(12),dp(9),dp(12),dp(9));chip.setBackground(bg(filter.equals(name)?INK:SAND,24));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.rightMargin=dp(6);chips.addView(chip,p);
            chip.setOnClickListener(v->{filter=name;render();});
        }
        hs.addView(chips);content.addView(hs);
        all.sort((a,b)->{
            int pa=priority(a),pb=priority(b);if(pa!=pb)return Integer.compare(pa,pb);
            int days=Long.compare(FinanceDisplay.overdueDays(b),FinanceDisplay.overdueDays(a));
            return days!=0?days:FinanceState.str(b,"createdAt").compareTo(FinanceState.str(a,"createdAt"));
        });
        int shown=0;
        for(JsonObject s:all)if(matches(s,filter)){
            if(++shown>100){content.addView(label("Showing first 100 matching sales",13,MUTED,false));break;}
            LinearLayout card=card(WHITE);
            card.addView(label(FinanceState.str(s,"buyerName"),17,INK,true));
            card.addView(label(shortLot(s)+" · "+product(s),14,MUTED,false));
            card.addView(label(money(FinanceDisplay.number(s,"outstanding"))+" outstanding",16,INK,true));
            card.addView(label(stateLabel(s),13,FinanceDisplay.overdueDays(s)>0?0xffb3402a:GREEN,true));
            if(FinanceState.str(s,"invoiceNumber").isEmpty())card.addView(label("Agreed · "+money(FinanceDisplay.number(s,"totalFcfa")),14,MUTED,false));
            else { bar(card,s);card.addView(label("Paid "+FinanceDisplay.money(FinanceDisplay.number(s,"received"))+" of "+FinanceDisplay.money(FinanceDisplay.number(s,"totalFcfa")),13,MUTED,true));}
            card.setOnClickListener(v->detail(s));content.addView(card);
        }
        if(shown==0)content.addView(cardText(all.isEmpty()?"No sale payments yet — a sale appears here when a buyer accepts an offer.":"No sales match this filter.",WHITE));
    }
    private boolean matches(JsonObject s,String f){
        switch(f){
            case "Upfront pending":return !FinanceDisplay.flag(s,"upfrontReceived")&&FinanceDisplay.number(s,"dispatchedAt")==0;
            case "Overdue":return FinanceDisplay.overdueDays(s)>0;
            case "Closed":return "RECONCILED".equals(FinanceState.str(s,"state"));
            default:return !"RECONCILED".equals(FinanceState.str(s,"state"));
        }
    }
    private int priority(JsonObject s){return FinanceDisplay.overdueDays(s)>0?0:matches(s,"Upfront pending")?1:matches(s,"Closed")?3:2;}
    private String shortLot(JsonObject s){
        JsonArray batches=FinanceDisplay.array(s,"batches");if(batches.size()==0)return FinanceState.str(s,"offerId");
        String id=FinanceState.str(batches.get(0).getAsJsonObject(),"batchId");
        String[] parts=id.split("-");return parts.length>2?"LOT-"+parts[parts.length-1]:id;
    }
    private String product(JsonObject s){
        JsonArray b=FinanceDisplay.array(s,"batches");boolean packed=b.size()>0&&FinanceDisplay.flag(b.get(0).getAsJsonObject(),"packed");
        return (packed?"Kernel":"RCN")+" · "+FinanceDisplay.money(FinanceState.wholeFcfa(FinanceDisplay.number(s,"totalWeightKg")))+" kg";
    }
    private String stateLabel(JsonObject s){
        String state=FinanceState.str(s,"state").replace('_',' ');
        return state+(FinanceDisplay.overdueDays(s)>0?" · OVERDUE":!FinanceDisplay.flag(s,"upfrontReceived")?" · UPFRONT PENDING":"");
    }
    private void bar(LinearLayout box,JsonObject s){
        long total=FinanceDisplay.number(s,"totalFcfa"),paid=FinanceDisplay.number(s,"received");
        ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        p.setMax(1000);p.setProgress(total<=0?0:(int)Math.min(1000,paid*1000.0/total));
        p.setProgressTintList(android.content.res.ColorStateList.valueOf(GREEN));
        box.addView(p,new LinearLayout.LayoutParams(-1,dp(12)));
    }
    private void detail(JsonObject s){
        selected=s;
        LinearLayout body=column();body.setPadding(dp(18),dp(18),dp(18),dp(28));body.setBackgroundColor(0xfff7f3eb);
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        TextView title=label("‹     Sale payment",21,INK,true);title.setOnClickListener(v->closeDetail());body.addView(title);
        LinearLayout hero=card(WHITE);hero.addView(label(FinanceState.str(s,"buyerName"),22,INK,true));
        hero.addView(label(FinanceState.str(s,"offerId")+" · "+product(s),14,MUTED,false));
        for(JsonElement e:FinanceDisplay.array(s,"batches"))hero.addView(label(FinanceState.str(e.getAsJsonObject(),"batchId"),14,MUTED,true));
        hero.addView(label(stateLabel(s),14,GREEN,true));
        hero.addView(label("Invoice "+(FinanceState.str(s,"invoiceNumber").isEmpty()?"pending":FinanceState.str(s,"invoiceNumber")),14,MUTED,false));
        bar(hero,s);hero.addView(label("Paid "+money(FinanceDisplay.number(s,"received"))+" of "+money(FinanceDisplay.number(s,"totalFcfa")),14,MUTED,true));body.addView(hero);
        body.addView(cardText("Outstanding · "+money(FinanceDisplay.number(s,"outstanding"))+"\nAgreed price · "+money(FinanceDisplay.number(s,"pricePerKgFcfa"))+"/kg\nTerms · "+FinanceState.str(s,"upfrontPercent")+"% upfront",GREEN));
        LinearLayout timeline=card(WHITE);heading(timeline,"Payment timeline");
        String[] steps={"Agreed","Invoiced","Upfront received","Dispatched","Delivered","Balance received","Reconciled"};
        boolean[] done={true,!FinanceState.str(s,"invoiceNumber").isEmpty(),FinanceDisplay.flag(s,"upfrontReceived"),
            FinanceDisplay.number(s,"dispatchedAt")>0,s.has("delivery"),FinanceDisplay.number(s,"outstanding")==0,false};
        for(int i=0;i<steps.length;i++){
            String note=i==1?FinanceState.str(s,"invoiceNumber"):i==2?money(FinanceDisplay.number(s,"expectedUpfront")):
                i==3&&s.has("waiver")?"CEO waiver · "+FinanceState.str(s.getAsJsonObject("waiver"),"reason"):
                i==4&&s.has("delivery")?FinanceState.str(s.getAsJsonObject("delivery"),"evidenceNote"):i==6?"Pending bank reconciliation":"";
            timeline.addView(label((done[i]?"✓  ":"○  ")+steps[i]+(note.isEmpty()?"":"\n      "+note),15,done[i]?GREEN:MUTED,true));
        }
        body.addView(timeline);
        if(chief()){
            LinearLayout receipts=card(WHITE);heading(receipts,"Receipts");
            Set<String> reversed=new HashSet<>();
            for(JsonElement e:FinanceDisplay.array(s,"events"))if("RECEIPT_REVERSAL".equals(FinanceState.str(e.getAsJsonObject(),"kind")))reversed.add(FinanceState.str(e.getAsJsonObject(),"reversesId"));
            for(JsonElement e:FinanceDisplay.array(s,"events")){
                JsonObject r=e.getAsJsonObject();if(!"RECEIPT".equals(FinanceState.str(r,"kind")))continue;
                boolean reversedNow=reversed.contains(FinanceState.str(r,"id"));
                receipts.addView(label(money(FinanceDisplay.number(r,"amountFcfa"))+" · "+FinanceState.str(r,"valueDate")+
                    "\n"+FinanceState.str(r,"bankReference")+" · "+FinanceState.str(r,"actorName")+(reversedNow?" · Reversed":""),14,MUTED,false));
                if(!FinanceState.str(r,"attachmentId").isEmpty())receipts.addView(action("Open attachment",()->openEvidence(r)));
                if(!reversedNow)receipts.addView(action("Reverse receipt",()->reasonDialog(s,r,"RECEIPT_REVERSAL","RECEIPT_REVERSED")));
            }
            body.addView(receipts);
            body.addView(action("Record receipt",()->receiptDialog(s)));
            body.addView(action("Audit trail",()->{closeDetail();showAudit(FinanceState.str(s,"offerId"));}));
            if(capacity.equals("CEO")&&!s.has("waiver")&&!FinanceDisplay.flag(s,"upfrontReceived"))
                body.addView(action("Waive dispatch gate",()->reasonDialog(s,null,"WAIVER","GATE_WAIVER_RECORDED")));
        }
        if(FinanceDisplay.number(s,"dispatchedAt")>0){
            if(!s.has("delivery"))body.addView(action("Record delivery",()->deliveryDialog(s)));
            else if(!FinanceState.str(s.getAsJsonObject("delivery"),"attachmentId").isEmpty()) {
                JsonObject d=s.getAsJsonObject("delivery");body.addView(action("Open delivery attachment",()->openEvidence(d)));
                body.addView(action("Reverse delivery",()->reasonDialog(s,d,"DELIVERY_REVERSAL","DELIVERY_REVERSED")));
            }
            else body.addView(action("Reverse delivery",()->reasonDialog(s,s.getAsJsonObject("delivery"),"DELIVERY_REVERSAL","DELIVERY_REVERSED")));
        }
        if(detailPane!=null){detailPane.setVisibility(View.VISIBLE);detailPane.removeAllViews();detailPane.addView(scroll);}
        else {
            detailDialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
            detailDialog.setContentView(scroll);detailDialog.show();
            detailDialog.getWindow().setLayout(-1,-1);
        }
    }
    private void closeDetail(){
        if(detailDialog!=null){detailDialog.dismiss();detailDialog=null;}
        if(detailPane!=null){detailPane.removeAllViews();detailPane.setVisibility(View.GONE);}
        selected=null;
    }
    private void showAudit(String saleId){
        int index=Arrays.asList(keys).indexOf("FINANCE_AUDIT");
        if(index>=0){tabs.selectTab(tabs.getTabAt(index));content.removeAllViews();auditList(saleId,content);}
    }
    private void auditList(String saleId,LinearLayout target){
        heading(target,"Finance audit");
        List<JsonObject> events=new ArrayList<>();
        for(JsonElement e:FinanceDisplay.array(data,"audit"))if(e.isJsonObject())events.add(e.getAsJsonObject());
        events.sort((a,b)->Long.compare(FinanceDisplay.number(b,"createdAt"),FinanceDisplay.number(a,"createdAt")));
        int count=0;
        for(JsonObject e:events)if(saleId==null||saleId.equals(FinanceState.str(e,"saleId"))){
            count++;LinearLayout card=card(WHITE);card.addView(label(FinanceState.str(e,"kind").replace('_',' '),16,INK,true));
            card.addView(label(FinanceState.str(e,"saleId")+" · "+FinanceState.str(e,"actorName")+" · "+FinanceState.str(e,"capacity"),14,MUTED,false));
            if(!FinanceState.str(e,"reason").isEmpty())card.addView(label(FinanceState.str(e,"reason"),14,MUTED,false));
            card.addView(label(new Date(FinanceDisplay.number(e,"createdAt")).toString(),12,MUTED,false));
            card.setOnClickListener(v->{for(JsonObject s:sales())if(FinanceState.str(s,"offerId").equals(FinanceState.str(e,"saleId"))){detail(s);break;}});
            target.addView(card);
        }
        if(count==0)target.addView(cardText("No finance audit events yet",WHITE));
    }
    private void receiptDialog(JsonObject preselected){
        if(!chief())return;
        List<JsonObject> open=new ArrayList<>();
        for(JsonObject s:sales())if(!FinanceState.str(s,"invoiceNumber").isEmpty() && FinanceDisplay.number(s,"outstanding")>0)open.add(s);
        if(preselected!=null){open.clear();open.add(preselected);}
        if(open.isEmpty()){Toast.makeText(this,"No open invoiced sales",Toast.LENGTH_SHORT).show();return;}
        LinearLayout form=column();
        Spinner picker=new Spinner(this);List<String> names=new ArrayList<>();
        for(JsonObject s:open)names.add(FinanceState.str(s,"buyerName")+" · "+shortLot(s)+" · "+FinanceState.str(s,"invoiceNumber"));
        picker.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
        field(form,"Sale",picker);
        EditText amount=input(form,"Amount received (FCFA)","",true);
        TextView hint=label("",13,MUTED,false);form.addView(hint);
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int i,long id){
                JsonObject s=open.get(i);
                long needed=Math.max(0,FinanceDisplay.number(s,"expectedUpfront")-FinanceDisplay.number(s,"received"));
                amount.setText(String.valueOf(needed>0?needed:FinanceDisplay.number(s,"outstanding")));
                hint.setText("Expected upfront: "+money(FinanceDisplay.number(s,"expectedUpfront"))+
                    ". Enter the amount actually received.");
            }
        });
        EditText reference=input(form,"Bank reference (required)","",false);
        TextView date=dateField(form,"Value date (required)");
        EditText bank=input(form,"Received into","Company bank account",false);
        EditText payer=input(form,"Payer name","",false);
        evidenceField(form);
        showForm("Record receipt",form,"Record receipt",()->{
            long value;
            try{value=Long.parseLong(amount.getText().toString().trim().replace(",",""));}catch(Exception e){amount.setError("Enter a whole FCFA amount");return false;}
            if(value<=0){amount.setError("Amount must be greater than zero");return false;}
            String ref=reference.getText().toString().trim();
            if(ref.isEmpty()){reference.setError("Give the bank reference — a receipt without one cannot be reconciled.");return false;}
            String day=String.valueOf(date.getTag());
            if(LocalDate.parse(day).isAfter(LocalDate.now())){date.setError("Value date cannot be in the future");return false;}
            JsonObject f=new JsonObject();f.addProperty("amountFcfa",value);f.addProperty("bankReference",ref);
            f.addProperty("valueDate",day);f.addProperty("bankAccount",bank.getText().toString().trim());
            f.addProperty("payerName",payer.getText().toString().trim());addEvidence(f);
            submit("RECEIPT",open.get(picker.getSelectedItemPosition()),f,"RECEIPT_RECORDED");return true;
        });
    }
    private void reasonDialog(JsonObject sale,JsonObject original,String kind,String audit){
        LinearLayout form=column();
        if(kind.equals("WAIVER"))form.addView(label("CEO only. This allows dispatch before the upfront is received. Your reason stays on the sale and audit trail.",15,0xff805d11,true));
        EditText reason=input(form,"Reason (required)","",false);reason.setMinLines(3);
        showForm(kind.equals("WAIVER")?"Waive dispatch gate":kind.equals("RECEIPT_REVERSAL")?"Reverse receipt":"Reverse delivery",form,
            kind.equals("WAIVER")?"Record waiver":"Record reversal",()->{
                String why=reason.getText().toString().trim();if(why.isEmpty()){reason.setError("A reason is required");return false;}
                JsonObject f=new JsonObject();f.addProperty("reason",why);
                if(original!=null) {
                    f.addProperty("reversesId",FinanceState.str(original,"id"));
                    if(kind.equals("RECEIPT_REVERSAL"))f.addProperty("reversedAmountFcfa",FinanceDisplay.number(original,"amountFcfa"));
                }
                submit(kind,sale,f,audit);return true;
            });
    }
    private void deliveryDialog(JsonObject sale){
        LinearLayout form=column();TextView date=dateField(form,"Delivery date (required)");
        Spinner type=new Spinner(this);String[] labels={"Buyer confirmation","Transporter proof of delivery","Exporter receipt"};
        type.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));field(form,"Evidence type",type);
        EditText note=input(form,"Evidence note (required)","",false);note.setMinLines(3);evidenceField(form);
        showForm("Record delivery",form,"Record delivery",()->{
            String why=note.getText().toString().trim();if(why.isEmpty()){note.setError("Evidence is required");return false;}
            String day=String.valueOf(date.getTag());
            if(LocalDate.parse(day).isAfter(LocalDate.now())){date.setError("Delivery date cannot be in the future");return false;}
            JsonObject f=new JsonObject();f.addProperty("deliveryDate",day);f.addProperty("evidenceNote",why);
            f.addProperty("evidenceType",new String[]{"BUYER_CONFIRMATION","TRANSPORTER_POD","EXPORTER_RECEIPT"}[type.getSelectedItemPosition()]);
            f.addProperty("dispatched",true);addEvidence(f);submit("DELIVERY",sale,f,"DELIVERY_RECORDED");return true;
        });
    }
    private void submit(String kind,JsonObject sale,JsonObject fields,String audit){
        new Thread(()->{
            try{
                FinanceStore store=new FinanceStore(this,farm);store.append(kind,sale,fields,audit);
                JsonObject merged=store.withLocal(data.deepCopy());
                runOnUiThread(()->{
                    closeDetail();data=merged;render();
                    Toast.makeText(this,"Recorded · syncing to the portal",Toast.LENGTH_SHORT).show();
                    load();
                });
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage()==null?"Could not record":e.getMessage(),Toast.LENGTH_LONG).show());}
        }).start();
    }
    private interface Save { boolean save(); }
    private void showForm(String title,LinearLayout form,String confirm,Save save){
        ScrollView scroll=new ScrollView(this);scroll.addView(form);form.setPadding(dp(20),dp(12),dp(20),dp(12));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(scroll)
            .setNegativeButton("Cancel",null).setPositiveButton(confirm,null).create();
        dialog.show();
        FarmDialogStyle.styleAction(this,dialog.getButton(AlertDialog.BUTTON_POSITIVE),true,false);
        FarmDialogStyle.styleAction(this,dialog.getButton(AlertDialog.BUTTON_NEGATIVE),false,false);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(save.save())dialog.dismiss();});
    }
    private TextView dateField(LinearLayout form,String title){
        TextView date=label(LocalDate.now().toString(),16,INK,false);
        date.setPadding(dp(12),dp(12),dp(12),dp(12));date.setBackground(bg(SAND,14));date.setTag(LocalDate.now().toString());
        field(form,title,date);
        date.setOnClickListener(v->{LocalDate d=LocalDate.parse(String.valueOf(date.getTag()));
            new DatePickerDialog(this,(p,y,m,day)->{String value=LocalDate.of(y,m+1,day).toString();date.setTag(value);date.setText(value);},
                d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();});
        return date;
    }
    private EditText input(LinearLayout form,String title,String initial,boolean numeric){
        EditText edit=new EditText(this);edit.setText(initial);edit.setTextSize(16);edit.setTextColor(INK);
        if(numeric)edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        edit.setPadding(dp(12),dp(10),dp(12),dp(10));edit.setBackground(bg(SAND,14));field(form,title,edit);return edit;
    }
    private void field(LinearLayout box,String title,View view){
        box.addView(label(title,14,MUTED,true));box.addView(view);
    }
    private TextView label(String text,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(color);
        t.setPadding(0,dp(4),0,dp(4));
        t.setTypeface(ResourcesCompat.getFont(this,bold?R.font.manrope_extrabold:R.font.manrope_medium));return t;
    }
    private GradientDrawable bg(int color,int radius){
        GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(radius));
        if(color==WHITE)b.setStroke(dp(1),0xffe9e1cf);return b;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private LinearLayout card(int color){
        LinearLayout l=column();l.setPadding(dp(16),dp(12),dp(16),dp(12));l.setBackground(bg(color,22));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(6),0,dp(6));l.setLayoutParams(p);return l;
    }
    private View cardText(String text,int color){LinearLayout c=card(color);c.addView(label(text,15,MUTED,true));return c;}
    private void heading(LinearLayout target,String title){target.addView(label(title,20,INK,true));}
    private TextView action(String title,Runnable run){
        TextView t=label(title,15,WHITE,true);t.setGravity(Gravity.CENTER);t.setBackground(bg(GREEN,30));t.setPadding(dp(12),dp(12),dp(12),dp(12));
        t.setOnClickListener(v->run.run());return t;
    }
    private String money(long n){return FinanceDisplay.money(n)+" FCFA";}
    private void showAccountMenu(View anchor) {
        String uid = sessionManager.getUserUid();
        new Thread(() -> {
            com.afrinuts.farmos.data.local.entity.UserEntity currentUser = null;
            try {
                if (uid != null) currentUser = com.afrinuts.farmos.data.local.database.AppDatabase
                        .getInstance(getApplicationContext()).userDao().getUserByUid(uid);
            } catch (Exception ignored) { }
            boolean canAddLeave = sessionManager.isCEO() || sessionManager.isOwner()
                    || (currentUser != null && currentUser.getBusinessRolesList().contains("HR"));
            runOnUiThread(() -> showAccountMenu(anchor, canAddLeave));
        }, "account-menu-role-check").start();
    }

    private void showAccountMenu(View anchor, boolean canAddLeave) {
        if (isFinishing() || anchor.getWindowToken() == null) return;
        PopupWindow popup = new PopupWindow(this);
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(8), dp(8), dp(8), dp(8));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), 0xFFE9E1CF);
        menu.setBackground(bg);
        if (sessionManager.canManageUsers()) addMenuRow(menu, popup, "Team", R.drawable.ic_person_add, () ->
                startActivity(new Intent(this, UsersListActivity.class)));
        addMenuRow(menu, popup, "Settings", R.drawable.ic_settings, () ->
                startActivity(new Intent(this, SettingsActivity.class)));
        if (sessionManager.isOwner() || sessionManager.isCEO() || sessionManager.isManager())
            addMenuRow(menu, popup, "Sync Center", R.drawable.ic_sync, () ->
                    startActivity(new Intent(this, com.afrinuts.farmos.ui.sync.SyncCenterActivity.class)));
        if (com.afrinuts.farmos.utils.AccessMap.canOpenScreen("IntegrityCenterActivity", sessionManager.getUserRole()))
            addMenuRow(menu, popup, "Integrity Center", R.drawable.ic_security, () ->
                    startActivity(new Intent(this, com.afrinuts.farmos.ui.integrity.IntegrityCenterActivity.class)));
        if (canAddLeave) addMenuRow(menu, popup, "Add leave request", R.drawable.ic_calendar_add, () ->
                com.afrinuts.farmos.ui.workforce.AddLeaveRequestDialog.newInstance()
                        .show(getSupportFragmentManager(), "AddLeaveRequestDialog"));
        View divider = new View(this);
        divider.setBackgroundColor(0xFFE9E1CF);
        menu.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        addMenuRow(menu, popup, "Logout", R.drawable.ic_logout, () -> com.afrinuts.farmos.ui.LogoutConfirmationDialog.show(this, () -> {
                    sessionManager.logout();
                    com.afrinuts.farmos.data.notifications.WarehousePushTokens.signOut();
                    Intent intent = new Intent(this, LoginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                }));
        popup.setContentView(menu);
        popup.setWidth(dp(220));
        popup.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        popup.setElevation(dp(8));
        popup.showAsDropDown(anchor, -dp(176), dp(8));
    }

    private void addMenuRow(LinearLayout menu, PopupWindow popup, String title, int iconRes, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0xFFEFEAE2), new ColorDrawable(Color.TRANSPARENT), null));
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter("Logout".equals(title) ? 0xFFB3402A : 0xFF1C1B1A);
        row.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView text = new TextView(this);
        text.setText(title);
        text.setTextColor("Logout".equals(title) ? 0xFFB3402A : 0xFF1C1B1A);
        text.setTextSize(15);
        text.setTypeface(Typeface.create(ResourcesCompat.getFont(this, R.font.manrope_medium), Typeface.NORMAL));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginStart(dp(12));
        row.addView(text, params);
        menu.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));
        row.setOnClickListener(v -> { popup.dismiss(); action.run(); });
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

}
