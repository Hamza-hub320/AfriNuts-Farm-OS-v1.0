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
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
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
    private LinearLayout chartSticky;
    private LinearLayout accountDetailSticky;
    private LinearLayout accountingBookList;
    private TabLayout tabs;
    private FloatingActionButton fab;
    private String capacity="";
    private String[] keys;
    private String filter="All";
    private String auditFilter="All", auditSaleId=null;
    private long farm=1;
    private boolean loaded=false, offline=false, openedFromLink=false;
    private Dialog detailDialog;
    private JsonObject selected;
    private String focusedSaleId="", focusedType="";
    private String detailMode="", detailOriginTab="";
    private String accountingRoute="HOME", accountingFilter="All", accountingQuery="", selectedAccountCode="", selectedEntryId="";
    private String arapReturnAccountCode="", arapInitialSection="BUYERS";
    private final List<AccountingCore.Account> accountingAccounts=new ArrayList<>();
    private final List<AccountingCore.Entry> accountingEntries=new ArrayList<>();
    private int chartVisibleLimit=8;
    private final List<String> accountingAttention=new ArrayList<>();
    private FrameLayout detailPane;
    private java.io.File pendingEvidence;
    private String pendingEvidenceName;
    private TextView evidencePicker;
    private void evidenceField(LinearLayout form) { evidenceField(form,"Attachment (optional)"); }
    private void evidenceField(LinearLayout form,String caption) {
        pendingEvidence=null; pendingEvidenceName=null;
        LinearLayout attachment=row();
        attachment.setGravity(Gravity.CENTER_VERTICAL);
        attachment.setMinimumHeight(dp(60));
        attachment.setPadding(dp(16),0,dp(16),0);
        GradientDrawable dashed=bg(0xfff6f1e7,16);
        dashed.setStroke(dp(1),0xffd8c7a6,dp(5),dp(4));
        FrameLayout attachmentSurface=new FrameLayout(this);
        attachmentSurface.setBackground(dashed);
        attachmentSurface.addView(attachment,new FrameLayout.LayoutParams(-1,-2));
        evidencePicker=label("Attach PDF or photo",15,MUTED,true);
        evidencePicker.setGravity(Gravity.CENTER_VERTICAL);
        Drawable clip=androidx.core.content.ContextCompat.getDrawable(this,R.drawable.ic_attach_file);
        if(clip!=null){clip=clip.mutate();clip.setTint(0xff805d11);clip.setBounds(0,0,dp(22),dp(22));
            evidencePicker.setCompoundDrawablesRelative(clip,null,null,null);evidencePicker.setCompoundDrawablePadding(dp(10));}
        attachment.addView(evidencePicker,new LinearLayout.LayoutParams(0,-2,1));
        TextView optional=label("OPTIONAL",12,0xff817c72,true);
        optional.setTag("attachment_optional");
        attachment.addView(optional);
        field(form,caption,attachmentSurface);
        attachmentSurface.setOnClickListener(v->{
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
                runOnUiThread(()->{pendingEvidence=file;pendingEvidenceName=display;if(target!=null){
                    target.setText(display);
                    if(target.getParent() instanceof ViewGroup){
                        View tag=((ViewGroup)target.getParent()).findViewWithTag("attachment_optional");
                        if(tag!=null)tag.setVisibility(View.GONE);
                    }
                }});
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
        TextView title=findViewById(R.id.financeTitleText);
        if(title!=null)title.setText("COMMERCIAL_DIRECTOR".equals(capacity)?"My sales":"Finance");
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
        scroll.addView(content);
        chartSticky=column();chartSticky.setPadding(0,dp(10),0,dp(8));chartSticky.setBackgroundColor(getColor(R.color.background));chartSticky.setVisibility(View.GONE);
        parent.addView(chartSticky,index,new LinearLayout.LayoutParams(-1,-2));
        accountDetailSticky=column();accountDetailSticky.setPadding(0,dp(12),0,dp(8));accountDetailSticky.setBackgroundColor(getColor(R.color.background));accountDetailSticky.setVisibility(View.GONE);
        parent.addView(accountDetailSticky,index+1,new LinearLayout.LayoutParams(-1,-2));
        parent.addView(scroll,index+2,params);
        for(String key:keys){String text=key.equals("SALE_PAYMENTS")?"Sale payments":key.equals("FINANCE_AUDIT")?"Audit":key.equals("ACCOUNTING")?"Accounting":"Overview";TextView tabText=label(text,12,MUTED,true);tabText.setGravity(Gravity.CENTER);tabs.addTab(tabs.newTab().setCustomView(tabText));}
        if(keys.length==1)tabs.setVisibility(View.GONE);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener(){
            public void onTabSelected(TabLayout.Tab t){
                if(!"FINANCE_AUDIT".equals(keys[t.getPosition()])){auditSaleId=null;auditFilter="All";}
                styleTabs(t.getPosition());
                render();
            }
            public void onTabUnselected(TabLayout.Tab t){styleTabs(-1);}
            public void onTabReselected(TabLayout.Tab t){render();}
        });
        styleTabs(0);
        fab.setOnClickListener(v->receiptDialog(null));
        load();
    }
    private void styleTabs(int selected){if(tabs==null)return;for(int i=0;i<tabs.getTabCount();i++){View v=tabs.getTabAt(i)==null?null:tabs.getTabAt(i).getCustomView();if(v instanceof TextView)((TextView)v).setTextColor(i==selected?WHITE:MUTED);}}
    private final android.os.Handler dayHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable dayRefresh=new Runnable(){
        @Override public void run(){
            render();refreshOpenDetail();scheduleDayRefresh();
        }
    };
    private void scheduleDayRefresh(){
        dayHandler.removeCallbacks(dayRefresh);
        java.time.ZonedDateTime now=java.time.ZonedDateTime.now();
        long delay=java.time.Duration.between(now,now.toLocalDate().plusDays(1).atStartOfDay(now.getZone())).toMillis();
        dayHandler.postDelayed(dayRefresh,Math.max(1000,delay));
    }
    @Override protected void onResume(){
        super.onResume();scheduleDayRefresh();render();refreshOpenDetail();
    }
    @Override protected void onPause(){
        dayHandler.removeCallbacks(dayRefresh);super.onPause();
    }
    private boolean chief(){return capacity.equals("CEO")||capacity.equals("CFO");}
    private void load() {
        String uid=sessionManager.getUserUid();
        new Thread(()->{
            try {
                com.afrinuts.farmos.data.local.entity.UserEntity u=AppDatabase.getInstance(this).userDao().getUserByUid(uid);
                if(u!=null && u.getFarmId()>0)farm=u.getFarmId();
                if(chief()) {
                    AccountingCore core=new AccountingCore(this,farm);core.seedChart();
                    core.loadRemote();
                    reconcileIntakeCosts(core);
                    accountingAccounts.clear();accountingAccounts.addAll(core.accounts(true));
                    accountingEntries.clear();accountingEntries.addAll(core.entries(true));
                }
                FinanceStore store=new FinanceStore(this,farm);
                JsonObject cached=store.cached();
                JsonObject local=store.withLocal(cached);
                runOnUiThread(()->{if(!isFinishing()){data=local;render();}});
                api.financeSales(new PortalApiClient.FinanceCallback(){
                    public void onSuccess(JsonObject response){
                        new Thread(()->{
                            store.cache(response);
                            JsonObject merged=store.withLocal(response.deepCopy());
                            if(chief()) {
                                AccountingCore core=new AccountingCore(FinanceHubActivity.this,farm);core.seedChart();
                                core.loadRemote();
                                accountingAttention.clear();
                                reconcileIntakeCosts(core);
                                accountingAccounts.clear();accountingAccounts.addAll(core.accounts(true));
                                postSalesToLedger(core,merged.has("sales")&&merged.get("sales").isJsonArray()?merged.getAsJsonArray("sales"):new JsonArray());
                                accountingEntries.clear();accountingEntries.addAll(core.entries(true));
                            }
                            runOnUiThread(()->{if(!isFinishing()){data=merged;loaded=true;offline=false;render();refreshOpenDetail();}});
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
        accountingBookList=null;
        content.removeAllViews();
        int pos=Math.max(0,tabs.getSelectedTabPosition());
        String key=keys[Math.min(pos,keys.length-1)];
        boolean accountDetailPage="ACCOUNTING".equals(key)&&"ACCOUNT".equals(accountingRoute);
        if(accountDetailSticky!=null){accountDetailSticky.removeAllViews();accountDetailSticky.setVisibility(accountDetailPage?View.VISIBLE:View.GONE);}
        View financeHeader=findViewById(R.id.financeHeader);if(financeHeader!=null)financeHeader.setVisibility(accountDetailPage?View.GONE:View.VISIBLE);
        View rootContent=findViewById(R.id.financeRootContent);if(rootContent!=null)rootContent.setPadding(rootContent.getPaddingLeft(),accountDetailPage?0:dp(20),rootContent.getPaddingRight(),rootContent.getPaddingBottom());
        tabs.setVisibility(accountDetailPage||keys.length==1?View.GONE:View.VISIBLE);
        boolean chartPage="ACCOUNTING".equals(key)&&"CHART".equals(accountingRoute);
        if(chartSticky!=null)chartSticky.setVisibility(chartPage?View.VISIBLE:View.GONE);
        content.setPadding(0,dp(accountDetailPage||chartPage?0:12),0,dp(84));
        boolean add=(key.equals("OVERVIEW")||key.equals("SALE_PAYMENTS")||("ACCOUNTING".equals(key)&&("CHART".equals(accountingRoute)||"JOURNALS".equals(accountingRoute))))&&chief();
        fab.setVisibility(add?View.VISIBLE:View.GONE);
        fab.setContentDescription("ACCOUNTING".equals(key)?("CHART".equals(accountingRoute)?"Add account":"Add journal entry"):"Record receipt");
        fab.setOnClickListener(v->{if("ACCOUNTING".equals(key)){if("CHART".equals(accountingRoute))newAccountDialog();else manualJournalDialog();}else receiptDialog(null);});
        if(offline&&!"ACCOUNTING".equals(key))content.addView(label("Offline · showing saved sales",14,MUTED,true));
        if(!loaded&&!data.has("sales")){
            content.addView(label("Loading finance…",15,MUTED,false));
            if(!key.equals("OVERVIEW"))return;
        }
        if(key.equals("OVERVIEW"))overview();
        else if(key.equals("SALE_PAYMENTS"))salesList();
        else if(key.equals("ACCOUNTING"))accountingScreen();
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
    private final class ManualLine {
        LinearLayout box; Spinner account; EditText debit,credit,subledger,lot;
    }

    private void accountingScreen(){
        if(!chief()){content.addView(label("Accounting is available to the Owner, CEO and CFO.",15,MUTED,false));return;}
        if("HOME".equals(accountingRoute)){accountingHome();return;}
        if("ACCOUNT".equals(accountingRoute)){accountDetailScreen();return;}
        if("CHART".equals(accountingRoute)){chartScreen();return;}
        LinearLayout bar=row();bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=label("‹  Accounting",16,GREEN,true);back.setPadding(0,dp(5),dp(12),dp(8));back.setOnClickListener(v->{if("ARAP".equals(accountingRoute)&&!arapReturnAccountCode.isEmpty()){selectedAccountCode=arapReturnAccountCode;arapReturnAccountCode="";accountingRoute="ACCOUNT";}else accountingRoute="HOME";render();});
        bar.addView(back);content.addView(bar);
        switch(accountingRoute){
            case "JOURNALS": journalsScreen();break;
            case "ENTRY": entryScreen();break;
            case "TRIAL": statementScreen("TRIAL");break;
            case "PL": statementScreen("PL");break;
            case "BS": statementScreen("BS");break;
            case "MARGIN": marginScreen();break;
            case "ARAP": arapScreen();break;
            default: accountingRoute="HOME";accountingHome();
        }
    }
    private void reconcileIntakeCosts(AccountingCore core){
        AppDatabase db=AppDatabase.getInstance(this);
        for(QualityBatchEntity batch:db.qualityBatchDao().getBatchesByFarmId(farm)){
            if(batch.isCancelled()||batch.isKernel())continue;
            QualityBatchEntity.QualityGrade grade=batch.getIntakeGrade()==null?batch.getQualityGrade():batch.getIntakeGrade();
            boolean accepted=batch.isSaleable()||(grade==QualityBatchEntity.QualityGrade.REJECT&&batch.getPurchasePricePerKgFcfa()>0);
            if(!accepted)continue;
            long rate=batch.getPurchasePricePerKgFcfa();boolean changed=false;
            if(rate<=0&&grade!=null&&grade!=QualityBatchEntity.QualityGrade.REJECT){rate=AccountingCore.purchaseRate(this,farm,grade);batch.setPurchasePricePerKgFcfa(rate);changed=rate>0;}
            if(batch.getWeightKg()>0&&rate>0){long amount=Math.round(batch.getWeightKg()*rate);if(batch.getPurchaseAmountFcfa()!=amount){batch.setPurchaseAmountFcfa(amount);changed=true;}}
            if(batch.getBatchNumber()!=null&&batch.getBatchNumber().toUpperCase(Locale.ROOT).startsWith("SIM")&&!batch.isSimulation()){batch.setSimulation(true);changed=true;}
            if(changed){db.qualityBatchDao().update(batch);com.afrinuts.farmos.data.sync.SyncManager.getInstance(this).queueForSync("quality_batch",batch.getId(),com.afrinuts.farmos.data.local.entity.SyncEntity.SyncAction.UPDATE);}
            if(batch.getWeightKg()<=0||rate<=0||batch.getPurchaseAmountFcfa()<=0){accountingAttention.add("Intake cost missing for lot "+batch.getBatchNumber()+" · valid weight and grade price required.");continue;}
            com.afrinuts.farmos.data.local.entity.SupplierEntity supplier=batch.getSupplierId()==null?null:db.supplierDao().getSupplierById(batch.getSupplierId());
            core.postIntake(batch,supplier==null?"":supplier.getName());
        }
    }
    private void accountingHome(){
        LinearLayout pills=column();TextView period=chip("January 2027 · Open",true,()->{});period.setBackground(bg(0xffe0efe5,24));((GradientDrawable)period.getBackground()).setStroke(dp(1),0xffb8d9c5);pills.addView(period,new LinearLayout.LayoutParams(-2,-2));
        TextView provisional=chip("Provisional until month close",false,()->{});provisional.setTextColor(INK);provisional.setBackground(bg(WHITE,24));((GradientDrawable)provisional.getBackground()).setStroke(dp(1),0xffe4dac5);LinearLayout.LayoutParams provisionalLp=new LinearLayout.LayoutParams(-2,-2);provisionalLp.topMargin=dp(10);pills.addView(provisional,provisionalLp);content.addView(pills);
        long bank=ledgerBalance("521")+ledgerBalance("571"), result=-(ledgerBalance("701")+ledgerBalance("702")+ledgerBalance("707")+ledgerBalance("736")+ledgerBalance("771")
            +ledgerBalance("603")+ledgerBalance("611")+ledgerBalance("612")+ledgerBalance("622")+ledgerBalance("624")+ledgerBalance("627")+ledgerBalance("628")+ledgerBalance("632")+ledgerBalance("641")+ledgerBalance("661")+ledgerBalance("664")+ledgerBalance("681"));
        long owed=ledgerBalance("411"), owing=-ledgerBalance("401"), wait=ledgerBalance("471");
        View periodKpiGap=new View(this);content.addView(periodKpiGap,new LinearLayout.LayoutParams(1,dp(14)));
        accountingMetricPair("Money in bank & cash",bank,"521 Banques + 571 Caisse","Result so far",signed(result),"Provisional · January open");
        View metricGap=new View(this);content.addView(metricGap,new LinearLayout.LayoutParams(1,dp(12)));
        accountingMetricPair("Buyers owe us",owed,"411 Clients · buyer subledger","We owe suppliers",FinanceDisplay.money(owing),"401 Fournisseurs · supplier subledger");
        View noteGap=new View(this);content.addView(noteGap,new LinearLayout.LayoutParams(1,dp(14)));
        LinearLayout note=card(AMBER);((GradientDrawable)note.getBackground()).setStroke(dp(1),0xffead59a);note.addView(label("ⓘ  SIM entries are excluded from every total on this screen — labelled, never counted.",14,0xff735300,true));content.addView(note);
        LinearLayout booksHeader=row();booksHeader.setGravity(Gravity.CENTER_VERTICAL);booksHeader.addView(label("The books",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));booksHeader.addView(label("Chief only",13,MUTED,false));content.addView(booksHeader);
        accountingBookList=column();ScrollView booksScroll=new ScrollView(this);booksScroll.setFillViewport(false);booksScroll.setVerticalScrollBarEnabled(true);booksScroll.setClipToPadding(false);booksScroll.addView(accountingBookList,new ScrollView.LayoutParams(-1,-2));content.addView(booksScroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView rates=label("Intake grade prices · chief only",13,GREEN,true);rates.setPadding(dp(2),dp(4),0,dp(4));rates.setOnClickListener(v->showIntakePriceDialog());accountingBookList.addView(rates);
        accountingNav("Chart of accounts","Every account, in plain words with its SYSCOHADA code", "CHART");
        accountingNav("Journals","Every entry, balanced — newest first", "JOURNALS");
        long trial=0;for(AccountingCore.Entry entry:accountingEntries)if(!entry.simulation)trial+=entry.total;
        long assets=ledgerBalance("218")+ledgerBalance("281")+ledgerBalance("311")+ledgerBalance("321")+ledgerBalance("331")+ledgerBalance("361")+ledgerBalance("411")+ledgerBalance("521")+ledgerBalance("571");
        accountingNavValue("Trial balance","All accounts · debits must equal credits",FinanceDisplay.money(trial),"FCFA each side ✓","TRIAL");
        accountingNavValue("Profit & loss","Sales less costs for the period",signed(result),"FCFA provisional","PL");
        accountingNavValue("Balance sheet","What we own, what we owe, what is ours",FinanceDisplay.money(assets),"FCFA · balances ✓","BS");
        accountingNav("Lot margin","What each lot really made", "MARGIN");
        accountingNav("Who owes whom","Buyer and supplier ageing — AR / AP", "ARAP");
        LinearLayout waiting=card(wait==0?0xffe0efe5:AMBER);
        GradientDrawable waitingBg=(GradientDrawable)waiting.getBackground();waitingBg.setStroke(dp(1),wait==0?0xffb8d9c5:0xffead59a);waiting.setMinimumHeight(dp(104));waiting.setGravity(Gravity.CENTER_VERTICAL);
        waiting.addView(label(wait==0?"✓  Waiting account is clear. 471 Comptes d’attente is 0 — nothing parked unexplained."
            :"Waiting account · 471 Comptes d’attente · "+money(Math.abs(wait))+" parked · review age and reason",15,wait==0?0xff075b36:0xff735300,true));accountingBookList.addView(waiting);
        if(!accountingAttention.isEmpty()){heading(accountingBookList,"Needs accounting attention");for(String item:accountingAttention)accountingBookList.addView(cardText(item,AMBER));}
    }
    private long ledgerBalance(String code){long n=0;for(AccountingCore.Entry e:accountingEntries)if(!e.simulation)for(JsonElement x:e.lines){JsonObject l=x.getAsJsonObject();if(code.equals(FinanceState.str(l,"code")))n+=num(l,"debit")-num(l,"credit");}return n;}
    private long num(JsonObject o,String k){try{return o.has(k)?o.get(k).getAsLong():0;}catch(Exception e){return 0;}}
    private String signed(long amount){return amount>0?"+"+FinanceDisplay.money(amount):FinanceDisplay.money(amount);}
    private void accountingMetricPair(String left,long a,String as,String right,long b,String bs){
        LinearLayout grid=row();grid.setGravity(Gravity.TOP);grid.addView(accountMetric(left,FinanceDisplay.money(a),as,"Money in bank & cash".equals(left)),new LinearLayout.LayoutParams(0,-2,1));
        View spacer=new View(this);grid.addView(spacer,dp(14),1);grid.addView(accountMetric(right,signed(b),bs,false),new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams gridLp=new LinearLayout.LayoutParams(-1,-2);gridLp.topMargin=dp(14);content.addView(grid,gridLp);
    }
    private void accountingMetricPair(String left,long a,String as,String right,String b,String bs){
        LinearLayout grid=row();grid.setGravity(Gravity.TOP);grid.addView(accountMetric(left,FinanceDisplay.money(a),as,"Money in bank & cash".equals(left)),new LinearLayout.LayoutParams(0,-2,1));
        grid.addView(new View(this),dp(10),1);grid.addView(accountMetric(right,b,bs),new LinearLayout.LayoutParams(0,-2,1));content.addView(grid);
    }
    private View accountMetric(String title,String value,String hint){return accountMetric(title,value,hint,false);}
    private View accountMetric(String title,String value,String hint,boolean featured){LinearLayout c=card(featured?GREEN:WHITE);c.setMinimumHeight(dp(156));c.addView(label(title,14,featured?0xffd5ebdf:MUTED,true));c.addView(label(value,23,featured?0xffffffff:INK,true));c.addView(label("FCFA · "+hint,12,featured?0xffd5ebdf:MUTED,false));return c;}
    private void accountingNav(String title,String detail,String route){
        LinearLayout c=card(WHITE);LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout text=column();text.addView(label(title,17,INK,true));text.addView(label(detail,13,MUTED,false));line.addView(text,new LinearLayout.LayoutParams(0,-2,1));TextView arrow=label("›",22,0xff6b6254,true);arrow.setGravity(Gravity.CENTER);arrow.setIncludeFontPadding(false);arrow.setBackground(bg(SAND,999));line.addView(arrow,new LinearLayout.LayoutParams(dp(44),dp(44)));c.addView(line);c.setOnClickListener(v->{if("ARAP".equals(route)){arapReturnAccountCode="";arapInitialSection="BUYERS";}accountingRoute=route;accountingFilter="All";render();});(accountingBookList==null?content:accountingBookList).addView(c);
    }
    private void accountingNavValue(String title,String detail,String value,String caption,String route){
        LinearLayout c=card(WHITE);LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout text=column();text.addView(label(title,17,INK,true));text.addView(label(detail,13,MUTED,false));line.addView(text,new LinearLayout.LayoutParams(0,-2,1));LinearLayout amount=column();amount.setGravity(Gravity.RIGHT);amount.addView(label(value,16,INK,true));amount.addView(label(caption,12,MUTED,true));line.addView(amount);c.addView(line);c.setOnClickListener(v->{accountingRoute=route;accountingFilter="All";render();});(accountingBookList==null?content:accountingBookList).addView(c);
    }
    private void showIntakePriceDialog(){
        LinearLayout form=column();form.setPadding(dp(18),dp(8),dp(18),0);EditText premium=accountInput("Premium · FCFA/kg",String.valueOf(AccountingCore.purchaseRate(this,farm,QualityBatchEntity.QualityGrade.PREMIUM)));EditText standard=accountInput("Standard · FCFA/kg",String.valueOf(AccountingCore.purchaseRate(this,farm,QualityBatchEntity.QualityGrade.STANDARD)));EditText reject=accountInput("Path B Reject · FCFA/kg",String.valueOf(AccountingCore.purchaseRate(this,farm,QualityBatchEntity.QualityGrade.REJECT)));for(EditText field:new EditText[]{premium,standard,reject}){field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(54));p.topMargin=dp(8);form.addView(field,p);}
        new MaterialAlertDialogBuilder(this).setTitle("Farm-gate intake prices").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{AccountingCore.setPurchaseRate(this,farm,QualityBatchEntity.QualityGrade.PREMIUM,Long.parseLong(premium.getText().toString()));AccountingCore.setPurchaseRate(this,farm,QualityBatchEntity.QualityGrade.STANDARD,Long.parseLong(standard.getText().toString()));AccountingCore.setPurchaseRate(this,farm,QualityBatchEntity.QualityGrade.REJECT,Long.parseLong(reject.getText().toString()));Toast.makeText(this,"Prices saved for future intake only",Toast.LENGTH_SHORT).show();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}).show();
    }
    private EditText accountInput(String hint,String value){EditText input=new EditText(this);input.setHint(hint);input.setText(value);input.setSingleLine(true);input.setTextSize(15);input.setBackground(inputSurface());input.setPadding(dp(12),dp(8),dp(12),dp(8));return input;}
    private TextView chip(String text,boolean active,Runnable run){TextView t=label(text,13,active?GREEN:MUTED,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(7),dp(10),dp(7));t.setBackground(bg(active?0xffe0efe5:WHITE,24));t.setOnClickListener(v->run.run());return t;}
    private void chartScreen(){
        chartSticky.removeAllViews();TextView back=label("‹  Accounting",16,GREEN,true);back.setPadding(dp(2),dp(2),dp(12),dp(10));back.setOnClickListener(v->{accountingRoute="HOME";render();});chartSticky.addView(back);
        LinearLayout searchSurface=row();searchSurface.setGravity(Gravity.CENTER_VERTICAL);searchSurface.setPadding(dp(18),0,dp(14),0);searchSurface.setBackground(bg(WHITE,28));((GradientDrawable)searchSurface.getBackground()).setStroke(dp(1),0xffe4dac5);searchSurface.setMinimumHeight(dp(56));
        ImageView searchIcon=new ImageView(this);searchIcon.setImageResource(R.drawable.ic_search);searchIcon.setColorFilter(MUTED);LinearLayout.LayoutParams iconLp=new LinearLayout.LayoutParams(dp(22),dp(22));iconLp.rightMargin=dp(10);searchSurface.addView(searchIcon,iconLp);
        EditText search=new EditText(this);search.setSingleLine(true);search.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);search.setIncludeFontPadding(false);search.setHint("Search name or code — try 411");search.setText(accountingQuery);search.setTextSize(16);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setBackgroundColor(Color.TRANSPARENT);search.setPadding(0,0,0,0);searchSurface.addView(search,new LinearLayout.LayoutParams(0,-1,1));chartSticky.addView(searchSurface);
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){accountingQuery=s.toString();renderChartRows();}public void afterTextChanged(android.text.Editable e){}});
        LinearLayout filters=row();filters.setGravity(Gravity.CENTER_VERTICAL);String[] options={"All","With a balance","Inactive"};for(int i=0;i<options.length;i++){String f=options[i];TextView filter=chartFilterChip(f,accountingFilter.equals(f),()->{accountingFilter=f;chartVisibleLimit=8;render();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(44));if(i>0)lp.leftMargin=dp(8);filters.addView(filter,lp);}LinearLayout.LayoutParams filtersLp=new LinearLayout.LayoutParams(-1,-2);filtersLp.topMargin=dp(12);chartSticky.addView(filters,filtersLp);
        renderChartRows();
    }
    private TextView chartFilterChip(String text,boolean active,Runnable run){
        TextView filter=label(text,14,active?WHITE:MUTED,true);filter.setGravity(Gravity.CENTER);filter.setPadding(dp(16),0,dp(16),0);filter.setBackground(bg(active?INK:0xfffbf8f1,28));
        if(!active)((GradientDrawable)filter.getBackground()).setStroke(dp(1),0xffe4dac5);
        filter.setOnClickListener(v->run.run());return filter;
    }
    private void renderChartRows(){
        View old=content.findViewWithTag("account-chart-rows");if(old!=null)content.removeView(old);
        LinearLayout rows=column();rows.setTag("account-chart-rows");String current="";String q=accountingQuery.toLowerCase(Locale.ROOT);int shown=0,matching=0;
        for(AccountingCore.Account a:accountingAccounts){long bal=ledgerBalance(a.code);boolean inactive=!a.active;
            if("Inactive".equals(accountingFilter)!=inactive)continue;if("With a balance".equals(accountingFilter)&&bal==0)continue;
            if(!q.isEmpty()&&!a.code.contains(q)&&!a.name.toLowerCase(Locale.ROOT).contains(q)&&!a.label.toLowerCase(Locale.ROOT).contains(q))continue;
            if(matching++>=chartVisibleLimit)continue;
            if(!current.equals(a.className)){current=a.className;TextView classHeading=label(current.toUpperCase(Locale.ROOT),14,MUTED,true);LinearLayout.LayoutParams headingLp=new LinearLayout.LayoutParams(-1,-2);headingLp.topMargin=shown==0?dp(18):dp(30);headingLp.bottomMargin=dp(4);rows.addView(classHeading,headingLp);}
            LinearLayout item=card(WHITE);LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout left=column();left.addView(label(a.name,16,INK,true));LinearLayout code=row();TextView codePill=label(a.code,13,0xff80601b,true);codePill.setGravity(Gravity.CENTER);codePill.setPadding(dp(10),dp(4),dp(10),dp(4));codePill.setBackground(bg(SAND,24));code.addView(codePill);LinearLayout.LayoutParams labelLp=new LinearLayout.LayoutParams(-2,-2);labelLp.leftMargin=dp(4);code.addView(label(a.label,13,MUTED,false),labelLp);left.addView(code);line.addView(left,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout value=column();value.setGravity(Gravity.RIGHT);value.addView(label(FinanceDisplay.money(Math.abs(bal)),17,INK,true));value.addView(label(bal==0&&"471".equals(a.code)?"0 · clear ✓":bal==0?"—":(bal>0?"debit":"credit"),12,MUTED,true));line.addView(value);item.addView(line);
            item.setAlpha(a.active?1f:.7f);item.setOnClickListener(v->{selectedAccountCode=a.code;accountingRoute="ACCOUNT";render();});rows.addView(item);shown++;
        }
        if(shown==0)rows.addView(cardText("No accounts match this filter.",WHITE));
        else if(matching>shown){TextView more=label("Show more accounts  ↓",14,GREEN,true);more.setGravity(Gravity.CENTER);more.setPadding(0,dp(12),0,dp(12));more.setOnClickListener(v->{chartVisibleLimit+=8;renderChartRows();});rows.addView(more);}
        content.addView(rows);
    }
    private void accountDetailScreen(){
        AccountingCore.Account a=findAccount(selectedAccountCode);if(a==null){content.addView(cardText("Account not found.",WHITE));return;}
        accountDetailTopBar(a);
        LinearLayout hero=card(WHITE);hero.setMinimumHeight(dp(196));hero.setPadding(dp(20),dp(22),dp(20),dp(22));LinearLayout identity=row();identity.setGravity(Gravity.CENTER_VERTICAL);TextView code=label(a.code,16,GREEN,true);code.setGravity(Gravity.CENTER);code.setBackground(bg(0xffe0efe5,999));identity.addView(code,new LinearLayout.LayoutParams(dp(62),dp(62)));LinearLayout copy=column();copy.addView(label(a.name,21,INK,true));copy.addView(label(a.code+" "+a.label+" · "+a.className,13,MUTED,false));LinearLayout.LayoutParams copyLp=new LinearLayout.LayoutParams(0,-2,1);copyLp.leftMargin=dp(14);identity.addView(copy,copyLp);hero.addView(identity);
        LinearLayout badges=column();TextView active=chip(a.active?"Active":"Inactive",a.active,()->{});active.setBackground(bg(a.active?0xffe0efe5:SAND,24));active.setTextColor(a.active?GREEN:MUTED);badges.addView(active,new LinearLayout.LayoutParams(-2,-2));String kind=accountKind(a);TextView kindPill=chip(kind,false,()->{});kindPill.setBackground(bg(WHITE,24));((GradientDrawable)kindPill.getBackground()).setStroke(dp(1),0xffe4dac5);LinearLayout.LayoutParams kindLp=new LinearLayout.LayoutParams(-2,-2);kindLp.topMargin=dp(8);badges.addView(kindPill,kindLp);LinearLayout.LayoutParams badgesLp=new LinearLayout.LayoutParams(-1,-2);badgesLp.topMargin=dp(12);hero.addView(badges,badgesLp);content.addView(hero);
        long bal=ledgerBalance(a.code);String side=bal==0?"—":(bal>0?"Debit":"Credit");String countLabel=accountExplainerLabel(a.code);String countValue=accountExplainerValue(a,bal);accountDetailStats(Math.abs(bal),side,countLabel,countValue);
        accountDetailActions(a);
        if("411".equals(a.code)||"401".equals(a.code))renderAccountSubledger(a,bal);
        renderAccountMovements(a);
    }
    private void accountDetailTopBar(AccountingCore.Account account){LinearLayout bar=row();bar.setGravity(Gravity.CENTER_VERTICAL);ImageButton back=new ImageButton(this);back.setImageResource(R.drawable.ic_finance_back_chevron);back.setScaleType(ImageView.ScaleType.CENTER);back.setContentDescription("Back to chart of accounts");back.setBackground(bg(WHITE,999));((GradientDrawable)back.getBackground()).setStroke(dp(1),0xffe4dac5);bar.addView(back,new LinearLayout.LayoutParams(dp(44),dp(44)));back.setOnClickListener(v->{accountingRoute="CHART";render();});TextView title=label("Account",18,INK,true);title.setGravity(Gravity.CENTER);bar.addView(title,new LinearLayout.LayoutParams(0,dp(44),1));FrameLayout more=new FrameLayout(this);more.setContentDescription("More account actions");GradientDrawable moreBackground=bg(WHITE,999);moreBackground.setStroke(dp(1),0xffe4dac5);more.setBackground(moreBackground);LinearLayout dots=new LinearLayout(this);dots.setGravity(Gravity.CENTER);for(int i=0;i<3;i++){View dot=new View(this);dot.setBackground(bg(INK,999));LinearLayout.LayoutParams dotLp=new LinearLayout.LayoutParams(dp(4),dp(4));if(i>0)dotLp.leftMargin=dp(2);dots.addView(dot,dotLp);}FrameLayout.LayoutParams dotsLp=new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER);more.addView(dots,dotsLp);bar.addView(more,new LinearLayout.LayoutParams(dp(44),dp(44)));more.setOnClickListener(v->showAccountDetailMenu(more,account));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);accountDetailSticky.addView(bar,lp);}
    private void showAccountDetailMenu(View anchor,AccountingCore.Account account){PopupWindow popup=new PopupWindow(this);LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));GradientDrawable surface=bg(WHITE,18);surface.setStroke(dp(1),0xffe4dac5);panel.setBackground(surface);popup.setContentView(panel);popup.setWidth(dp(190));popup.setHeight(-2);popup.setFocusable(true);popup.setOutsideTouchable(true);popup.setBackgroundDrawable(surface);popup.setElevation(dp(8));TextView action=label(account.active?"Deactivate account":"Reactivate account",15,MUTED,false);action.setGravity(Gravity.CENTER_VERTICAL);action.setPadding(dp(14),0,dp(14),0);action.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x180e6b3c),bg(0x00000000,12),null));action.setOnClickListener(v->{popup.dismiss();changeAccountActiveWithReason(account,!account.active);});panel.addView(action,new LinearLayout.LayoutParams(-1,dp(48)));popup.showAsDropDown(anchor,anchor.getWidth()-dp(190),dp(4));}
    private String accountKind(AccountingCore.Account a){if("401".equals(a.code)||"411".equals(a.code))return "Control account · subledger";if("521".equals(a.parent))return "Bank sub-account";if("521".equals(a.code))return "Bank account";if("900".equals(a.code))return "Per-lot tracking";if(a.code.startsWith("3"))return "Stock account · lot references";return "General ledger account";}
    private String accountExplainerLabel(String code){if("411".equals(code))return "Buyers";if("401".equals(code))return "Suppliers";if("521".equals(code))return "Bank accounts";if("471".equals(code))return "Waiting";if("531".equals(code))return "Cheques";if("900".equals(code))return "Lots tracked";if("831".equals(code))return "Lots disposed";if("701".equals(code)||"702".equals(code))return "Lots sold";if(code.startsWith("3"))return "Lots in stock";return "Detail";}
    private String accountExplainerValue(AccountingCore.Account a,long balance){if("411".equals(a.code))return positivePartyCount(buyerBalances())+" owing";if("401".equals(a.code))return positivePartyCount(supplierBalances())+" owing";if("521".equals(a.code)){int n=0;for(AccountingCore.Account x:accountingAccounts)if(a.code.equals(x.parent)&&x.active)n++;return n+" sub-accounts";}if("471".equals(a.code))return openItemCount("471")+" waiting";if("531".equals(a.code))return openItemCount("531")+" waiting";if("900".equals(a.code))return distinctLotCount("900")+" tracked";if("831".equals(a.code))return distinctLotCount("831")+" disposed";if("701".equals(a.code)||"702".equals(a.code))return distinctLotCount(a.code)+" sold";if(a.code.startsWith("3"))return lotCount(a.code)+" in stock";return "—";}
    private int distinctLotCount(String code){Set<String> lots=new HashSet<>();for(AccountingCore.Entry e:accountingEntries)if(!e.simulation)for(JsonElement x:e.lines){JsonObject l=x.getAsJsonObject();String lot=FinanceState.str(l,"lotRef");if(code.equals(FinanceState.str(l,"code"))&&!lot.isEmpty())lots.add(lot);}return lots.size();}
    private int openItemCount(String code){Map<String,Long> items=new HashMap<>();for(AccountingCore.Entry e:accountingEntries)if(!e.simulation)for(JsonElement x:e.lines){JsonObject l=x.getAsJsonObject();if(!code.equals(FinanceState.str(l,"code")))continue;String ref=FinanceState.str(l,"subledgerRef");if(ref.isEmpty())ref=e.sourceId==null||e.sourceId.isEmpty()?e.id:e.sourceId;items.put(ref,items.getOrDefault(ref,0L)+num(l,"debit")-num(l,"credit"));}int count=0;for(long n:items.values())if(n!=0)count++;return count;}
    private void accountDetailActions(AccountingCore.Account account){
        String[] labels,routes;String code=account.code;String cls=code.substring(0,1);
        if("411".equals(code)){labels=new String[]{"Buyer statement","Who owes whom"};routes=new String[]{"STATEMENT","ARAP"};}
        else if("401".equals(code)){labels=new String[]{"Supplier statement","Who owes whom"};routes=new String[]{"STATEMENT","ARAP"};}
        else if("471".equals(code)){labels=new String[]{"Who owes whom","Trial balance"};routes=new String[]{"ARAP","TRIAL"};}
        else if("531".equals(code)){labels=new String[]{"Who owes whom","Balance sheet"};routes=new String[]{"ARAP","BS"};}
        else if("900".equals(code)){labels=new String[]{"Lot margin","Trial balance"};routes=new String[]{"MARGIN","TRIAL"};}
        else if("701".equals(code)||"702".equals(code)){labels=new String[]{"Profit & loss","Lot margin"};routes=new String[]{"PL","MARGIN"};}
        else if("831".equals(code)){labels=new String[]{"Profit & loss","Trial balance"};routes=new String[]{"PL","TRIAL"};}
        else if(cls.equals("1")||cls.equals("2")||cls.equals("5")){labels=new String[]{"Balance sheet","Trial balance"};routes=new String[]{"BS","TRIAL"};}
        else if(cls.equals("3")){labels=new String[]{"Lot margin","Balance sheet"};routes=new String[]{"MARGIN","BS"};}
        else if(cls.equals("4")){labels=new String[]{"Who owes whom","Balance sheet"};routes=new String[]{"ARAP","BS"};}
        else if(cls.equals("6")){labels=new String[]{"Profit & loss","Trial balance"};routes=new String[]{"PL","TRIAL"};}
        else if(cls.equals("7")){labels=new String[]{"Profit & loss","Trial balance"};routes=new String[]{"PL","TRIAL"};}
        else{labels=new String[]{"Profit & loss","Trial balance"};routes=new String[]{"PL","TRIAL"};}
        LinearLayout actions=row();actions.setGravity(Gravity.CENTER_VERTICAL);
        for(int i=0;i<2;i++){
            final String route=routes[i];TextView button=accountPillAction(labels[i],i==1,()->{
                if("STATEMENT".equals(route)){showAccountStatement(account);return;}
                if("ARAP".equals(route)){arapReturnAccountCode=account.code;arapInitialSection="401".equals(account.code)?"SUPPLIERS":"BUYERS";}
                else{arapReturnAccountCode="";arapInitialSection="BUYERS";}
                accountingRoute=route;accountingFilter="All";render();
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(60),1);if(i>0)lp.leftMargin=dp(10);actions.addView(button,lp);
        }
        LinearLayout.LayoutParams actionsLp=new LinearLayout.LayoutParams(-1,-2);actionsLp.topMargin=dp(14);content.addView(actions,actionsLp);
    }
    private int positivePartyCount(Map<String,Long> parties){int count=0;for(long amount:parties.values())if(amount>0)count++;return count;}
    private void accountDetailStats(long balance,String side,String detail,String detailValue){LinearLayout stats=row();String[] labels={"Balance","Side",detail};String[] values={FinanceDisplay.money(balance),side,detailValue};for(int i=0;i<3;i++){LinearLayout stat=card(i==0?GREEN:WHITE);stat.setMinimumHeight(dp(56));stat.setPadding(dp(12),dp(6),dp(12),dp(6));stat.addView(label(labels[i],13,i==0?0xffd5ebdf:MUTED,true));stat.addView(label(values[i],16,i==0?WHITE:INK,true));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0)lp.leftMargin=dp(8);stats.addView(stat,lp);}LinearLayout.LayoutParams gridLp=new LinearLayout.LayoutParams(-1,-2);gridLp.topMargin=dp(12);content.addView(stats,gridLp);}
    private int lotCount(String code){Map<String,Long> lots=new HashMap<>();for(AccountingCore.Entry e:accountingEntries)if(!e.simulation)for(JsonElement x:e.lines){JsonObject l=x.getAsJsonObject();String lot=FinanceState.str(l,"lotRef");if(code.equals(FinanceState.str(l,"code"))&&!lot.isEmpty())lots.put(lot,lots.getOrDefault(lot,0L)+num(l,"debit")-num(l,"credit"));}int count=0;for(long balance:lots.values())if(balance!=0)count++;return count;}
    private Map<String,Long> buyerBalances(){Map<String,Long> out=new LinkedHashMap<>();for(JsonObject sale:sales())if(!FinanceDisplay.flag(sale,"isSimulation")){String name=FinanceState.str(sale,"buyerName");long amount=FinanceDisplay.number(sale,"outstanding");out.put(name,out.getOrDefault(name,0L)+amount);}return out;}
    private Map<String,Long> supplierBalances(){Map<String,Long> out=new LinkedHashMap<>();for(AccountingCore.Entry e:accountingEntries)if(!e.simulation)for(JsonElement x:e.lines){JsonObject l=x.getAsJsonObject();if(!"401".equals(FinanceState.str(l,"code")))continue;String ref=FinanceState.str(l,"subledgerRef");if(ref.isEmpty())continue;long amount=num(l,"credit")-num(l,"debit");out.put(ref,out.getOrDefault(ref,0L)+amount);}out.entrySet().removeIf(x->x.getValue()<=0);return out;}
    private void renderAccountSubledger(AccountingCore.Account account,long control){boolean buyers="411".equals(account.code);Map<String,Long> balances=buyers?buyerBalances():supplierBalances();long total=0;for(long value:balances.values())total+=value;LinearLayout section=card(WHITE);LinearLayout title=row();title.setGravity(Gravity.CENTER_VERTICAL);title.addView(label(buyers?"Per buyer":"Per supplier",16,INK,true),new LinearLayout.LayoutParams(0,-2,1));boolean agrees=total==Math.abs(control);title.addView(label(agrees?"Subledger = control ✓":"Data Integrity finding",12,agrees?GREEN:0xffb3402a,true));section.addView(title);if(balances.isEmpty())section.addView(label("No subledger records yet.",13,MUTED,false));else for(Map.Entry<String,Long> x:balances.entrySet()){String name=buyers?x.getKey():supplierDisplayName(x.getKey());LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);line.addView(label(name,13,INK,true),new LinearLayout.LayoutParams(0,-2,1));line.addView(label(FinanceDisplay.money(x.getValue())+" FCFA",13,INK,true));section.addView(line);if(buyers&&x.getValue()>0){for(JsonObject sale:sales())if(name.equals(FinanceState.str(sale,"buyerName"))&&FinanceDisplay.number(sale,"outstanding")>0){section.addView(label(FinanceDisplay.overdueDays(sale)+" days past due · "+shortLot(sale),11,MUTED,false));break;}}}LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);content.addView(section,lp);if(!agrees)content.addView(cardText("Subledger totals do not match account "+account.code+" control. Review the underlying records.",RED));}
    private String supplierDisplayName(String ref){for(AccountingCore.Entry e:accountingEntries)for(JsonElement x:e.lines){JsonObject l=x.getAsJsonObject();if(!"401".equals(FinanceState.str(l,"code"))||!ref.equals(FinanceState.str(l,"subledgerRef")))continue;String n=e.narration;int i=n.lastIndexOf(" · supplier ");if(i>=0&&i+12<n.length())return n.substring(i+12);}return "Supplier · "+ref;}
    private String shortAccountRef(String value){if(value==null||value.trim().isEmpty())return "";String s=value.trim();String[] parts=s.split("-");return "LOT-"+parts[parts.length-1];}
    private void renderAccountMovements(AccountingCore.Account account){LinearLayout section=card(WHITE);LinearLayout title=row();title.setGravity(Gravity.CENTER_VERTICAL);title.addView(label("Movements · newest first",16,INK,true),new LinearLayout.LayoutParams(0,-2,1));TextView seeAll=label("See all",13,GREEN,true);title.addView(seeAll);seeAll.setOnClickListener(v->{accountingFilter="All";accountingRoute="JOURNALS";render();});section.addView(title);List<AccountingCore.Entry> entries=new ArrayList<>(accountingEntries);entries.sort((x,y)->Long.compare(y.date,x.date));int movementCount=0;for(AccountingCore.Entry entry:entries)for(JsonElement el:entry.lines)if(account.code.equals(FinanceState.str(el.getAsJsonObject(),"code")))movementCount++;int count=0;for(AccountingCore.Entry e:entries)for(JsonElement el:e.lines){JsonObject l=el.getAsJsonObject();if(!account.code.equals(FinanceState.str(l,"code")))continue;LinearLayout line=row();line.setGravity(Gravity.TOP);LinearLayout desc=column();String number=e.number==null||e.number.isEmpty()?"Journal entry":e.number;String narration=e.narration==null?"":e.narration.trim();int separator=narration.indexOf(" — ");String eventTitle=separator>=0?narration.substring(0,separator).trim():narration;String detail=separator>=0?narration.substring(separator+3).trim():"";String fullRef=FinanceState.str(l,"lotRef");String ref=shortAccountRef(fullRef);java.util.regex.Matcher titleIds=java.util.regex.Pattern.compile("AFN-[A-Za-z0-9-]+").matcher(eventTitle);StringBuffer shortenedTitle=new StringBuffer();while(titleIds.find())titleIds.appendReplacement(shortenedTitle,java.util.regex.Matcher.quoteReplacement(shortAccountRef(titleIds.group())));titleIds.appendTail(shortenedTitle);eventTitle=shortenedTitle.toString();
            String supplierName="";if(!detail.isEmpty()){List<String> visibleSegments=new ArrayList<>();for(String raw:detail.split(" · ")){String segment=raw.trim();if(segment.isEmpty())continue;if(!fullRef.isEmpty()&&(segment.equals(fullRef)||segment.startsWith("AFN-")))continue;if(segment.startsWith("KOR ")||segment.equalsIgnoreCase("ledger carrying cost"))continue;if(segment.startsWith("Corrected intake QC for "))segment="Corrected intake QC";if(segment.startsWith("supplier ")){supplierName=segment.substring("supplier ".length()).trim();continue;}if(segment.equals(segment.toUpperCase(Locale.ROOT))&&(segment.equals("PREMIUM")||segment.equals("STANDARD")||segment.equals("REJECT")))segment=segment.substring(0,1)+segment.substring(1).toLowerCase(Locale.ROOT);java.util.regex.Matcher weightMatcher=java.util.regex.Pattern.compile("(?<![\\d,])(\\d{4,})(?=\\s*kg\\b)",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(segment);StringBuffer formattedWeight=new StringBuffer();while(weightMatcher.find()){String grouped;try{grouped=String.format(Locale.ROOT,"%,d",Long.parseLong(weightMatcher.group(1)));}catch(Exception ignored){grouped=weightMatcher.group(1);}weightMatcher.appendReplacement(formattedWeight,java.util.regex.Matcher.quoteReplacement(grouped));}weightMatcher.appendTail(formattedWeight);segment=formattedWeight.toString();java.util.regex.Matcher idMatcher=java.util.regex.Pattern.compile("AFN-[A-Za-z0-9-]+").matcher(segment);StringBuffer shortIds=new StringBuffer();while(idMatcher.find())idMatcher.appendReplacement(shortIds,java.util.regex.Matcher.quoteReplacement(shortAccountRef(idMatcher.group())));idMatcher.appendTail(shortIds);segment=shortIds.toString();if(!segment.isEmpty())visibleSegments.add(segment);}if(!ref.isEmpty())visibleSegments.add(0,ref);detail=android.text.TextUtils.join(" · ",visibleSegments);}
            else{java.util.regex.Matcher idMatcher=java.util.regex.Pattern.compile("AFN-[A-Za-z0-9-]+").matcher(eventTitle);StringBuffer shortIds=new StringBuffer();while(idMatcher.find())idMatcher.appendReplacement(shortIds,java.util.regex.Matcher.quoteReplacement(shortAccountRef(idMatcher.group())));idMatcher.appendTail(shortIds);eventTitle=shortIds.toString();if(!ref.isEmpty())detail=ref;}
            TextView titleText=label(number+" · "+eventTitle,13,INK,true);desc.addView(titleText,new LinearLayout.LayoutParams(-1,-2));int movementDetailWidth=Math.round(getResources().getDisplayMetrics().widthPixels*.58f);if(!detail.isEmpty()){TextView detailText=label(detail,11,MUTED,false);desc.addView(detailText,new LinearLayout.LayoutParams(movementDetailWidth,-2));}if(!supplierName.isEmpty()){TextView supplierText=label(supplierName,11,MUTED,false);desc.addView(supplierText,new LinearLayout.LayoutParams(movementDetailWidth,-2));}if(e.simulation){TextView simText=label("SIM · excluded from balance",11,0xff735300,true);desc.addView(simText,new LinearLayout.LayoutParams(-1,-2));}line.addView(desc,new LinearLayout.LayoutParams(0,-2,1));LinearLayout amount=column();amount.setGravity(Gravity.RIGHT);long debit=num(l,"debit"),credit=num(l,"credit");amount.addView(label(e.simulation?"—":(debit>0?"Dr":"Cr"),12,INK,true));amount.addView(label(e.simulation?"—":FinanceDisplay.money(Math.max(debit,credit)),13,INK,true));line.addView(amount);section.addView(line);if(++count<movementCount)section.addView(divider());line.setOnClickListener(v->{selectedEntryId=e.id;accountingRoute="ENTRY";render();});}if(count==0)section.addView(label("No posted movements for this account yet.",13,MUTED,false));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);content.addView(section,lp);}
    private View divider(){View line=new View(this);line.setBackgroundColor(0xffe4dac5);line.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(1)));return line;}
    private TextView accountPillAction(String text,boolean primary,Runnable action){TextView t=label(text,13,primary?WHITE:INK,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(16),dp(10),dp(16));t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(primary?0x22ffffff:0x22000000),bg(primary?GREEN:SAND,32),null));t.setOnClickListener(v->action.run());return t;}
    private void showAccountStatement(AccountingCore.Account account){boolean buyers="411".equals(account.code);Map<String,Long> parties=buyers?buyerBalances():supplierBalances();parties.entrySet().removeIf(entry->entry.getValue()<=0);LocalDate now=LocalDate.now();String period=now.getMonth().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH)+" "+now.getYear();LinearLayout form=column();form.setPadding(dp(8),0,dp(8),0);form.addView(label((buyers?"Buyer":"Supplier")+" statement · "+period,16,INK,true));form.addView(label(account.code+" "+account.label+" · generated from posted entries · SIM excluded",12,MUTED,false));if(parties.isEmpty())form.addView(cardText("No open balances for this account.",WHITE));else for(Map.Entry<String,Long> party:parties.entrySet()){LinearLayout item=card(WHITE);item.addView(label(buyers?party.getKey():supplierDisplayName(party.getKey()),14,INK,true));item.addView(label(FinanceDisplay.money(Math.abs(party.getValue()))+" FCFA · "+(buyers?"receivable":"payable"),13,MUTED,false));form.addView(item);}new MaterialAlertDialogBuilder(this).setTitle((buyers?"Buyer":"Supplier")+" statement").setView(form).setPositiveButton("Done",null).show();}
    private void deactivateAccountWithReason(AccountingCore.Account account){changeAccountActiveWithReason(account,false);}
    private void changeAccountActiveWithReason(AccountingCore.Account account,boolean active){String verb=active?"Reactivate":"Deactivate";LinearLayout form=column();form.setPadding(dp(4),0,dp(4),0);TextView guidance=label("The account stays in history. Posted entries are unchanged. The reason is written to the finance audit trail.",14,MUTED,false);guidance.setPadding(0,0,0,dp(8));form.addView(guidance);EditText reason=input(form,"Reason (required)","",false);reason.setMinLines(2);reason.setGravity(Gravity.TOP|Gravity.START);showForm(verb+" account",form,verb,()->{String why=reason.getText().toString().trim();if(why.isEmpty()){reason.setError("A typed reason is required");return false;}new Thread(()->{try{AccountingCore core=new AccountingCore(this,farm);if(active)core.reactivateAccount(account.code);else core.deactivateAccount(account.code);JsonObject accountRef=new JsonObject();accountRef.addProperty("offerId","ACCOUNT:"+account.code);JsonObject fields=new JsonObject();fields.addProperty("accountCode",account.code);fields.addProperty("accountName",account.name);fields.addProperty("reason",why);new FinanceStore(this,farm).audit("ACCOUNT_"+(active?"REACTIVATED":"DEACTIVATED"),accountRef,fields);runOnUiThread(()->reloadAccounting());}catch(Exception ex){runOnUiThread(()->Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show());}}).start();return true;});}
    private AccountingCore.Account findAccount(String code){for(AccountingCore.Account a:accountingAccounts)if(a.code.equals(code))return a;return null;}
    private void journalsScreen(){
        LinearLayout filters=row();for(String f:new String[]{"All","ACH","VEN","BAN","CAI","OD","OUV","CLO"})filters.addView(chip(f,accountingFilter.equals(f),()->{accountingFilter=f;render();}));content.addView(filters);
        if(accountingEntries.isEmpty()){content.addView(cardText("No data yet · the first operational or manual posting appears here.",WHITE));return;}
        for(AccountingCore.Entry e:accountingEntries){if(!"All".equals(accountingFilter)&&!accountingFilter.equals(e.journal))continue;LinearLayout c=card(WHITE);LinearLayout header=row();header.addView(label(e.narration,15,INK,true),new LinearLayout.LayoutParams(0,-2,1));header.addView(chip(e.manual?"MANUAL · OD":"AUTO · "+e.journal,e.manual,()->{}));c.addView(header);String number=e.number==null||e.number.isEmpty()?"Number pending sync":e.number;c.addView(label(number+" · "+e.journal+" · "+new java.text.SimpleDateFormat("d MMM yyyy",Locale.ENGLISH).format(new Date(e.date)),13,MUTED,false));c.addView(label(FinanceDisplay.money(e.total)+" FCFA · balanced ✓"+(e.simulation?" · SIM · excluded":""),14,MUTED,true));c.setOnClickListener(v->{selectedEntryId=e.id;accountingRoute="ENTRY";render();});content.addView(c);}
    }
    private AccountingCore.Entry findEntry(String id){for(AccountingCore.Entry e:accountingEntries)if(e.id.equals(id))return e;return null;}
    private void entryScreen(){
        AccountingCore.Entry e=findEntry(selectedEntryId);if(e==null){content.addView(cardText("Entry not found.",WHITE));return;}
        String displayNumber=e.number==null||e.number.isEmpty()?"Number pending sync":e.number;LinearLayout hero=card(WHITE);hero.addView(label(e.journal+" · "+displayNumber,20,INK,true));hero.addView(label(e.narration,17,MUTED,true));hero.addView(label(e.manual?"MANUAL · "+e.actor+" ("+e.capacity+")":"Posted automatically · "+e.sourceKind,13,MUTED,false));content.addView(hero);
        long dr=0,cr=0;for(JsonElement el:e.lines){JsonObject l=el.getAsJsonObject();long d=num(l,"debit"),c=num(l,"credit");dr+=d;cr+=c;LinearLayout row=card(WHITE);row.addView(label(FinanceState.str(l,"name")+" · "+FinanceState.str(l,"code"),16,INK,true));row.addView(label(FinanceState.str(l,"label"),13,MUTED,false));row.addView(label("Debit  "+(d==0?"—":FinanceDisplay.money(d))+"      Credit  "+(c==0?"—":FinanceDisplay.money(c))+" FCFA",14,MUTED,true));content.addView(row);}
        content.addView(cardText("Total debits "+FinanceDisplay.money(dr)+" · total credits "+FinanceDisplay.money(cr)+" · "+(dr==cr?"Balanced — debits equal credits.":"Data integrity finding: totals differ."),dr==cr?0xffe0efe5:RED));
        if(!e.reversesId.isEmpty())content.addView(cardText("Reversal of "+e.reversesId+" · "+e.reason,AMBER));
        if(chief()&&e.reversesId.isEmpty())content.addView(action("Reverse entry",()->reverseEntryDialog(e)));
    }
    private void reverseEntryDialog(AccountingCore.Entry original){EditText reason=new EditText(this);reason.setHint("Why is this entry being reversed? (required)");reason.setMinLines(3);reason.setGravity(Gravity.TOP);reason.setBackground(inputSurface());reason.setPadding(dp(14),dp(10),dp(14),dp(10));new MaterialAlertDialogBuilder(this).setTitle("Reverse "+original.number).setMessage("The original remains in the journal. A mirror entry is added with your typed reason.").setView(reason).setNegativeButton("Cancel",null).setPositiveButton("Record reversal",(d,w)->{String why=reason.getText().toString().trim();if(why.isEmpty()){Toast.makeText(this,"A reason is required",Toast.LENGTH_LONG).show();return;}AccountingCore.Entry reversal=new AccountingCore.Entry();reversal.journal=original.journal;reversal.date=System.currentTimeMillis();reversal.sourceId="REVERSAL:"+original.id;reversal.sourceKind="REVERSAL";reversal.reversesId=original.id;reversal.reason=why;reversal.narration="Reversal of "+original.number+" — "+why;reversal.simulation=original.simulation;for(JsonElement item:original.lines){JsonObject old=item.getAsJsonObject();JsonObject l=old.deepCopy();long dr=num(old,"debit"),cr=num(old,"credit");l.addProperty("debit",cr);l.addProperty("credit",dr);reversal.lines.add(l);}new Thread(()->{try{new AccountingCore(this,farm).post(reversal);runOnUiThread(()->reloadAccounting());}catch(Exception ex){runOnUiThread(()->Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show());}}).start();}).show();}
    private void statementScreen(String kind){
        String title="TRIAL".equals(kind)?"Trial balance":"PL".equals(kind)?"Profit & loss":"Balance sheet";heading(content,title+" · January 2027 · Open · Provisional");
        Map<String,Long> sums=new TreeMap<>();long debits=0,credits=0;for(AccountingCore.Entry e:accountingEntries)if(!e.simulation)for(JsonElement el:e.lines){JsonObject l=el.getAsJsonObject();String code=FinanceState.str(l,"code");long d=num(l,"debit"),c=num(l,"credit");sums.put(code,sums.getOrDefault(code,0L)+d-c);debits+=d;credits+=c;}
        if(accountingEntries.isEmpty()){content.addView(cardText("No data yet · statements appear when Farm OS posts the first journal entry.",WHITE));return;}
        if("TRIAL".equals(kind)){for(AccountingCore.Account a:accountingAccounts){long b=sums.getOrDefault(a.code,0L);if(b==0&& !"471".equals(a.code))continue;statementLine(a.name,a.code+" · "+a.label,b>0?FinanceDisplay.money(b):"—",b<0?FinanceDisplay.money(-b):"—");}content.addView(cardText(debits==credits?"Balanced — total debits equal total credits · "+FinanceDisplay.money(debits)+" FCFA each side":"Not balanced — difference "+FinanceDisplay.money(Math.abs(debits-credits))+" FCFA · Data Integrity finding",debits==credits?0xffe0efe5:RED));}
        else if("PL".equals(kind)){long revenue=0,costs=0;for(AccountingCore.Account a:accountingAccounts){long b=sums.getOrDefault(a.code,0L);if(a.code.startsWith("7"))revenue-=b;if(a.code.startsWith("6"))costs+=b;}statementLine("Sales income","Class 7 · SYSCOHADA",FinanceDisplay.money(revenue),"—");statementLine("Costs","Class 6 · SYSCOHADA","—",FinanceDisplay.money(costs));long result=revenue-costs;content.addView(cardText("Result for January · "+signed(result)+" FCFA · provisional",result>=0?0xffe0efe5:RED));}
        else {long assets=0,liabilities=0;for(AccountingCore.Account a:accountingAccounts){long b=sums.getOrDefault(a.code,0L);if(a.code.startsWith("1")||a.code.startsWith("4")&&b<0)liabilities+=Math.abs(b);else if(a.code.startsWith("2")||a.code.startsWith("3")||a.code.startsWith("4")||a.code.startsWith("5"))assets+=b;}statementLine("What we own","Assets",FinanceDisplay.money(assets),"—");statementLine("What we owe & what is ours","Liabilities + equity",FinanceDisplay.money(liabilities),"—");content.addView(cardText("Balances · generated from posted journal lines. SIM excluded.",WHITE));}
        TextView export=action("Export PDF",()->exportAccountingPdf(title));content.addView(export);
    }
    private void statementLine(String title,String sub,String debit,String credit){LinearLayout c=card(WHITE);c.addView(label(title,15,INK,true));c.addView(label(sub,12,MUTED,false));c.addView(label("Debit  "+debit+"     Credit  "+credit,14,MUTED,true));content.addView(c);}
    private void marginScreen(){
        heading(content,"Lot margin · per lot, not blended");List<JsonObject> rows=sales();
        if(rows.isEmpty()){content.addView(cardText("No data yet · sale lots appear here when their cost and invoice are posted.",WHITE));return;}
        for(JsonObject sale:rows){
            boolean sim=FinanceDisplay.flag(sale,"isSimulation");long revenue=FinanceDisplay.number(sale,"totalFcfa"),cost=0;Set<String> lotIds=new LinkedHashSet<>();List<String> shortIds=new ArrayList<>();
            for(JsonElement batchEl:FinanceDisplay.array(sale,"batches"))if(batchEl.isJsonObject()){
                JsonObject batch=batchEl.getAsJsonObject();String id=FinanceState.str(batch,"batchId");if(id.isEmpty()||!lotIds.add(id))continue;
                String[] parts=id.split("-");shortIds.add(parts.length>2?"LOT-"+parts[parts.length-1]:id);
            }
            String lotLabel=shortIds.isEmpty()?shortLot(sale):android.text.TextUtils.join(" · ",shortIds);
            for(AccountingCore.Entry entry:accountingEntries)if(entry.simulation==sim)for(JsonElement item:entry.lines){
                JsonObject line=item.getAsJsonObject();String code=FinanceState.str(line,"code");
                if(lotIds.contains(FinanceState.str(line,"lotRef"))&&("603".equals(code)||"736".equals(code)))cost+=num(line,"debit")-num(line,"credit");
            }
            LinearLayout c=card(WHITE);c.addView(label(lotLabel+" · "+FinanceState.str(sale,"buyerName"),16,INK,true));
            if(sim)c.addView(detailPill("SIM · excluded from totals",0xff735300,AMBER,false));
            c.addView(label("Sale revenue · "+FinanceDisplay.money(revenue)+" FCFA",14,MUTED,false));
            if(cost>0){
                long margin=revenue-cost;double weight=saleWeightKg(sale);
                c.addView(label("Lot cost · "+signed(-cost)+" FCFA",14,MUTED,false));
                c.addView(label("Margin "+signed(margin)+" FCFA",16,margin>=0?GREEN:0xffb3402a,true));
                if(weight>0){String rate=signed(Math.round(margin/weight))+" FCFA/kg";String share=revenue>0?String.format(Locale.ROOT," · %.1f%% of sales",margin*100.0/revenue):"";c.addView(label(rate+share,13,margin>=0?MUTED:0xffb3402a,true));}
            }else c.addView(label("Lot cost not posted yet · no margin claimed",13,MUTED,true));
            content.addView(c);
        }
    }
    private double saleWeightKg(JsonObject sale){
        try{double total=sale.has("totalWeightKg")?sale.get("totalWeightKg").getAsDouble():0;if(total>0)return total;}catch(Exception ignored){}
        double weight=0;for(JsonElement batchEl:FinanceDisplay.array(sale,"batches"))if(batchEl.isJsonObject()){
            JsonObject batch=batchEl.getAsJsonObject();boolean found=false;
            for(String key:new String[]{"saleWeightKg","packedWeightKg","weightKg","rawWeightKg"})try{double value=batch.has(key)?batch.get(key).getAsDouble():0;if(value>0){weight+=value;found=true;break;}}catch(Exception ignored){}
            if(!found)continue;
        }return weight;
    }
    private void arapScreen(){
        heading(content,"Who owes whom");
        if("SUPPLIERS".equals(arapInitialSection)){renderSupplierAgingSection();renderBuyerAgingSection();}
        else{renderBuyerAgingSection();renderSupplierAgingSection();}
        Map<String,Long> held=buyerCreditHeldBalances();if(!held.isEmpty()){
            LinearLayout credits=card(AMBER);credits.addView(label("Buyer credit held · 419 Clients créditeurs",15,INK,true));
            for(Map.Entry<String,Long> item:held.entrySet())credits.addView(label(item.getKey()+" · "+FinanceDisplay.money(item.getValue())+" FCFA held",13,MUTED,true));
            content.addView(credits);
        }
        content.addView(cardText("SIM receivables and payables are excluded from both ageing totals.",AMBER));
    }
    private void renderBuyerAgingSection(){
        long control=Math.abs(ledgerBalance("411"));long total=0;Map<String,Long> balances=buyerBalances();for(long value:balances.values())if(value>0)total+=value;
        LinearLayout section=card(WHITE);LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label("Buyers owe us · 411",15,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        head.addView(label(FinanceDisplay.money(control)+" FCFA",14,MUTED,true));section.addView(head);
        boolean agrees=total==control;section.addView(label(agrees?"Subledger = control ✓":"Data Integrity finding · buyer detail does not equal 411 control",12,agrees?GREEN:0xffb3402a,true));
        String[] names={"Not due yet","1–30 days past due","31–60 days past due","Over 60 days past due"};long[] amounts=new long[4];List<List<JsonObject>> groups=new ArrayList<>();for(int i=0;i<4;i++)groups.add(new ArrayList<>());
        for(JsonObject sale:sales())if(!FinanceDisplay.flag(sale,"isSimulation")){long amount=FinanceDisplay.number(sale,"outstanding");if(amount<=0)continue;long age=FinanceDisplay.overdueDays(sale);int bucket=age<=0?0:age<=30?1:age<=60?2:3;amounts[bucket]+=amount;groups.get(bucket).add(sale);}
        for(int i=0;i<4;i++){
            LinearLayout bucket=row();bucket.setGravity(Gravity.CENTER_VERTICAL);bucket.setPadding(0,dp(8),0,dp(4));
            bucket.addView(label(names[i],13,MUTED,true),new LinearLayout.LayoutParams(0,-2,1));bucket.addView(label(FinanceDisplay.money(amounts[i])+" FCFA",13,INK,true));section.addView(bucket);
            if(groups.get(i).isEmpty())section.addView(label("No balances in this bucket.",12,MUTED,false));
            else for(JsonObject sale:groups.get(i)){long age=FinanceDisplay.overdueDays(sale);String ageText=age<=0?"not due yet":age+" days past due";section.addView(label(FinanceState.str(sale,"buyerName")+" · "+FinanceDisplay.money(FinanceDisplay.number(sale,"outstanding"))+" FCFA · "+ageText,12,INK,false));}
        }
        content.addView(section);
    }
    private static final class SupplierAgeLine {long date,amount;String lotRef;SupplierAgeLine(long date,long amount,String lotRef){this.date=date;this.amount=amount;this.lotRef=lotRef;}}
    private static final class SupplierAging {final long[] totals=new long[4];final List<Map<String,Long>> bySupplier=new ArrayList<>();final Map<String,Integer> oldestDays=new HashMap<>();long undated;SupplierAging(){for(int i=0;i<4;i++)bySupplier.add(new LinkedHashMap<>());}}
    private SupplierAging supplierAging(){
        List<AccountingCore.Entry> entries=new ArrayList<>(accountingEntries);entries.sort(Comparator.comparingLong(e->e.date));Map<String,List<SupplierAgeLine>> open=new LinkedHashMap<>();
        for(AccountingCore.Entry entry:entries)if(!entry.simulation)for(JsonElement item:entry.lines){JsonObject line=item.getAsJsonObject();if(!"401".equals(FinanceState.str(line,"code")))continue;String ref=FinanceState.str(line,"subledgerRef");if(ref.isEmpty())continue;long delta=num(line,"credit")-num(line,"debit");if(delta==0)continue;
            List<SupplierAgeLine> lines=open.computeIfAbsent(ref,k->new ArrayList<>());
            if(delta>0){boolean intake=entry.sourceKind!=null&&entry.sourceKind.startsWith("INTAKE");lines.add(new SupplierAgeLine(intake?entry.date:0,delta,FinanceState.str(line,"lotRef")));}
            else{long reduction=-delta;String lot=FinanceState.str(line,"lotRef");for(int pass=0;pass<2&&reduction>0;pass++)for(SupplierAgeLine agingLine:lines){if(agingLine.amount<=0)continue;if(pass==0&&!lot.isEmpty()&&!lot.equals(agingLine.lotRef))continue;if(pass==0&&lot.isEmpty())continue;long used=Math.min(reduction,agingLine.amount);agingLine.amount-=used;reduction-=used;if(reduction==0)break;}if(reduction>0)for(SupplierAgeLine agingLine:lines){if(agingLine.amount<=0)continue;long used=Math.min(reduction,agingLine.amount);agingLine.amount-=used;reduction-=used;if(reduction==0)break;}}
        }
        SupplierAging result=new SupplierAging();LocalDate today=LocalDate.now();
        for(Map.Entry<String,List<SupplierAgeLine>> supplier:open.entrySet())for(SupplierAgeLine line:supplier.getValue())if(line.amount>0){
            if(line.date<=0){result.undated+=line.amount;continue;}
            LocalDate delivery=java.time.Instant.ofEpochMilli(line.date).atZone(java.time.ZoneId.systemDefault()).toLocalDate();long days=Math.max(0,java.time.temporal.ChronoUnit.DAYS.between(delivery,today));int bucket=days<=30?0:days<=60?1:days<=90?2:3;
            result.totals[bucket]+=line.amount;Map<String,Long> map=result.bySupplier.get(bucket);map.put(supplier.getKey(),map.getOrDefault(supplier.getKey(),0L)+line.amount);result.oldestDays.put(supplier.getKey(),Math.max(result.oldestDays.getOrDefault(supplier.getKey(),0),Math.toIntExact(Math.min(days,Integer.MAX_VALUE))));
        }return result;
    }
    private void renderSupplierAgingSection(){
        Map<String,Long> balances=supplierBalances();long total=0;for(long amount:balances.values())total+=amount;long control=Math.abs(ledgerBalance("401"));SupplierAging aging=supplierAging();
        LinearLayout section=card(WHITE);LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);head.addView(label("We owe suppliers · 401",15,INK,true),new LinearLayout.LayoutParams(0,-2,1));head.addView(label(FinanceDisplay.money(control)+" FCFA",14,MUTED,true));section.addView(head);
        boolean agrees=total==control;section.addView(label(agrees?"Subledger = control ✓":"Data Integrity finding · supplier detail does not equal 401 control",12,agrees?GREEN:0xffb3402a,true));
        section.addView(label("Aged from delivery date until payment terms are recorded.",12,MUTED,false));
        if(balances.isEmpty())section.addView(label("No supplier balances are currently owed.",13,MUTED,false));
        else for(Map.Entry<String,Long> supplier:balances.entrySet()){int oldest=aging.oldestDays.getOrDefault(supplier.getKey(),-1);String age=oldest<0?"delivery date unavailable":"oldest "+oldest+" days since delivery";section.addView(label(supplierDisplayName(supplier.getKey())+" · "+FinanceDisplay.money(supplier.getValue())+" FCFA · "+age,12,INK,false));}
        String[] buckets={"0–30 days since delivery","31–60 days since delivery","61–90 days since delivery","Over 90 days since delivery"};
        for(int i=0;i<4;i++){section.addView(label(buckets[i]+" · "+FinanceDisplay.money(aging.totals[i])+" FCFA",13,MUTED,true));Map<String,Long> parties=aging.bySupplier.get(i);if(parties.isEmpty())section.addView(label("No balances in this bucket.",12,MUTED,false));else for(Map.Entry<String,Long> party:parties.entrySet())section.addView(label(supplierDisplayName(party.getKey())+" · "+FinanceDisplay.money(party.getValue())+" FCFA · oldest "+aging.oldestDays.getOrDefault(party.getKey(),0)+" days",12,INK,false));}
        if(aging.undated>0)section.addView(label("Delivery date unavailable · "+FinanceDisplay.money(aging.undated)+" FCFA",12,MUTED,true));
        content.addView(section);content.addView(cardText("Supplier payment recording is reserved for F4.",AMBER));
    }
    private Map<String,Long> buyerCreditHeldBalances(){Map<String,Long> held=new LinkedHashMap<>();for(AccountingCore.Entry entry:accountingEntries)if(!entry.simulation)for(JsonElement item:entry.lines){JsonObject line=item.getAsJsonObject();if(!"419".equals(FinanceState.str(line,"code")))continue;String ref=FinanceState.str(line,"subledgerRef");if(ref.isEmpty()){String label=FinanceState.str(line,"label");int divider=label.indexOf('·');ref=divider>=0?label.substring(divider+1).trim():label;}if(ref.isEmpty())ref="Buyer";long amount=num(line,"credit")-num(line,"debit");held.put(ref,held.getOrDefault(ref,0L)+amount);}held.entrySet().removeIf(entry->entry.getValue()<=0);return held;}
    private void exportAccountingPdf(String title){
        try{android.graphics.pdf.PdfDocument doc=new android.graphics.pdf.PdfDocument();android.graphics.pdf.PdfDocument.PageInfo info=new android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,1).create();android.graphics.pdf.PdfDocument.Page page=doc.startPage(info);android.graphics.Canvas canvas=page.getCanvas();android.graphics.Paint paint=new android.graphics.Paint(3);paint.setColor(INK);paint.setTextSize(22);canvas.drawText(title,42,54,paint);paint.setTextSize(11);canvas.drawText("AfriNuts Farm OS · January 2027 · SIM excluded",42,78,paint);int y=110;for(AccountingCore.Account a:accountingAccounts){if(y>795)break;long b=ledgerBalance(a.code);if(b==0)continue;canvas.drawText(a.code+" · "+a.name,42,y,paint);canvas.drawText(FinanceDisplay.money(Math.abs(b))+" "+(b>0?"debit":"credit"),400,y,paint);y+=22;}doc.finishPage(page);java.io.File file=new java.io.File(getCacheDir(),"finance-"+title.toLowerCase(Locale.ROOT).replace(' ','-')+".pdf");try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){doc.writeTo(out);}doc.close();android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",file);startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Share accounting statement"));}catch(Exception e){Toast.makeText(this,"Could not export statement",Toast.LENGTH_LONG).show();}
    }
    private void newAccountDialog(){
        LinearLayout form=column();form.setPadding(dp(8),0,dp(8),0);
        LinearLayout badges=row();badges.setGravity(Gravity.CENTER_VERTICAL);TextView manual=label("MANUAL · TYPED BY HAND",11,0xff735300,true);manual.setBackground(bg(AMBER,24));manual.setPadding(dp(12),dp(6),dp(12),dp(6));badges.addView(manual);TextView chiefOnly=label("CHIEF ONLY",11,0xff735300,true);chiefOnly.setBackground(bg(AMBER,24));chiefOnly.setPadding(dp(12),dp(6),dp(12),dp(6));LinearLayout.LayoutParams chiefLp=new LinearLayout.LayoutParams(-2,-2);chiefLp.leftMargin=dp(8);badges.addView(chiefOnly,chiefLp);LinearLayout.LayoutParams badgesLp=new LinearLayout.LayoutParams(-1,-2);badgesLp.bottomMargin=dp(14);form.addView(badges,badgesLp);
        FrameLayout explanation=new FrameLayout(this);explanation.setMinimumHeight(dp(120));explanation.setBackground(bg(0xfff6f1e7,18));((GradientDrawable)explanation.getBackground()).setStroke(dp(1),0xffe9e1cf);TextView explanationText=label("Farm OS auto-writes journal entries to accounts that already exist. A new account is created here, by a chief, and nowhere else.",16,0xff3d3a35,true);explanationText.setGravity(Gravity.CENTER_VERTICAL);explanationText.setPadding(dp(16),dp(12),dp(16),dp(12));explanation.addView(explanationText,new FrameLayout.LayoutParams(-1,-1));LinearLayout.LayoutParams explanationLp=new LinearLayout.LayoutParams(-1,-2);explanationLp.bottomMargin=dp(12);form.addView(explanation,explanationLp);
        EditText code=input(form,"Account code","",true),name=input(form,"Plain name — what the team calls it","",false),labelInput=input(form,"French label — SYSCOHADA", "",false);Spinner type=new Spinner(this);String[] types={"1 · Money put in & borrowed","2 · Fixed assets","3 · Stock","4 · Who owes whom","5 · Bank & cash","6 · Costs","7 · Sales income","8 · Other income/expenses (HAO)","9 · Per-lot tracking"};stylePicker(type,Arrays.asList(types));field(form,"Type",type);Spinner parent=new Spinner(this);List<String> parentChoices=new ArrayList<>();parentChoices.add("No parent account");for(AccountingCore.Account a:accountingAccounts)parentChoices.add(a.code+" · "+a.name);stylePicker(parent,parentChoices);field(form,"Parent account",parent);
        FrameLayout preview=new FrameLayout(this);preview.setBackground(bg(0xfffbf8f1,18));((GradientDrawable)preview.getBackground()).setStroke(dp(1),0xffe9e1cf);LinearLayout previewBody=column();previewBody.setPadding(dp(16),dp(12),dp(16),dp(12));preview.addView(previewBody,new FrameLayout.LayoutParams(-1,-2));previewBody.addView(label("HOW IT WILL READ IN THE CHART",11,MUTED,true));TextView previewName=label("New account",16,INK,true);previewBody.addView(previewName);TextView previewMeta=label("Code · SYSCOHADA label",13,MUTED,false);previewBody.addView(previewMeta);TextView previewParent=label("No parent account · balance 0",12,MUTED,false);previewBody.addView(previewParent);LinearLayout.LayoutParams previewLp=new LinearLayout.LayoutParams(-1,-2);previewLp.topMargin=dp(14);form.addView(preview,previewLp);
        Runnable updatePreview=()->{String accountName=name.getText().toString().trim();String accountCode=code.getText().toString().trim();String french=labelInput.getText().toString().trim();String parentText=String.valueOf(parent.getSelectedItem());previewName.setText(accountName.isEmpty()?"New account":accountName);previewMeta.setText((accountCode.isEmpty()?"Code":accountCode)+" · "+(french.isEmpty()?"SYSCOHADA label":french));previewParent.setText(("No parent account".equals(parentText)?"No parent account":"under "+parentText)+" · balance 0");};
        android.text.TextWatcher previewWatcher=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){updatePreview.run();}public void afterTextChanged(android.text.Editable e){}};code.addTextChangedListener(previewWatcher);name.addTextChangedListener(previewWatcher);labelInput.addTextChangedListener(previewWatcher);parent.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){updatePreview.run();}});updatePreview.run();
        showForm("New account",form,"Add account",()->{
            try{String cls=String.valueOf(type.getSelectedItem()).substring(0,1);String parentValue=String.valueOf(parent.getSelectedItem());String parentCode="No parent account".equals(parentValue)?"":parentValue.split(" · ",2)[0];AccountingCore.Account a=new AccountingCore.Account(code.getText().toString().trim(),name.getText().toString().trim(),labelInput.getText().toString().trim(),types[type.getSelectedItemPosition()].substring(4),cls,parentCode);new Thread(()->{try{new AccountingCore(this,farm).saveAccount(a,true);runOnUiThread(()->reloadAccounting());}catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show());}}).start();return true;}catch(Exception e){Toast.makeText(this,"Check account fields",Toast.LENGTH_LONG).show();return false;}
        },false);
    }
    private void manualJournalDialog(){
        if(!chief())return;List<AccountingCore.Account> active=new ArrayList<>();for(AccountingCore.Account a:accountingAccounts)if(a.active)active.add(a);if(active.size()<2){Toast.makeText(this,"Chart accounts are not loaded",Toast.LENGTH_LONG).show();return;}
        LinearLayout form=column();form.setPadding(dp(6),0,dp(6),0);TextView date=label("Date · "+displayDate(LocalDate.now())+"   ▾",15,INK,true);date.setTag(LocalDate.now().toString());form.addView(date);date.setOnClickListener(v->{LocalDate x=LocalDate.parse(String.valueOf(date.getTag()));new DatePickerDialog(this,(p,y,m,d)->{LocalDate selected=LocalDate.of(y,m+1,d);date.setTag(selected.toString());date.setText("Date · "+displayDate(selected)+"   ▾");},x.getYear(),x.getMonthValue()-1,x.getDayOfMonth()).show();});
        EditText reason=input(form,"Reason — required","",false);LinearLayout box=column();form.addView(box);TextView totals=label("Debits 0 · Credits 0 · Difference 0",14,MUTED,true);form.addView(totals);List<ManualLine> lines=new ArrayList<>();
        Runnable[] recalc={null},validateRef={()->{}};recalc[0]=()->{long dr=0,cr=0;for(ManualLine l:lines){dr+=parseAmount(l.debit.getText().toString());cr+=parseAmount(l.credit.getText().toString());}long diff=Math.abs(dr-cr);totals.setText("Debits "+FinanceDisplay.money(dr)+" · Credits "+FinanceDisplay.money(cr)+" · "+(diff==0?"Balanced ✓":(dr>cr?"Credits are "+FinanceDisplay.money(diff)+" FCFA short":"Debits are "+FinanceDisplay.money(diff)+" FCFA short")));totals.setTextColor(diff==0?GREEN:0xffb3402a);};
        Runnable addLine=()->{ManualLine l=new ManualLine();l.box=column();LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);TextView title=label("Line "+(lines.size()+1)+" · Account",14,MUTED,true);head.addView(title,new LinearLayout.LayoutParams(0,-2,1));TextView remove=label("Remove",12,0xffb3402a,true);head.addView(remove);l.box.addView(head);l.account=new Spinner(this);List<String> choices=new ArrayList<>();for(AccountingCore.Account a:active)choices.add(a.name+" · "+a.code+" · "+a.label);l.account.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,choices));l.box.addView(l.account);l.debit=input(l.box,"Debit FCFA","",true);l.credit=input(l.box,"Credit FCFA","",true);l.subledger=input(l.box,"Buyer / supplier reference (401 or 411)","",false);l.lot=input(l.box,"Lot reference (stock accounts)","",false);box.addView(l.box);lines.add(l);android.text.TextWatcher w=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){recalc[0].run();validateRef[0].run();}public void afterTextChanged(android.text.Editable e){}};l.debit.addTextChangedListener(w);l.credit.addTextChangedListener(w);l.subledger.addTextChangedListener(w);l.lot.addTextChangedListener(w);l.account.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){validateRef[0].run();}});remove.setOnClickListener(v->{if(lines.size()<=2)return;lines.remove(l);box.removeView(l.box);for(int i=0;i<lines.size();i++)((TextView)((LinearLayout)lines.get(i).box.getChildAt(0)).getChildAt(0)).setText("Line "+(i+1)+" · Account");recalc[0].run();validateRef[0].run();});};addLine.run();addLine.run();
        TextView add=label("+ Add line",15,GREEN,true);add.setPadding(0,dp(10),0,dp(10));add.setOnClickListener(v->addLine.run());form.addView(add);
        androidx.appcompat.app.AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle("Manual journal entry · OD · CHIEF ONLY").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Post entry",null).create();dialog.setOnShowListener(d->{Button post=dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE);post.setEnabled(false);Runnable validate=()->{long dr=0,cr=0;boolean valid=true;for(ManualLine l:lines){long x=parseAmount(l.debit.getText().toString()),y=parseAmount(l.credit.getText().toString());dr+=x;cr+=y;String code=active.get(l.account.getSelectedItemPosition()).code;if((x>0)==(y>0)||(("401".equals(code)||"411".equals(code))&&l.subledger.getText().toString().trim().isEmpty())||((code.equals("311")||code.equals("321")||code.equals("331")||code.equals("361"))&&l.lot.getText().toString().trim().isEmpty()))valid=false;}post.setEnabled(valid&&dr>0&&dr==cr&&!reason.getText().toString().trim().isEmpty());};validateRef[0]=validate;android.text.TextWatcher watch=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){recalc[0].run();validate.run();}public void afterTextChanged(android.text.Editable e){}};reason.addTextChangedListener(watch);post.setOnClickListener(v->{try{AccountingCore.Entry entry=new AccountingCore.Entry();entry.journal="OD";entry.narration=reason.getText().toString().trim();entry.date=LocalDate.parse(String.valueOf(date.getTag())).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();for(ManualLine l:lines){AccountingCore.Account a=active.get(l.account.getSelectedItemPosition());JsonObject row=new JsonObject();row.addProperty("code",a.code);row.addProperty("name",a.name);row.addProperty("label",a.label);row.addProperty("debit",parseAmount(l.debit.getText().toString()));row.addProperty("credit",parseAmount(l.credit.getText().toString()));row.addProperty("subledgerRef",l.subledger.getText().toString().trim());row.addProperty("lotRef",l.lot.getText().toString().trim());entry.lines.add(row);}new Thread(()->{try{new AccountingCore(this,farm).post(entry);runOnUiThread(()->reloadAccounting());}catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show());}}).start();dialog.dismiss();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}});validate.run();});dialog.show();
    }
    private long parseAmount(String s){try{return Long.parseLong(s.replaceAll("[^0-9]",""));}catch(Exception e){return 0;}}
    private void reloadAccounting(){new Thread(()->{AccountingCore core=new AccountingCore(this,farm);core.seedChart();List<AccountingCore.Account> aa=core.accounts(true);List<AccountingCore.Entry> ee=core.entries(true);runOnUiThread(()->{accountingAccounts.clear();accountingAccounts.addAll(aa);accountingEntries.clear();accountingEntries.addAll(ee);render();});}).start();}
    private void postSalesToLedger(AccountingCore core,JsonArray saleRows){
        if(saleRows==null)return;
        for(JsonElement element:saleRows){if(!element.isJsonObject())continue;JsonObject sale=element.getAsJsonObject();String saleId=FinanceState.str(sale,"offerId");if(saleId.isEmpty())continue;
            boolean sim=FinanceDisplay.flag(sale,"isSimulation");String buyer=FinanceState.str(sale,"buyerName");String lot=shortLot(sale);long total=FinanceDisplay.number(sale,"totalFcfa");
            String invoice=FinanceState.str(sale,"invoiceNumber");
            if(!invoice.isEmpty()&&total>0){AccountingCore.Entry e=new AccountingCore.Entry();e.journal="VEN";e.date=FinanceDisplay.number(sale,"invoiceAt");if(e.date<=0)e.date=System.currentTimeMillis();e.sourceId="SALE_INVOICE:"+saleId;e.sourceKind="SALE_INVOICE";e.simulation=sim;e.narration="Sale invoiced — "+buyer+" — "+lot;
                String revenueCode=product(sale).toLowerCase(Locale.ROOT).contains("kernel")?"702":"701";String revenueName="702".equals(revenueCode)?"Kernel sales":"Raw cashew sales";String revenueLabel="702".equals(revenueCode)?"Ventes de produits finis":"Ventes de marchandises";
                e.lines.add(ledgerLine("411","Buyers who owe us","Clients · "+buyer,total,0,lot));e.lines.add(ledgerLine(revenueCode,revenueName,revenueLabel,0,total,lot));core.postAutomatic(e);}
            List<JsonObject> events=new ArrayList<>();for(JsonElement ev:FinanceDisplay.array(sale,"events"))if(ev.isJsonObject())events.add(ev.getAsJsonObject());events.sort(Comparator.comparingLong(x->FinanceDisplay.number(x,"createdAt")));
            long netRecorded=0;Map<String,AccountingCore.Entry> posted=new HashMap<>();
            for(JsonObject event:events){String kind=FinanceState.str(event,"kind"),eventId=FinanceState.str(event,"id");if(eventId.isEmpty())continue;
                if("RECEIPT".equals(kind)){long amount=FinanceDisplay.number(event,"amountFcfa");if(amount<=0)continue;long ar=Math.min(amount,Math.max(0,total-netRecorded)),over=amount-ar;AccountingCore.Entry e=new AccountingCore.Entry();e.journal="BAN";e.date=ledgerDate(event,"valueDate");e.sourceId="RECEIPT:"+eventId;e.sourceKind="RECEIPT";e.simulation=sim;e.narration="Receipt recorded — "+buyer+" — bank ref "+FinanceState.str(event,"bankReference");
                    e.lines.add(ledgerLine("521","Bank","Banques · "+FinanceState.str(event,"bankReference"),amount,0,lot));if(ar>0)e.lines.add(ledgerLine("411","Buyers who owe us","Clients · "+buyer,0,ar,lot));if(over>0)e.lines.add(ledgerLine("419","Buyer credit held","Clients créditeurs · "+buyer,0,over,lot));core.postAutomatic(e);netRecorded+=amount;posted.put(eventId,e);
                } else if("RECEIPT_REVERSAL".equals(kind)){String ref=FinanceState.str(event,"reversesId");long amount=FinanceDisplay.number(event,"reversedAmountFcfa");if(amount<=0)continue;AccountingCore.Entry e=new AccountingCore.Entry();e.journal="BAN";e.date=ledgerDate(event,"valueDate");e.sourceId="RECEIPT_REVERSAL:"+eventId;e.sourceKind="RECEIPT_REVERSAL";e.simulation=sim;e.reversesId=ref;e.reason=FinanceState.str(event,"reason");e.narration="Receipt reversal — "+buyer+" — "+e.reason;e.lines.add(ledgerLine("411","Buyers who owe us","Clients · "+buyer,amount,0,lot));e.lines.add(ledgerLine("521","Bank","Banques",0,amount,lot));core.postAutomatic(e);netRecorded=Math.max(0,netRecorded-amount);}
            }
            long dispatched=FinanceDisplay.number(sale,"dispatchedAt");
            if(dispatched>0){JsonArray parts=FinanceDisplay.array(sale,"batches");if(parts.size()==0)accountingAttention.add("Dispatched sale "+lot+" has no carrying-cost lot details in ledger.");
                for(JsonElement partEl:parts){if(!partEl.isJsonObject())continue;JsonObject part=partEl.getAsJsonObject();String batchId=FinanceState.str(part,"batchId");if(batchId.isEmpty())continue;
                    QualityBatchEntity batch=AppDatabase.getInstance(this).qualityBatchDao().getBatchByNumber(batchId);boolean kernel=FinanceDisplay.flag(part,"packed")||"KERNEL".equalsIgnoreCase(FinanceState.str(part,"productType"))||(batch!=null&&batch.isKernel());String stock=kernel?"361":"311";long available=core.lotBalance(stock,batchId);if(available<=0){accountingAttention.add("Lot "+batchId+" dispatched with no carrying cost in ledger.");continue;}
                    double remainingWeight=batch==null?0:batch.getWeightKg();if(batch!=null&&batch.getPurchaseAmountFcfa()>0&&batch.getWeightKg()>0){double carryingRate=(double)batch.getPurchaseAmountFcfa()/batch.getWeightKg();if(carryingRate>0)remainingWeight=(double)available/carryingRate;}double dispatchWeight=0;for(String key:new String[]{"saleWeightKg","packedWeightKg","weightKg","rawWeightKg"}){try{if(part.has(key)&&part.get(key).getAsDouble()>0){dispatchWeight=part.get(key).getAsDouble();break;}}catch(Exception ignored){}}
                    long cost=remainingWeight>0&&dispatchWeight>0&&dispatchWeight<remainingWeight?Math.min(available,Math.round(available*dispatchWeight/remainingWeight)):available;
                    AccountingCore.Entry e=new AccountingCore.Entry();e.journal="OD";e.date=dispatched;e.sourceId="DISPATCH:"+saleId+":"+batchId;e.sourceKind="DISPATCH";e.simulation=sim||(batch!=null&&batch.isSimulation());e.narration="Lot dispatched — "+batchId+" · ledger carrying cost";e.lines.add(ledgerLine("603","Stock sold or used","Variation des stocks",cost,0,batchId));e.lines.add(ledgerLine(stock,kernel?"Packed kernels":"Raw cashew in store",kernel?"Produits finis":"Stocks de marchandises",0,cost,batchId));core.postAutomatic(e);
                }
            }
        }
    }
    private JsonObject ledgerLine(String code,String name,String label,long debit,long credit,String lot){JsonObject o=new JsonObject();o.addProperty("code",code);o.addProperty("name",name);o.addProperty("label",label);o.addProperty("debit",debit);o.addProperty("credit",credit);o.addProperty("lotRef",lot);if("401".equals(code)||"411".equals(code)){String[] parts=label.split("·",2);o.addProperty("subledgerRef",parts.length==2?parts[1].trim():label);}return o;}
    private long ledgerDate(JsonObject event,String field){try{String s=FinanceState.str(event,field);if(s.matches("\\d{4}-\\d{2}-\\d{2}"))return LocalDate.parse(s).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();}catch(Exception ignored){}long t=FinanceDisplay.number(event,"createdAt");return t>0?t:System.currentTimeMillis();}
    private void overview(){
        long outstanding=0, upfront=0, overdue=0, month=0, oldest=0; int invoices=0, pending=0, late=0;
        List<JsonObject> attention=new ArrayList<>();
        String current=LocalDate.now().toString().substring(0,7);
        for(JsonObject s:sales()){
            long due=FinanceDisplay.number(s,"outstanding"), expected=FinanceDisplay.number(s,"expectedUpfront"), paid=FinanceDisplay.number(s,"received");
            long shortfall=Math.max(0,expected-paid), days=FinanceDisplay.overdueDays(s);
            boolean blocked=attentionBlocked(s);
            if(blocked || days>0)attention.add(s);
            if(FinanceDisplay.flag(s,"isSimulation"))continue;
            if(!FinanceState.str(s,"invoiceNumber").isEmpty()){outstanding+=due;if(due>0)invoices++;}
            if(shortfall>0 && FinanceDisplay.flag(s,"approved") && FinanceDisplay.number(s,"dispatchedAt")==0){upfront+=shortfall;pending++;}
            if(days>0){overdue+=due;late++;oldest=Math.max(oldest,days);}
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
            boolean ap=attentionBlocked(a),bp=attentionBlocked(b);
            if(ap!=bp)return ap?-1:1;
            return Long.compare(FinanceDisplay.overdueDays(b),FinanceDisplay.overdueDays(a));
        });
        if(attention.isEmpty())content.addView(cardText("Nothing needs attention",WHITE));
        for(JsonObject s:attention) content.addView(attentionCard(s));
    }
    private View attentionCard(JsonObject sale){
        boolean blocked=attentionBlocked(sale);
        int accent=blocked?0xff80601d:0xffb3402a;
        int tint=blocked?SAND:RED;
        long days=FinanceDisplay.overdueDays(sale);
        long amount=blocked?Math.max(0,FinanceDisplay.number(sale,"expectedUpfront")-FinanceDisplay.number(sale,"received")):FinanceDisplay.number(sale,"outstanding");
        LinearLayout surface=card(0xfffafafa);
        GradientDrawable border=bg(0xfffafafa,22);
        border.setStroke(dp(1),0xffe9e1cf);
        surface.setBackground(border);
        surface.setPadding(dp(14),dp(14),dp(14),dp(14));
        LinearLayout line=row();
        line.setGravity(Gravity.TOP);
        ImageView icon=new ImageView(this);
        icon.setImageResource(blocked?R.drawable.ic_attention_lock:R.drawable.ic_attention_clock);
        icon.setColorFilter(accent);
        icon.setBackground(bg(tint,14));
        icon.setPadding(dp(11),dp(11),dp(11),dp(11));
        line.addView(icon,dp(48),dp(48));
        LinearLayout description=column();
        description.setPadding(dp(10),0,dp(4),0);
        description.addView(label(blocked?"Dispatch blocked":"Balance overdue",16,INK,true));
        String buyer=FinanceState.str(sale,"buyerName");
        if(FinanceDisplay.flag(sale,"isSimulation"))buyer+=" · SIM";
        description.addView(label(buyer,14,MUTED,false));
        description.addView(label(shortLot(sale),14,MUTED,false));
        line.addView(description,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout figures=column();
        figures.setGravity(Gravity.RIGHT);
        TextView value=label(FinanceDisplay.money(amount),16,INK,true);
        value.setGravity(Gravity.RIGHT);
        figures.addView(value);
        TextView unit=label(blocked?"FCFA upfront":"FCFA · "+days+" "+plural(days,"day","days"),13,MUTED,false);
        unit.setGravity(Gravity.RIGHT);
        figures.addView(unit);
        TextView state=label(blocked?"UPFRONT PENDING":"OVERDUE",11,accent,true);
        state.setGravity(Gravity.CENTER);
        state.setPadding(dp(8),dp(3),dp(8),dp(3));
        state.setBackground(bg(tint,30));
        figures.addView(state);
        line.addView(figures,new LinearLayout.LayoutParams(-2,-2));
        surface.addView(line);
        surface.setOnClickListener(v->focusedDetail(sale,blocked));
        return surface;
    }
    private boolean attentionBlocked(JsonObject s){
        return FinanceState.dispatchNeedsAttention(FinanceDisplay.flag(s,"approved"),
            FinanceDisplay.number(s,"expectedUpfront"),FinanceDisplay.number(s,"received"),
            FinanceDisplay.number(s,"dispatchedAt"),s.has("waiver") && s.get("waiver").isJsonObject());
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
    private LinearLayout textMetric(String title,String value,String sub,int color){
        LinearLayout box=card(color);int fg=color==GREEN?WHITE:INK;
        box.setMinimumHeight(dp(144));
        box.addView(label(title,14,fg,true));
        TextView amount=label(value,24,fg,true);
        amount.setMaxLines(1);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            amount,12,24,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        box.addView(amount);
        box.addView(label(sub,13,fg,false));
        return box;
    }
    private void mySalesMetrics(List<JsonObject> sorted){
        long outstanding=0;int unpaid=0;List<JsonObject> awaiting=new ArrayList<>();
        for(JsonObject sale:sorted){
            long due=FinanceDisplay.number(sale,"outstanding");
            if(!FinanceState.str(sale,"invoiceNumber").isEmpty()&&due>0){outstanding+=due;unpaid++;}
            if(upfrontPending(sale))awaiting.add(sale);
        }
        String awaitingSub=awaiting.isEmpty()?"No dispatch held":"Dispatch held — "+
            FinanceState.str(awaiting.get(0),"buyerName")+(awaiting.size()>1?" +"+(awaiting.size()-1)+" more":"");
        LinearLayout row=new LinearLayout(this){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                super.onMeasure(widthSpec,heightSpec);
                if(getChildCount()!=3)return;
                View left=getChildAt(0),right=getChildAt(2);int height=Math.max(left.getMeasuredHeight(),right.getMeasuredHeight());
                left.measure(View.MeasureSpec.makeMeasureSpec(left.getMeasuredWidth(),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
                right.measure(View.MeasureSpec.makeMeasureSpec(right.getMeasuredWidth(),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            }
        };
        row.setOrientation(LinearLayout.HORIZONTAL);row.setBaselineAligned(false);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(0,dp(6),0,dp(6));
        row.addView(metric("My sales outstanding",outstanding,unpaid==0?"none of my sales unpaid":unpaid+" of my sales unpaid",GREEN),lp);
        row.addView(new View(this),dp(8),1);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,-2,1);rp.setMargins(0,dp(6),0,dp(6));
        row.addView(textMetric("Awaiting upfront",awaiting.size()+" "+plural(awaiting.size(),"sale","sales"),awaitingSub,WHITE),rp);
        content.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private void salesList(){
        List<JsonObject> all=sales();
        boolean ownSales="COMMERCIAL_DIRECTOR".equals(capacity);
        if(ownSales)filter="All";
        com.google.android.material.chip.ChipGroup chips=new com.google.android.material.chip.ChipGroup(this){
            @Override protected void onMeasure(int width,int height){
                int available=View.MeasureSpec.getSize(width);
                super.onMeasure(View.MeasureSpec.makeMeasureSpec(Math.min(available,dp(340)),View.MeasureSpec.EXACTLY),height);
            }
        };
        chips.setSingleSelection(false);
        chips.setChipSpacingHorizontal(dp(6));chips.setChipSpacingVertical(dp(4));
        for(String name:new String[]{"All","Upfront pending","Overdue","Closed"}){
            int count=0;for(JsonObject sale:all)if(matches(sale,name))count++;
            com.google.android.material.chip.Chip chip=new com.google.android.material.chip.Chip(this);
            chip.setText(name+" "+count);chip.setTextSize(13);
            chip.setTypeface(ResourcesCompat.getFont(this,R.font.manrope_semibold));
            chip.setTextColor(filter.equals(name)?WHITE:MUTED);
            chip.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(filter.equals(name)?INK:0xfff7f3eb));
            chip.setChipStrokeColor(android.content.res.ColorStateList.valueOf(0xffe4dac5));
            chip.setChipStrokeWidth(filter.equals(name)?0:dp(1));
            chip.setChipMinHeight(dp(40));chip.setEnsureMinTouchTargetSize(false);chip.setCheckable(false);
            chip.setOnClickListener(v->{filter=name;render();});
            chips.addView(chip);
        }
        if(!ownSales)content.addView(chips,new LinearLayout.LayoutParams(-1,-2));
        all.sort((a,b)->{
            int pa=priority(a),pb=priority(b);if(pa!=pb)return Integer.compare(pa,pb);
            if(pa==0)return Long.compare(FinanceDisplay.overdueDays(b),FinanceDisplay.overdueDays(a));
            String ad=dueDate(a),bd=dueDate(b);
            if(!ad.isEmpty()||!bd.isEmpty()){
                if(ad.isEmpty())return 1;if(bd.isEmpty())return -1;
                int date=ad.compareTo(bd);if(date!=0)return date;
            }
            return Long.compare(FinanceDisplay.number(b,"createdAt"),FinanceDisplay.number(a,"createdAt"));
        });
        if(ownSales){
            mySalesMetrics(all);
            LinearLayout heading=row();heading.setGravity(Gravity.CENTER_VERTICAL);heading.setPadding(0,dp(8),0,dp(4));
            heading.addView(label("My sale payments",20,INK,true),new LinearLayout.LayoutParams(0,-2,1));
            heading.addView(label(all.size()+" "+plural(all.size(),"sale","sales"),13,MUTED,true));content.addView(heading);
        }
        int shown=0;
        for(JsonObject sale:all)if(matches(sale,filter)){
            if(++shown>100){content.addView(label("Showing first 100 matching sales",13,MUTED,false));break;}
            content.addView(saleCard(sale));
        }
        if(shown==0)content.addView(cardText(all.isEmpty()
            ?(ownSales?"No sales yet — a sale you create appears here when a buyer accepts an offer.":"No sale payments yet — a sale appears here when a buyer accepts an offer.")
            :"No sales match this filter.",WHITE));
        if(ownSales){
            LinearLayout note=row();note.setGravity(Gravity.TOP);note.setPadding(dp(2),dp(10),dp(2),dp(4));
            ImageView lock=new ImageView(this);lock.setImageResource(R.drawable.ic_attention_lock);lock.setColorFilter(0xff80601d);
            LinearLayout.LayoutParams icon=new LinearLayout.LayoutParams(dp(16),dp(16));icon.topMargin=dp(2);note.addView(lock,icon);
            TextView copy=label("Payment status for your sales only. Receipts are recorded by CFO/CEO in the Finance hub — if a buyer says they have paid, tell Sekou or Hamza and the status updates here once recorded.",11,MUTED,false);
            copy.setPadding(dp(8),0,0,0);note.addView(copy,new LinearLayout.LayoutParams(0,-2,1));content.addView(note);
        }
    }
    private LinearLayout saleCard(JsonObject sale){
        LinearLayout card=card(0xfffafafa);
        GradientDrawable surface=bg(0xfffafafa,22);surface.setStroke(dp(1),0xffe9e1cf);
        card.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x180e6b3c),surface,null));
        card.setPadding(dp(16),dp(14),dp(16),dp(14));
        boolean invoiced=!FinanceState.str(sale,"invoiceNumber").isEmpty();
        long total=FinanceDisplay.number(sale,"totalFcfa"), outstanding=FinanceDisplay.number(sale,"outstanding");
        LinearLayout top=row();top.setGravity(Gravity.TOP);
        LinearLayout left=column(),right=column();right.setGravity(Gravity.END);
        left.addView(label(FinanceState.str(sale,"buyerName"),16,INK,true));
        TextView lot=label(shortLot(sale),13,MUTED,false);
        lot.setPadding(0,dp(2),0,0);left.addView(lot);
        TextView productWeight=label(product(sale),13,MUTED,false);
        productWeight.setPadding(0,0,0,dp(2));left.addView(productWeight);
        TextView amount=label(FinanceDisplay.money(invoiced?outstanding:total),17,INK,true);
        amount.setGravity(Gravity.END);
        amount.setMaxLines(1);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            amount,12,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        right.addView(amount,new LinearLayout.LayoutParams(-1,-2));
        TextView currency=label(invoiced?"FCFA outstanding":"FCFA agreed",12,MUTED,false);
        currency.setGravity(Gravity.END);right.addView(currency,new LinearLayout.LayoutParams(-1,-2));
        TextView tag=label(stateLabel(sale),10,stateTextColor(sale),true);
        tag.setGravity(Gravity.CENTER);
        tag.setPadding(dp(8),dp(4),dp(8),dp(4));
        tag.setBackground(bg(stateBackground(sale),20));
        LinearLayout.LayoutParams tagParams=new LinearLayout.LayoutParams(-2,-2);
        tagParams.topMargin=dp(3);right.addView(tag,tagParams);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
        lp.rightMargin=dp(8);top.addView(left,lp);
        top.addView(right,new LinearLayout.LayoutParams(0,-2,1));
        card.addView(top);
        if(invoiced){
            bar(card,sale);
            LinearLayout footer=row();footer.setGravity(Gravity.CENTER_VERTICAL);
            TextView paid=label("Paid "+FinanceDisplay.money(FinanceDisplay.number(sale,"received"))
                +" of "+FinanceDisplay.money(total),12,MUTED,true);
            TextView milestone=label(milestone(sale),12,MUTED,true);milestone.setGravity(Gravity.END);
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,-2,1);
            fp.rightMargin=dp(6);footer.addView(paid,fp);
            footer.addView(milestone,new LinearLayout.LayoutParams(0,-2,1));card.addView(footer);
        } else {
            LinearLayout footer=row();footer.setGravity(Gravity.CENTER_VERTICAL);
            footer.addView(label("Not invoiced yet",12,MUTED,true),new LinearLayout.LayoutParams(0,-2,1));
            int percent=(int)FinanceDisplay.number(sale,"upfrontPercent");
            footer.addView(label("Terms "+percent+" / "+(100-percent),12,MUTED,true));
            card.addView(footer);
        }
        long credit=FinanceDisplay.number(sale,"credit");
        if(credit>0)card.addView(label("Buyer credit · "+money(credit),13,GREEN,true));
        card.setOnClickListener(v->detail(sale));return card;
    }
    private boolean upfrontPending(JsonObject sale){
        return FinanceDisplay.flag(sale,"approved")
            && FinanceDisplay.number(sale,"expectedUpfront")>FinanceDisplay.number(sale,"received")
            && FinanceDisplay.number(sale,"dispatchedAt")==0;
    }
    private boolean matches(JsonObject sale,String f){
        switch(f){
            case "Upfront pending":return upfrontPending(sale);
            case "Overdue":return FinanceDisplay.overdueDays(sale)>0;
            case "Closed":return "RECONCILED".equals(FinanceState.str(sale,"state"));
            default:return true;
        }
    }
    private int priority(JsonObject sale){
        return FinanceDisplay.overdueDays(sale)>0?0:upfrontPending(sale)?1:matches(sale,"Closed")?3:2;
    }
    private String shortLot(JsonObject sale){
        JsonArray batches=FinanceDisplay.array(sale,"batches");if(batches.size()==0)return FinanceState.str(sale,"offerId");
        String id=FinanceState.str(batches.get(0).getAsJsonObject(),"batchId");
        String[] parts=id.split("-");return parts.length>2?"LOT-"+parts[parts.length-1]:id;
    }
    private String product(JsonObject sale){
        JsonArray batches=FinanceDisplay.array(sale,"batches");
        boolean packed=batches.size()>0&&FinanceDisplay.flag(batches.get(0).getAsJsonObject(),"packed");
        double weight=0;
        try{if(sale.has("totalWeightKg"))weight=sale.get("totalWeightKg").getAsDouble();}catch(Exception ignored){}
        if(weight<=0)for(JsonElement element:batches){
            JsonObject batch=element.getAsJsonObject();
            for(String key:new String[]{"saleWeightKg","packedWeightKg","weightKg","rawWeightKg"}){
                try{double value=batch.get(key).getAsDouble();if(value>0){weight+=value;break;}}catch(Exception ignored){}
            }
        }
        return (packed?"Kernel":"RCN")+" · "+FinanceDisplay.money(FinanceState.wholeFcfa(weight))+" kg";
    }
    private String stateLabel(JsonObject sale){
        if("COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved"))return "PENDING APPROVAL — CFO/CEO";
        String state=FinanceState.str(sale,"state").replace('_',' ');
        if(FinanceDisplay.overdueDays(sale)>0)return state+" · OVERDUE";
        if(!"AGREED".equals(state)&&!"RECONCILED".equals(state)
            &&!FinanceDisplay.flag(sale,"upfrontReceived"))return state+" · UPFRONT PENDING";
        return state;
    }
    private int stateBackground(JsonObject sale){
        if("COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved"))return 0xffeae5dc;
        if(FinanceDisplay.overdueDays(sale)>0)return RED;
        String state=FinanceState.str(sale,"state");
        if("RECONCILED".equals(state))return GREEN;
        if("AGREED".equals(state))return 0xffeae5dc;
        if(!FinanceDisplay.flag(sale,"upfrontReceived"))return AMBER;
        return 0xffdcece2;
    }
    private int stateTextColor(JsonObject sale){
        if("COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved"))return MUTED;
        if(FinanceDisplay.overdueDays(sale)>0)return 0xffb3402a;
        String state=FinanceState.str(sale,"state");
        if("RECONCILED".equals(state))return WHITE;
        if("AGREED".equals(state))return MUTED;
        return !FinanceDisplay.flag(sale,"upfrontReceived")?0xff80601d:GREEN;
    }
    private String dueDate(JsonObject sale){
        return FinanceDisplay.balanceDueDate(sale);
    }
    private String balanceTerm(JsonObject sale){
        int days=FinanceDisplay.balanceDueDays(sale);
        return days==0?"balance due on delivery":"balance due "+days+" "+plural(days,"day","days")+" after delivery";
    }
    private String milestone(JsonObject sale){
        if(matches(sale,"Closed"))return "Closed";
        if(upfrontPending(sale))return "Dispatch held";
        String due=dueDate(sale);
        if(!due.isEmpty())return "Balance due "+LocalDate.parse(due).format(
            java.time.format.DateTimeFormatter.ofPattern("d MMM",Locale.ENGLISH));
        return FinanceDisplay.number(sale,"dispatchedAt")>0?"Awaiting delivery":"";
    }
    private void bar(LinearLayout box,JsonObject sale){
        long total=FinanceDisplay.number(sale,"totalFcfa"),paid=FinanceDisplay.number(sale,"received");
        View track=new View(this){
            private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                float radius=dp(5),width=getWidth(),height=getHeight();
                paint.setColor(SAND);canvas.drawRoundRect(0,0,width,height,radius,radius,paint);
                float fraction=total<=0?0:Math.max(0,Math.min(1,(float)((double)paid/total)));
                if(fraction>0){paint.setColor(GREEN);canvas.drawRoundRect(0,0,width*fraction,height,radius,radius,paint);}
            }
        };
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(8));
        p.topMargin=dp(12);p.bottomMargin=dp(4);box.addView(track,p);
    }
    private LinearLayout detailCard(){
        LinearLayout card=card(0xfffafafa);
        GradientDrawable surface=bg(0xfffafafa,24);
        surface.setStroke(dp(1),0xffe9e1cf);card.setBackground(surface);
        card.setPadding(dp(18),dp(16),dp(18),dp(16));return card;
    }
    private TextView detailPill(String value,int foreground,int background,boolean outline){
        TextView pill=label(value,13,foreground,true);
        pill.setGravity(Gravity.CENTER);pill.setPadding(dp(12),dp(6),dp(12),dp(6));
        GradientDrawable surface=bg(background,30);
        if(outline)surface.setStroke(dp(1),0xffe4dac5);
        pill.setBackground(surface);return pill;
    }
    private ImageView circleIcon(int resource,String description){
        ImageView icon=new ImageView(this);icon.setImageResource(resource);
        icon.setColorFilter(INK);icon.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable surface=bg(0xfffafafa,30);surface.setStroke(dp(1),0xffe4dac5);
        icon.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x180e6b3c),surface,null));
        icon.setContentDescription(description);return icon;
    }
    private String fullLot(JsonObject sale){
        JsonArray batches=FinanceDisplay.array(sale,"batches");List<String> ids=new ArrayList<>();
        for(JsonElement e:batches)if(e.isJsonObject())ids.add(FinanceState.str(e.getAsJsonObject(),"batchId"));
        return ids.isEmpty()?FinanceState.str(sale,"offerId"):android.text.TextUtils.join(" · ",ids);
    }
    private String detailProduct(JsonObject sale){
        String value=product(sale);
        JsonArray batches=FinanceDisplay.array(sale,"batches");long units=0;boolean known=false;
        for(JsonElement e:batches){
            JsonObject batch=e.getAsJsonObject();
            for(String key:new String[]{"cartonCount","bagCount","bags"}){
                if(batch.has(key)&&!batch.get(key).isJsonNull()){
                    long n=FinanceDisplay.number(batch,key);if(n>0){units+=n;known=true;break;}
                }
            }
        }
        if(known)value+=" · "+units+(value.startsWith("Kernel")?" cartons":" bags");
        return value;
    }
    private String displayWhen(JsonObject item,String key){
        if(item==null||!item.has(key)||item.get(key).isJsonNull())return "";
        try{
            String raw=item.get(key).getAsString();
            LocalDate date;
            if(raw.matches("[0-9]{10,13}")){
                long time=Long.parseLong(raw);if(time<100000000000L)time*=1000;
                date=java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            }else date=LocalDate.parse(raw.substring(0,Math.min(10,raw.length())));
            return date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH));
        }catch(Exception ignored){return "";}
    }
    private String joined(String... values){
        List<String> parts=new ArrayList<>();for(String value:values)if(value!=null&&!value.isEmpty())parts.add(value);
        return android.text.TextUtils.join(" · ",parts);
    }
    private Map<String,JsonObject> reversals(JsonObject sale){
        Map<String,JsonObject> result=new HashMap<>();
        for(JsonElement e:FinanceDisplay.array(sale,"events"))if(e.isJsonObject()){
            JsonObject r=e.getAsJsonObject();
            if("RECEIPT_REVERSAL".equals(FinanceState.str(r,"kind")))result.put(FinanceState.str(r,"reversesId"),r);
        }
        return result;
    }
    private List<JsonObject> activeReceipts(JsonObject sale){
        Map<String,JsonObject> reversed=reversals(sale);List<JsonObject> result=new ArrayList<>();
        for(JsonElement e:FinanceDisplay.array(sale,"events"))if(e.isJsonObject()){
            JsonObject r=e.getAsJsonObject();
            if("RECEIPT".equals(FinanceState.str(r,"kind"))&&!reversed.containsKey(FinanceState.str(r,"id")))result.add(r);
        }
        result.sort(Comparator.comparingLong(r->FinanceDisplay.number(r,"createdAt")));
        return result;
    }
    private String receiptProof(List<JsonObject> receipts,long threshold,boolean balance){
        List<String> proof=new ArrayList<>();long running=0;
        for(JsonObject r:receipts){
            long amount=FinanceDisplay.number(r,"amountFcfa");
            boolean isBalance=running>=threshold;
            if(isBalance==balance)proof.add(joined(money(amount),
                FinanceState.str(r,"bankReference").isEmpty()?"":"bank ref "+FinanceState.str(r,"bankReference"),
                displayWhen(r,"valueDate").isEmpty()?"":"value date "+displayWhen(r,"valueDate"),
                FinanceState.str(r,"actorName").isEmpty()?"":"recorded by "+FinanceState.str(r,"actorName")));
            running+=amount;
        }
        return android.text.TextUtils.join("\n",proof);
    }
    private void stat(LinearLayout row,String title,String value,boolean primary){
        LinearLayout box=column();box.setPadding(dp(9),dp(8),dp(9),dp(8));
        GradientDrawable surface=bg(primary?GREEN:0xfffafafa,18);
        if(!primary)surface.setStroke(dp(1),0xffe9e1cf);box.setBackground(surface);
        box.addView(label(title,12,primary?WHITE:MUTED,false));
        TextView amount=label(value,16,primary?WHITE:INK,true);
        amount.setPadding(0,0,0,0);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            amount,10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        amount.setMinHeight(dp(22));box.addView(amount,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(78),1);
        if(row.getChildCount()>0)params.leftMargin=dp(8);row.addView(box,params);
    }
    private void timelineStep(LinearLayout timeline,String title,String note,boolean done,boolean current,boolean late,boolean last){
        timelineStep(timeline,title,note,done,current,late,last,null,14);
    }
    private void timelineStep(LinearLayout timeline,String title,String note,boolean done,boolean current,boolean late,boolean last,
                             String redPrefix,int trailingGapDp){
        LinearLayout line=row();line.setGravity(Gravity.TOP);
        View rail=new View(this){
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                float x=getWidth()/2f,y=dp(14);
                if(!last){paint.setColor(done?GREEN:0xffe4dac5);paint.setStrokeWidth(dp(2));canvas.drawLine(x,y,x,getHeight(),paint);}
                paint.setColor(late?0xffb3402a:done?GREEN:current?0xffe5bd62:0xffe4dac5);
                canvas.drawCircle(x,y,dp(14),paint);
                if(!done&&!late){paint.setColor(current?0xfffafafa:0xffeee9df);canvas.drawCircle(x,y,dp(11),paint);}
                paint.setColor(done||late?WHITE:current?0xff80601d:MUTED);
                paint.setTextAlign(android.graphics.Paint.Align.CENTER);paint.setTypeface(Typeface.DEFAULT_BOLD);
                if(!done&&!current&&title.contains("Dispatch confirmation")){
                    Drawable lock=androidx.core.content.ContextCompat.getDrawable(FinanceHubActivity.this,R.drawable.ic_attention_lock);
                    if(lock!=null){lock=lock.mutate();lock.setTint(0xff817c72);
                        lock.setBounds((int)(x-dp(8)),(int)(y-dp(8)),(int)(x+dp(8)),(int)(y+dp(8)));lock.draw(canvas);}
                }else{
                    paint.setTextSize(dp(15));String symbol=late?"!":done?"✓":String.valueOf(stepNumber[0]);
                    canvas.drawText(symbol,x,y-(paint.ascent()+paint.descent())/2,paint);
                }
            }
            final int[] stepNumber={Integer.parseInt(title.substring(0,title.indexOf(' ')))};
        };
        line.addView(rail,new LinearLayout.LayoutParams(dp(30),-1));
        LinearLayout text=column();text.setPadding(dp(10),0,0,dp(last?0:trailingGapDp));
        text.addView(label(title.substring(title.indexOf(' ')+1),16,done||current||late?INK:0xff817c72,true));
        if(!note.isEmpty()){
            TextView detail=label(note,13,MUTED,false);
            if(late&&redPrefix!=null&&!redPrefix.isEmpty()){
                int start=note.indexOf(redPrefix);
                if(start>=0){android.text.SpannableString styled=new android.text.SpannableString(note);
                    styled.setSpan(new android.text.style.ForegroundColorSpan(0xffb3402a),start,start+redPrefix.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    styled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),start,start+redPrefix.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);detail.setText(styled);}
            }else if(late)detail.setTextColor(0xffb3402a);
            text.addView(detail);
        }
        line.addView(text,new LinearLayout.LayoutParams(0,-2,1));timeline.addView(line);
    }
    private void detailMenu(View anchor,JsonObject sale){
        List<String> titles=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
        List<JsonObject> receipts=activeReceipts(sale);
        if(chief()&&!receipts.isEmpty()){
            titles.add("Reverse receipt");actions.add(()->reverseReceiptPicker(sale,receipts));
        }
        if(FinanceDisplay.number(sale,"dispatchedAt")>0 && (chief() ||
            ("COMMERCIAL_DIRECTOR".equals(capacity) && sessionManager.getUserUid().equals(FinanceState.str(sale,"createdBy"))))){
            if(!sale.has("delivery")||sale.get("delivery").isJsonNull()||!sale.get("delivery").isJsonObject()){
                titles.add("Record delivery");actions.add(()->deliveryDialog(sale));
            }else if(chief()){
                JsonObject delivery=sale.getAsJsonObject("delivery");
                titles.add("Reverse delivery");actions.add(()->reasonDialog(sale,delivery,"DELIVERY_REVERSAL","DELIVERY_REVERSED"));
                if(!FinanceState.str(delivery,"attachmentId").isEmpty()){
                    titles.add("Open delivery attachment");actions.add(()->openEvidence(delivery));
                }
            }else{
                JsonObject delivery=sale.getAsJsonObject("delivery");
                if(!FinanceState.str(delivery,"attachmentId").isEmpty()){
                    titles.add("Open delivery attachment");actions.add(()->openEvidence(delivery));
                }
            }
        }
        if(chief())for(JsonObject receipt:receipts)if(!FinanceState.str(receipt,"attachmentId").isEmpty()){
            titles.add("Open bank advice");actions.add(()->openEvidence(receipt));break;
        }
        if(titles.isEmpty())return;
        LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));
        GradientDrawable surface=bg(0xffffffff,18);surface.setStroke(dp(1),0xffe4dac5);
        panel.setBackground(surface);
        PopupWindow popup=new PopupWindow(panel,dp(224),-2,true);
        popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        for(int i=0;i<titles.size();i++){
            TextView item=label(titles.get(i),15,INK,false);
            item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(14),0,dp(14),0);
            item.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x180e6b3c),bg(0x00000000,12),null));
            Runnable action=actions.get(i);
            item.setOnClickListener(v->{popup.dismiss();action.run();});
            panel.addView(item,new LinearLayout.LayoutParams(-1,dp(48)));
        }
        popup.showAsDropDown(anchor,anchor.getWidth()-dp(224),dp(4));
    }
    private void detail(JsonObject sale){detail(sale,"");}
    private void detail(JsonObject sale,String focusKind){
        beginDetail("sale");
        focusedSaleId="";focusedType="";focusedScroll=null;
        selected=sale;
        LinearLayout root=column();root.setPadding(dp(18),dp(8),dp(18),0);root.setBackgroundColor(0xfff7f3eb);
        LinearLayout body=column();body.setPadding(0,0,0,dp(20));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back=circleIcon(R.drawable.ic_finance_back_chevron,"Back");
        back.setOnClickListener(v->closeDetail());header.addView(back,dp(44),dp(44));
        TextView title=label("Sale payment",20,INK,true);title.setGravity(Gravity.CENTER);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        ImageView more=circleIcon(R.drawable.ic_more_horiz,"Sale payment actions");
        more.setOnClickListener(v->detailMenu(more,sale));
        boolean ownCd="COMMERCIAL_DIRECTOR".equals(capacity)&&sessionManager.getUserUid().equals(FinanceState.str(sale,"createdBy"));
        boolean hasMenuAction=chief()||ownCd&&((FinanceDisplay.number(sale,"dispatchedAt")>0&&
            (!sale.has("delivery")||!sale.get("delivery").isJsonObject()))||
            (sale.has("delivery")&&sale.get("delivery").isJsonObject()&&!FinanceState.str(sale.getAsJsonObject("delivery"),"attachmentId").isEmpty()));
        more.setVisibility(hasMenuAction?View.VISIBLE:View.GONE);header.addView(more,dp(44),dp(44));
        header.setPadding(0,0,0,dp(6));root.addView(header);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        long total=FinanceDisplay.number(sale,"totalFcfa"),paid=FinanceDisplay.number(sale,"received");
        long outstanding=FinanceDisplay.number(sale,"outstanding"),expected=FinanceDisplay.number(sale,"expectedUpfront");
        LinearLayout hero=detailCard(),identity=row();identity.setGravity(Gravity.CENTER_VERTICAL);
        String buyer=FinanceState.str(sale,"buyerName");StringBuilder initials=new StringBuilder();
        for(String word:buyer.trim().split("\\s+"))if(!word.isEmpty()&&initials.length()<2)initials.append(word.substring(0,1).toUpperCase(Locale.ROOT));
        TextView avatar=label(initials.toString(),17,GREEN,true);avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(bg(0xffdcece2,40));identity.addView(avatar,dp(54),dp(54));
        LinearLayout identityText=column();identityText.setPadding(dp(12),0,0,0);
        identityText.addView(label(buyer,21,INK,true));
        identityText.addView(label(fullLot(sale)+" ·\n"+detailProduct(sale),13,MUTED,false));
        identity.addView(identityText,new LinearLayout.LayoutParams(0,-2,1));hero.addView(identity);
        String state="COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved")
            ?"Pending approval — CFO/CEO":FinanceState.str(sale,"state").replace('_',' ').toLowerCase(Locale.ENGLISH);
        if(!state.isEmpty())state=Character.toUpperCase(state.charAt(0))+state.substring(1);
        if(FinanceDisplay.overdueDays(sale)>0)state+=" · balance overdue";
        TextView statePill=detailPill(state,stateTextColor(sale),stateBackground(sale),false);
        LinearLayout.LayoutParams pillParams=new LinearLayout.LayoutParams(-2,-2);pillParams.topMargin=dp(10);
        hero.addView(statePill,pillParams);
        String invoice=FinanceState.str(sale,"invoiceNumber");
        if(!invoice.isEmpty()){
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-2,-2);ip.topMargin=dp(6);
            hero.addView(detailPill("Invoice "+invoice,MUTED,0xfffafafa,true),ip);
        }
        bar(hero,sale);
        LinearLayout paidRow=row();paidRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView paidText=label("",13,MUTED,false);
        String paidAmount=FinanceDisplay.money(paid);
        android.text.SpannableString paidStyled=new android.text.SpannableString("Paid "+paidAmount+" of "+money(total));
        paidStyled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),5,5+paidAmount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        paidStyled.setSpan(new android.text.style.ForegroundColorSpan(INK),5,5+paidAmount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        paidText.setText(paidStyled);
        paidRow.addView(paidText,new LinearLayout.LayoutParams(0,-2,1));
        int percent=total<=0?0:(int)Math.min(100,Math.round(100.0*paid/total));
        paidRow.addView(label(percent+"%",13,MUTED,true));hero.addView(paidRow);body.addView(hero);
        LinearLayout stats=row();
        stat(stats,"Outstanding",money(outstanding),true);
        stat(stats,"Agreed price",FinanceDisplay.money(FinanceDisplay.number(sale,"pricePerKgFcfa"))+" FCFA/kg",false);
        int split=(int)FinanceDisplay.number(sale,"upfrontPercent");
        stat(stats,"Terms",split+" / "+(100-split),false);
        LinearLayout.LayoutParams statsParams=new LinearLayout.LayoutParams(-1,-2);
        statsParams.topMargin=dp(12);body.addView(stats,statsParams);
        List<JsonObject> receipts=activeReceipts(sale);
        JsonObject delivery=sale.has("delivery")&&sale.get("delivery").isJsonObject()?sale.getAsJsonObject("delivery"):null;
        JsonObject waiver=sale.has("waiver")&&sale.get("waiver").isJsonObject()?sale.getAsJsonObject("waiver"):null;
        boolean dispatched=FinanceDisplay.number(sale,"dispatchedAt")>0;
        boolean[] done={true,!invoice.isEmpty(),FinanceDisplay.flag(sale,"upfrontReceived"),dispatched,
            delivery!=null,total>0&&outstanding==0,"RECONCILED".equals(FinanceState.str(sale,"state"))};
        int completed=0;for(boolean yes:done)if(yes)completed++;
        int current=-1;for(int i=0;i<done.length;i++)if(!done[i]){current=i;break;}
        boolean overdue=FinanceDisplay.overdueDays(sale)>0;
        String accepted=displayWhen(sale,"acceptedAt");
        String approver=FinanceState.str(sale,"approvedByName");
        if(approver.isEmpty())approver=FinanceState.str(sale,"approvedBy");
        String agreedNote=joined("Buyer accepted the offer",accepted,
            "COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved")?"Pending approval — CFO/CEO":approver.isEmpty()?"":"approved by "+approver);
        String[] notes={agreedNote,
            invoice.isEmpty()?"Awaiting invoice":joined("Invoice "+invoice,money(total),displayWhen(sale,"invoiceAt")),
            done[2]?receiptProof(receipts,expected,false):joined(money(Math.max(0,expected-paid))+" still short",receiptProof(receipts,expected,false)),
            dispatched?joined("Dispatch confirmed by Supervisor",displayWhen(sale,"dispatchedAt"),
                FinanceState.str(sale,"destination").isEmpty()?"":"on its way to "+FinanceState.str(sale,"destination")):"Awaiting dispatch confirmation",
            delivery==null?"Awaiting delivery":joined("Recorded by "+FinanceState.str(delivery,"actorName"),
                displayWhen(delivery,"deliveryDate"),"evidence: "+FinanceState.str(delivery,"evidenceNote")),
            done[5]?receiptProof(receipts,expected,true):overdue?money(outstanding)+" overdue · due "+
                formattedDate(dueDate(sale))+" · "+FinanceDisplay.overdueDays(sale)+" "+
                plural(FinanceDisplay.overdueDays(sale),"day","days")+" past due":
                joined(outstanding>0?money(outstanding)+" remaining":"",dueDate(sale).isEmpty()?balanceTerm(sale):
                    "due "+formattedDate(dueDate(sale)),receiptProof(receipts,expected,true)),
            done[6]?"Matched to bank statement · receivable closed to zero":"Receipts matched to bank statement lines · receivable closed to zero"
        };
        if(waiver!=null)notes[3]=joined(notes[3],"CEO waiver "+FinanceState.str(waiver,"actorName"),FinanceState.str(waiver,"reason"));
        String[] steps={"Agreed","Invoiced","Upfront received","Dispatched","Delivered","Balance received","Reconciled"};
        LinearLayout timeline=detailCard(),timelineHead=row();timelineHead.setGravity(Gravity.CENTER_VERTICAL);
        timelineHead.addView(label("Payment timeline",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        timelineHead.addView(label(completed+" of 7",13,MUTED,true));timeline.addView(timelineHead);
        for(int i=0;i<steps.length;i++)
            timelineStep(timeline,(i+1)+" "+steps[i],notes[i],done[i],i==current,i==5&&overdue,i==6);
        LinearLayout.LayoutParams timelineParams=new LinearLayout.LayoutParams(-1,-2);
        timelineParams.topMargin=dp(12);body.addView(timeline,timelineParams);
        LinearLayout receiptCard=detailCard(),receiptHead=row();receiptHead.setGravity(Gravity.CENTER_VERTICAL);
        List<JsonObject> allReceipts=new ArrayList<>();
        for(JsonElement e:FinanceDisplay.array(sale,"events"))if(e.isJsonObject()&&"RECEIPT".equals(FinanceState.str(e.getAsJsonObject(),"kind")))allReceipts.add(e.getAsJsonObject());
        receiptHead.addView(label("Receipts",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        receiptHead.addView(label(String.valueOf(allReceipts.size()),13,MUTED,true));receiptCard.addView(receiptHead);
        Map<String,JsonObject> reversed=reversals(sale);long running=0;
        for(JsonObject r:allReceipts){
            boolean balance=running>=expected;String id=FinanceState.str(r,"id");
            JsonObject reversal=reversed.get(id);
            if(reversal==null)running+=FinanceDisplay.number(r,"amountFcfa");
            detailValue(receiptCard,joined(displayWhen(r,"valueDate"),balance?"balance":"upfront"),
                money(FinanceDisplay.number(r,"amountFcfa")),reversal!=null);
            detailValue(receiptCard,"Bank reference",FinanceState.str(r,"bankReference"),reversal!=null);
            detailValue(receiptCard,"Recorded by",joined(FinanceState.str(r,"actorName"),FinanceState.str(r,"capacity")),reversal!=null);
            if(reversal!=null)receiptCard.addView(label("Reversed · "+FinanceState.str(reversal,"reason"),13,0xffb3402a,true));
        }
        if(allReceipts.isEmpty())receiptCard.addView(label("No receipts recorded",13,MUTED,false));
        body.addView(receiptCard);
        LinearLayout actions=row();actions.setGravity(Gravity.CENTER_VERTICAL);
        if(Arrays.asList(keys).contains("FINANCE_AUDIT")){
            TextView audit=detailButton("Audit trail",false,()->{
                closeDetail();showAudit(FinanceState.str(sale,"offerId"));
            });
            actions.addView(audit,new LinearLayout.LayoutParams(0,dp(52),1));
        }
        if(chief()){
            TextView record=detailButton("Record receipt",true,()->receiptDialog(sale));
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,dp(52),1);if(actions.getChildCount()>0)rp.leftMargin=dp(10);actions.addView(record,rp);
        }
        if(actions.getChildCount()>0){
            LinearLayout.LayoutParams actionSpace=new LinearLayout.LayoutParams(-1,-2);
            actionSpace.topMargin=dp(12);body.addView(actions,actionSpace);
        }
        presentDetail(root);
        if(!focusKind.isEmpty()){
            View focus;
            if(focusKind.contains("RECEIPT"))focus=receiptCard;
            else if(focusKind.contains("WAIV")||focusKind.contains("DISPATCH"))focus=timeline.getChildAt(4);
            else if(focusKind.contains("DELIVERY"))focus=timeline.getChildAt(5);
            else if(focusKind.contains("INVOICE"))focus=timeline.getChildAt(2);
            else focus=timeline.getChildAt(1);
            scroll.post(()->{
                android.graphics.Rect bounds=new android.graphics.Rect(0,0,focus.getWidth(),focus.getHeight());
                scroll.offsetDescendantRectToMyCoords(focus,bounds);
                scroll.scrollTo(0,Math.max(0,bounds.top-dp(12)));
            });
        }
    }
    private String formattedDate(String date){
        if(date.isEmpty())return "—";
        try{return LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH));}
        catch(Exception ignored){return date;}
    }
    private String focusDueDate(JsonObject sale){
        return formattedDate(dueDate(sale));
    }
    private String agreedBalanceTerm(JsonObject sale){
        String term=balanceTerm(sale);
        JsonObject delivery=sale.has("delivery")&&sale.get("delivery").isJsonObject()?sale.getAsJsonObject("delivery"):null;
        String delivered=delivery==null?"":FinanceState.str(delivery,"deliveryDate");
        return delivered.isEmpty()?term:term+" on "+formattedDate(delivered);
    }
    private long shortfall(JsonObject sale){
        return Math.max(0,FinanceDisplay.number(sale,"expectedUpfront")-FinanceDisplay.number(sale,"received"));
    }
    private ScrollView focusedScroll;
    private String currentTabKey(){
        if(tabs==null||keys==null||tabs.getSelectedTabPosition()<0||tabs.getSelectedTabPosition()>=keys.length)return "";
        return keys[tabs.getSelectedTabPosition()];
    }
    private void beginDetail(String mode){
        boolean open=detailPane!=null&&detailPane.getVisibility()==View.VISIBLE||detailDialog!=null&&detailDialog.isShowing();
        if(!open)detailOriginTab=currentTabKey();
        detailMode=mode;
    }
    private void presentDetail(View root){
        if(detailPane!=null){detailPane.setVisibility(View.VISIBLE);detailPane.removeAllViews();detailPane.addView(root);return;}
        if(detailDialog!=null&&detailDialog.isShowing()){
            detailDialog.setContentView(root);
        }else{
            final Dialog dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
            detailDialog=dialog;
            dialog.setCancelable(true);
            dialog.setContentView(root);
            dialog.setOnDismissListener(d->{
                if(detailDialog!=dialog)return;
                detailDialog=null;
                clearDetailState();
                returnToDetailOrigin();
            });
            dialog.show();
        }
        Window window=detailDialog.getWindow();
        if(window!=null){window.setLayout(-1,-1);window.setStatusBarColor(0xfff7f3eb);
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);}
    }
    private void clearDetailState(){
        selected=null;focusedSaleId="";focusedType="";focusedScroll=null;detailMode="";
    }
    private void returnToDetailOrigin(){
        if(!detailOriginTab.isEmpty()&&tabs!=null&&keys!=null){
            int index=Arrays.asList(keys).indexOf(detailOriginTab);
            if(index>=0&&tabs.getSelectedTabPosition()!=index)tabs.selectTab(tabs.getTabAt(index));
        }
        detailOriginTab="";
        if(!isFinishing())render();
    }
    private void refreshOpenDetail(){
        if(detailMode.isEmpty()||selected==null)return;
        String id=detailMode.equals("sale")?FinanceState.str(selected,"offerId"):focusedSaleId;
        for(JsonObject sale:sales())if(id.equals(FinanceState.str(sale,"offerId"))){
            if(detailMode.equals("sale"))detail(sale);
            else focusedDetail(sale,detailMode.equals("dispatch"));
            return;
        }
    }
    private void focusMenu(View anchor,JsonObject sale){
        LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));
        GradientDrawable surface=bg(0xffffffff,18);surface.setStroke(dp(1),0xffe4dac5);panel.setBackground(surface);
        PopupWindow popup=new PopupWindow(panel,dp(190),-2,true);
        popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        TextView item=label("Audit trail",15,INK,true);item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(14),0,dp(14),0);
        item.setOnClickListener(v->{popup.dismiss();closeDetail();showAudit(FinanceState.str(sale,"offerId"));});
        panel.addView(item,new LinearLayout.LayoutParams(-1,dp(48)));
        popup.showAsDropDown(anchor,anchor.getWidth()-dp(190),dp(4));
    }
    private void focusBanner(LinearLayout hero,boolean good,boolean dispatch,String message){
        LinearLayout banner=row();banner.setGravity(Gravity.TOP);
        GradientDrawable surface=bg(good?0xffdcece2:RED,17);
        surface.setStroke(dp(1),good?0xffbdd9c7:0xffe3b6a8);
        banner.setBackground(surface);banner.setPadding(dp(13),dp(11),dp(13),dp(11));
        ImageView icon=new ImageView(this);
        icon.setImageResource(dispatch?R.drawable.ic_attention_lock:R.drawable.ic_attention_clock);
        icon.setColorFilter(good?GREEN:0xff8c3122);banner.addView(icon,dp(22),dp(22));
        TextView text=label(message,15,good?GREEN:0xff782b1e,true);
        text.setPadding(dp(10),0,0,0);banner.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(16);hero.addView(banner,p);
    }
    private void focusAction(LinearLayout body,String title,boolean primary,Runnable action){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.topMargin=dp(14);
        body.addView(detailButton(title,primary,action),p);
    }
    private void focusedDetail(JsonObject sale,boolean dispatch){
        beginDetail(dispatch?"dispatch":"overdue");
        int savedScroll=focusedScroll==null?0:focusedScroll.getScrollY();
        boolean same=FinanceState.str(sale,"offerId").equals(focusedSaleId)&&
            (dispatch?"dispatch":"overdue").equals(focusedType);
        if(!same)savedScroll=0;
        focusedSaleId=FinanceState.str(sale,"offerId");focusedType=dispatch?"dispatch":"overdue";selected=sale;
        long total=FinanceDisplay.number(sale,"totalFcfa"),paid=FinanceDisplay.number(sale,"received");
        long outstanding=FinanceDisplay.number(sale,"outstanding"),expected=FinanceDisplay.number(sale,"expectedUpfront");
        long shortAmount=shortfall(sale),days=FinanceDisplay.overdueDays(sale);
        boolean waived=sale.has("waiver")&&sale.get("waiver").isJsonObject();
        boolean resolved=dispatch?(shortAmount==0||waived):outstanding==0;
        LinearLayout root=column();root.setPadding(dp(18),dp(8),dp(18),0);root.setBackgroundColor(0xfff7f3eb);
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(0,0,0,dp(6));
        ImageView back=circleIcon(R.drawable.ic_finance_back_chevron,"Back");
        back.setOnClickListener(v->closeDetail());header.addView(back,dp(44),dp(44));
        TextView title=label(dispatch?"Dispatch blocked":"Balance overdue",20,INK,true);title.setGravity(Gravity.CENTER);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        ImageView more=circleIcon(R.drawable.ic_more_horiz,"Audit trail");
        more.setOnClickListener(v->focusMenu(more,sale));header.addView(more,dp(44),dp(44));root.addView(header);
        ScrollView scroll=new ScrollView(this);focusedScroll=scroll;scroll.setFillViewport(true);
        LinearLayout body=column();body.setPadding(0,0,0,dp(20));scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout hero=detailCard(),identity=row();identity.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(20),dp(24),dp(20),dp(24));
        String buyer=FinanceState.str(sale,"buyerName");StringBuilder initials=new StringBuilder();
        for(String word:buyer.trim().split("\\s+"))if(!word.isEmpty()&&initials.length()<2)initials.append(word.substring(0,1).toUpperCase(Locale.ROOT));
        TextView avatar=label(initials.toString(),17,GREEN,true);avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(bg(0xffdcece2,40));identity.addView(avatar,dp(54),dp(54));
        LinearLayout identityText=column();identityText.setPadding(dp(12),0,0,0);
        identityText.addView(label(buyer,21,INK,true));
        identityText.addView(label(fullLot(sale)+" ·\n"+detailProduct(sale),13,MUTED,false));
        identity.addView(identityText,new LinearLayout.LayoutParams(0,-2,1));hero.addView(identity);
        LinearLayout pills=row();pills.setGravity(Gravity.CENTER_VERTICAL);
        String state=dispatch?(shortAmount==0?"Upfront received":"Invoiced · upfront pending"):
            (resolved?"Balance received":"Delivered · balance overdue");
        pills.addView(detailPill(state,resolved?GREEN:dispatch?0xff80601d:0xffb3402a,
            resolved?0xffdcece2:dispatch?AMBER:RED,false));
        if(FinanceDisplay.flag(sale,"isSimulation")){
            TextView sim=detailPill("SIM",MUTED,SAND,false);
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-2,-2);sp.leftMargin=dp(6);pills.addView(sim,sp);
        }
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2);pp.topMargin=dp(16);hero.addView(pills,pp);
        String invoice=FinanceState.str(sale,"invoiceNumber");
        if(!invoice.isEmpty()){
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-2,-2);ip.topMargin=dp(9);
            hero.addView(detailPill("Invoice "+invoice,MUTED,0xfffafafa,true),ip);
        }
        if(dispatch){
            focusBanner(hero,resolved,true,resolved?(waived?"Dispatch gate waived — confirmation is open":
                "Upfront received — dispatch confirmation is open"):
                "Dispatch blocked — upfront not recorded as received.\n"+money(shortAmount)+
                " expected. The pick stays staged; confirmation opens when the receipt is recorded.");
        }else{
            focusBanner(hero,resolved,false,resolved?"Balance received — nothing overdue on this sale":
                "Balance overdue — "+money(outstanding)+" was due "+focusDueDate(sale)+".\n"+
                days+" "+plural(days,"day","days")+" past due. The upfront was received; this is the remaining "+
                (100-FinanceDisplay.number(sale,"upfrontPercent"))+"%.");
        }
        bar(hero,sale);
        LinearLayout paidRow=row();paidRow.setGravity(Gravity.CENTER_VERTICAL);
        String paidAmount=FinanceDisplay.money(paid);
        TextView paidText=label("",13,MUTED,false);
        android.text.SpannableString styled=new android.text.SpannableString("Paid "+paidAmount+" of "+money(total));
        styled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),5,5+paidAmount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        styled.setSpan(new android.text.style.ForegroundColorSpan(INK),5,5+paidAmount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        paidText.setText(styled);paidRow.addView(paidText,new LinearLayout.LayoutParams(0,-2,1));
        paidRow.addView(label((total<=0?0:Math.min(100,Math.round(100.0*paid/total)))+"%",13,MUTED,true));
        hero.addView(paidRow);body.addView(hero);
        LinearLayout stats=row();
        if(dispatch){
            stat(stats,"Shortfall",FinanceDisplay.money(shortAmount),true);
            stat(stats,"Expected",FinanceDisplay.money(expected),false);
            stat(stats,"Received",FinanceDisplay.money(paid),false);
        }else{
            stat(stats,"Overdue",FinanceDisplay.money(outstanding),true);
            stat(stats,"Due date",focusDueDate(sale),false);
            stat(stats,"Days late",days+" "+plural(days,"day","days"),false);
        }
        for(int i=1;i<stats.getChildCount();i++){
            View child=stats.getChildAt(i);LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)child.getLayoutParams();
            p.leftMargin=dp(16);child.setLayoutParams(p);
        }
        LinearLayout.LayoutParams statsParams=new LinearLayout.LayoutParams(-1,-2);
        statsParams.topMargin=dp(16);body.addView(stats,statsParams);
        List<JsonObject> receipts=activeReceipts(sale);
        JsonObject delivery=sale.has("delivery")&&sale.get("delivery").isJsonObject()?sale.getAsJsonObject("delivery"):null;
        LinearLayout history=detailCard(),head=row();head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label(dispatch?"Why dispatch is held":"How it got here",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        head.addView(label(dispatch?"Gate":"History",13,MUTED,true));history.addView(head);
        if(dispatch)history.setPadding(dp(20),dp(22),dp(20),dp(22));
        if(dispatch){
            String approver=FinanceState.str(sale,"invoiceIssuedByName");
            timelineStep(history,"1 Approved","Approved in the portal by "+(approver.isEmpty()?"CFO/CEO":approver)+" · approval is not gated on payment",true,false,false,false);
            long split=FinanceDisplay.number(sale,"upfrontPercent");
            timelineStep(history,"2 Invoiced",joined("Invoice "+invoice,money(total),"terms "+split+" / "+(100-split)),!invoice.isEmpty(),false,false,false);
            timelineStep(history,"3 Upfront received",resolved&&!waived?receiptProof(receipts,expected,false):
                joined(money(shortAmount)+" still short",money(paid)+" recorded as received in the bank"),shortAmount==0,shortAmount>0,false,false);
            timelineStep(history,"4 Dispatch confirmation",resolved?"Confirmation is open for the Supervisor":
                "Locked for the Supervisor · pick stays staged until the receipt is recorded or the CEO waives the gate",
                false,resolved,false,true);
            for(int i=1;i<history.getChildCount();i++){
                View step=history.getChildAt(i);LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)step.getLayoutParams();
                p.topMargin=dp(5);step.setLayoutParams(p);
            }
            body.addView(history);
            LinearLayout saleCard=detailCard(),saleHead=row();saleHead.setGravity(Gravity.CENTER_VERTICAL);
            saleHead.addView(label("Sale",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
            saleHead.addView(label(FinanceState.str(sale,"destination"),13,MUTED,true));saleCard.addView(saleHead);
            detailValue(saleCard,"Agreed price",FinanceDisplay.money(FinanceDisplay.number(sale,"pricePerKgFcfa"))+" FCFA/kg",false);
            detailValue(saleCard,"Total",money(total),false);
            detailValue(saleCard,"Dispatch pick",resolved?"Staged · confirmation open":"Staged · confirmation locked",false);
            body.addView(saleCard);
        }else{
            LinearLayout owed=detailCard(),oh=row();oh.setGravity(Gravity.CENTER_VERTICAL);
            long split=FinanceDisplay.number(sale,"upfrontPercent");
            oh.addView(label("What is owed",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
            oh.addView(label("Terms "+split+" / "+(100-split),13,MUTED,true));owed.addView(oh);
            long upfrontReceived=0;
            for(JsonObject r:receipts){long amount=FinanceDisplay.number(r,"amountFcfa");if(upfrontReceived<expected){
                detailValue(owed,"Upfront received",joined(money(Math.min(amount,expected-upfrontReceived)),displayWhen(r,"valueDate")),false);
                detailValue(owed,"Bank reference",FinanceState.str(r,"bankReference"),false);
            }upfrontReceived+=amount;}
            // Keep the invoice total first in the breakdown.
            LinearLayout invoiceRow=detailValueStandalone("Invoice total",money(total));
            owed.addView(invoiceRow,1);
            detailValue(owed,"Balance due",joined(money(Math.max(0,total-expected)),focusDueDate(sale)),false);
            detailValue(owed,"Agreed balance term",agreedBalanceTerm(sale),false);
            detailValue(owed,"Outstanding",money(outstanding),false);
            LinearLayout.LayoutParams owedParams=new LinearLayout.LayoutParams(-1,-2);
            owedParams.topMargin=dp(16);body.addView(owed,owedParams);
            timelineStep(history,"1 Invoiced",joined("Invoice "+invoice,money(total),displayWhen(sale,"invoiceAt")),true,false,false,false,null,24);
            timelineStep(history,"2 Upfront received",receiptProof(receipts,expected,false),paid>=expected,paid<expected,false,false,null,24);
            timelineStep(history,"3 Delivered",delivery==null?"Awaiting delivery":joined(displayWhen(delivery,"deliveryDate"),
                "evidence: "+FinanceState.str(delivery,"evidenceNote")),delivery!=null,false,false,false,null,24);
            String overdueAmount=money(outstanding)+" overdue";
            timelineStep(history,"4 Balance received",resolved?receiptProof(receipts,expected,true):
                joined(overdueAmount,"due "+focusDueDate(sale),
                    days+" "+plural(days,"day","days")+" past due",agreedBalanceTerm(sale)),
                resolved,!resolved,!resolved,true,resolved?null:overdueAmount,24);
            history.setPadding(dp(20),dp(22),dp(20),dp(22));
            LinearLayout.LayoutParams historyParams=new LinearLayout.LayoutParams(-1,-2);
            historyParams.topMargin=dp(16);body.addView(history,historyParams);
        }
        if(chief()&&(dispatch?shortAmount>0:!resolved))focusAction(body,"Record receipt",true,()->receiptDialog(sale));
        if(dispatch && "CEO".equals(capacity)&&!resolved&&!waived){
            LinearLayout waive=row();waive.setGravity(Gravity.CENTER);
            GradientDrawable surface=bg(AMBER,30);surface.setStroke(dp(1),0xffdfcb9d);
            waive.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),surface,null));
            ImageView lock=new ImageView(this);lock.setImageResource(R.drawable.ic_attention_lock);
            lock.setColorFilter(0xff80601d);waive.addView(lock,dp(22),dp(22));
            TextView caption=label("Waive dispatch gate",15,0xff80601d,true);
            caption.setPadding(dp(8),0,0,0);waive.addView(caption);
            waive.setContentDescription("Waive dispatch gate");
            waive.setOnClickListener(v->reasonDialog(sale,null,"WAIVER","GATE_WAIVER_RECORDED"));
            LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,dp(48));wp.topMargin=dp(14);body.addView(waive,wp);
        }
        focusAction(body,"View sale payment",false,()->detail(sale));
        String note=dispatch?("CEO".equals(capacity)&&!resolved?"Only the CEO can waive this gate. The reason stays on the sale and audit trail.":""):
            "Buyer follow-up sits with Muhamadue. The overdue state clears only when the receipt is recorded.";
        if(!note.isEmpty()){
            LinearLayout noteRow=row();noteRow.setGravity(Gravity.TOP);noteRow.setPadding(0,dp(12),0,0);
            ImageView noteIcon=new ImageView(this);noteIcon.setImageResource(dispatch?R.drawable.ic_attention_lock:R.drawable.ic_attention_clock);
            noteIcon.setColorFilter(GREEN);noteRow.addView(noteIcon,dp(20),dp(20));
            TextView noteText=label(note,13,MUTED,true);noteText.setPadding(dp(8),0,0,0);
            noteRow.addView(noteText,new LinearLayout.LayoutParams(0,-2,1));body.addView(noteRow);
        }
        presentDetail(root);
        final int y=savedScroll;scroll.post(()->scroll.scrollTo(0,y));
    }
    private LinearLayout detailValueStandalone(String key,String value){
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(0,dp(6),0,dp(6));
        line.addView(label(key,13,MUTED,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView right=label(value,14,INK,true);right.setGravity(Gravity.END);
        line.addView(right,new LinearLayout.LayoutParams(0,-2,1));return line;
    }
    private void detailValue(LinearLayout box,String key,String value,boolean reversed){
        if(box.getChildCount()>1){View divider=new View(this);divider.setBackgroundColor(0xffe4dac5);
            box.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}
        LinearLayout row=row();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(6),0,dp(6));
        TextView left=label(key,13,MUTED,true),right=label(value,14,INK,true);right.setGravity(Gravity.END);
        if(reversed){left.setPaintFlags(left.getPaintFlags()|android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            right.setPaintFlags(right.getPaintFlags()|android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);}
        row.addView(left,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(right,new LinearLayout.LayoutParams(0,-2,1));box.addView(row);
    }
    private TextView detailButton(String title,boolean primary,Runnable run){
        TextView button=label(title,15,primary?WHITE:INK,true);button.setGravity(Gravity.CENTER);
        button.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),
            bg(primary?GREEN:SAND,30),null));button.setOnClickListener(v->run.run());return button;
    }
    private void closeDetail(){
        if(detailDialog!=null){Dialog current=detailDialog;current.dismiss();return;}
        if(detailPane!=null){detailPane.removeAllViews();detailPane.setVisibility(View.GONE);}
        clearDetailState();returnToDetailOrigin();
    }
    private void showAudit(String saleId){
        int index=Arrays.asList(keys).indexOf("FINANCE_AUDIT");
        if(index>=0){
            tabs.selectTab(tabs.getTabAt(index));
            auditSaleId=saleId;auditFilter="All";render();
        }
    }
    private String auditCategory(String kind){
        if(kind.contains("REVERS"))return "Reversals";
        if((kind.contains("WAIVER")||kind.contains("WAIVED")))return "Waivers";
        if(kind.contains("RECEIPT")&&!kind.contains("ALERT"))return "Receipts";
        return "All";
    }
    private String auditTitle(String kind){
        switch(kind){
            case "RECEIPT_RECORDED":return "Receipt recorded";
            case "RECEIPT_REVERSED":return "Receipt reversed";
            case "SALE_APPROVED":return "Sale approved";
            case "SALE_REJECTED":return "Sale rejected";
            case "GATE_WAIVER_RECORDED":case "DISPATCH_WAIVED":return "Gate waiver recorded";
            case "DELIVERY_RECORDED":return "Delivery recorded";
            case "DELIVERY_REVERSED":return "Delivery reversed";
            case "DISPATCH_BLOCKED":return "Dispatch blocked";
            case "INVOICE_GENERATED":return "Invoice generated";
            case "INVOICE_ISSUED":return "Invoice issued";
            case "DISPOSAL_LOSS_RECORDED":return "Disposal loss recorded";
            default:
                String text=kind.replace('_',' ').toLowerCase(Locale.ENGLISH);
                return text.isEmpty()?"Finance event":Character.toUpperCase(text.charAt(0))+text.substring(1);
        }
    }
    private JsonObject auditSource(JsonObject sale,String id){
        if(sale==null||id.isEmpty())return null;
        for(JsonElement e:FinanceDisplay.array(sale,"events"))if(e.isJsonObject()&&id.equals(FinanceState.str(e.getAsJsonObject(),"id")))return e.getAsJsonObject();
        return null;
    }
    private String auditTime(long millis){
        if(millis<=0)return "";
        return new SimpleDateFormat("d MMM yyyy, HH:mm",Locale.ENGLISH).format(new Date(millis));
    }
    private String auditMoney(JsonObject event,JsonObject source,JsonObject sale){
        for(JsonObject o:new JsonObject[]{event,source}){
            if(o==null)continue;
            for(String key:new String[]{"amountFcfa","reversedAmountFcfa","totalFcfa","lossFcfa"})
                if(o.has(key)&&!o.get(key).isJsonNull())return money(FinanceDisplay.number(o,key));
        }
        String kind=FinanceState.str(event,"kind");
        if(sale!=null&&(kind.contains("APPROV")||kind.contains("INVOICE")))return money(FinanceDisplay.number(sale,"totalFcfa"));
        return "";
    }
    private void auditList(String saleId,LinearLayout target){
        String selectedId=saleId!=null?saleId:auditSaleId;
        com.google.android.material.chip.ChipGroup chips=new com.google.android.material.chip.ChipGroup(this);
        chips.setChipSpacingHorizontal(dp(6));chips.setChipSpacingVertical(dp(4));
        for(String name:new String[]{"All","Receipts","Reversals","Waivers"}){
            boolean active=auditFilter.equals(name);
            com.google.android.material.chip.Chip chip=new com.google.android.material.chip.Chip(this);
            chip.setText(name);chip.setTextSize(13);chip.setTypeface(ResourcesCompat.getFont(this,R.font.manrope_semibold));
            chip.setTextColor(active?WHITE:MUTED);
            chip.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(active?INK:0xfff7f3eb));
            chip.setChipStrokeColor(android.content.res.ColorStateList.valueOf(0xffe4dac5));
            chip.setChipStrokeWidth(active?0:dp(1));chip.setChipMinHeight(dp(40));
            chip.setEnsureMinTouchTargetSize(false);chip.setCheckable(false);
            chip.setOnClickListener(v->{auditFilter=name;render();});chips.addView(chip);
        }
        target.addView(chips);
        if(selectedId!=null&&!("COMMERCIAL_DIRECTOR".equals(capacity))){
            TextView scope=label("Sale: "+selectedId+"  ·  Show all",13,GREEN,true);
            scope.setOnClickListener(v->{auditSaleId=null;auditFilter="All";render();});target.addView(scope);
        }
        Map<String,JsonObject> saleMap=new HashMap<>();
        for(JsonObject sale:sales())saleMap.put(FinanceState.str(sale,"offerId"),sale);
        List<JsonObject> events=new ArrayList<>();
        for(JsonElement el:FinanceDisplay.array(data,"audit"))if(el.isJsonObject()){
            JsonObject e=el.getAsJsonObject();String id=FinanceState.str(e,"saleId");
            JsonObject sale=saleMap.get(id);
            if("COMMERCIAL_DIRECTOR".equals(capacity) && (sale==null || !sessionManager.getUserUid().equals(FinanceState.str(sale,"createdBy"))))continue;
            if(selectedId!=null&&!selectedId.equals(id))continue;
            if(!"All".equals(auditFilter)&&!auditFilter.equals(auditCategory(FinanceState.str(e,"kind"))))continue;
            events.add(e);
        }
        events.sort((a,b)->Long.compare(FinanceDisplay.number(b,"createdAt"),FinanceDisplay.number(a,"createdAt")));
        LinearLayout card=detailCard();
        for(int i=0;i<events.size();i++){
            JsonObject e=events.get(i),sale=saleMap.get(FinanceState.str(e,"saleId"));
            if(i>0){View divider=new View(this);divider.setBackgroundColor(0xffe4dac5);
                card.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}
            auditRow(card,e,sale);
        }
        if(events.isEmpty())card.addView(label("No audit events match this view.",15,MUTED,false));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(10);target.addView(card,cp);
    }
    private void auditRow(LinearLayout card,JsonObject event,JsonObject sale){
        String kind=FinanceState.str(event,"kind"),category=auditCategory(kind);
        JsonObject source=auditSource(sale,FinanceState.str(event,"sourceId"));
        boolean reverse=kind.contains("REVERS"),waiver=(kind.contains("WAIVER")||kind.contains("WAIVED")),receipt="Receipts".equals(category);
        int icon=reverse?R.drawable.ic_audit_reverse:waiver||kind.contains("BLOCKED")?R.drawable.ic_audit_warning:receipt?R.drawable.ic_audit_receipt:
            kind.contains("APPROV")?R.drawable.ic_audit_shield:R.drawable.ic_audit_document;
        int tint=reverse?0xffb3402a:waiver||kind.contains("BLOCKED")?0xff80601d:GREEN;
        int tintBg=reverse?RED:waiver||kind.contains("BLOCKED")?SAND:0xffdcece2;
        LinearLayout line=row();line.setGravity(Gravity.TOP);line.setPadding(0,dp(12),0,dp(12));
        ImageView glyph=new ImageView(this);glyph.setImageResource(icon);glyph.setColorFilter(tint);
        glyph.setBackground(bg(tintBg,12));glyph.setPadding(dp(9),dp(9),dp(9),dp(9));
        line.addView(glyph,dp(38),dp(38));
        LinearLayout text=column();text.setPadding(dp(12),0,0,0);
        String title=auditTitle(kind);
        String receiptType=FinanceState.str(event,"receiptType");
        if(receipt&&("upfront".equalsIgnoreCase(receiptType)||"balance".equalsIgnoreCase(receiptType)))title+=" — "+receiptType.toLowerCase(Locale.ENGLISH);
        text.addView(label(title,16,INK,true));
        if(kind.equals("INVOICE_ISSUED") && !FinanceState.str(event,"invoiceNumber").isEmpty())
            text.addView(label(FinanceState.str(event,"invoiceNumber"),14,MUTED,false));
        String lot=sale==null?FinanceState.str(event,"saleId"):shortLot(sale);
        String buyer=sale==null?FinanceState.str(event,"buyerName"):FinanceState.str(sale,"buyerName");
        text.addView(label(joined(lot,buyer,auditMoney(event,source,sale)),14,MUTED,false));
        if(reverse && source!=null){
            JsonObject original=auditSource(sale,FinanceState.str(source,"reversesId"));
            if(original!=null){
                String before=FinanceState.str(original,"bankReference");
                String after=FinanceState.str(event,"newBankReference");
                if(!before.isEmpty())text.addView(label("Before: ref "+before+(after.isEmpty()?"":" → After: ref "+after),14,MUTED,false));
            }
        }
        String evidence=joined(FinanceState.str(event,"bankReference").isEmpty()?"":"Bank ref "+FinanceState.str(event,"bankReference"),
            FinanceState.str(event,"valueDate").isEmpty()?"":"value date "+displayWhen(event,"valueDate"));
        if(!evidence.isEmpty())text.addView(label(evidence,14,MUTED,false));
        String actor=FinanceState.str(event,"actorName"),capacityName=FinanceState.str(event,"capacity");
        String actorLine=joined(actor+(capacityName.isEmpty()?"":" ("+capacityName+")"),auditTime(FinanceDisplay.number(event,"createdAt")));
        TextView actorText=label(actorLine,14,MUTED,false);
        if(!actor.isEmpty()){
            android.text.SpannableString styled=new android.text.SpannableString(actorLine);
            styled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),0,actor.length()+(capacityName.isEmpty()?0:capacityName.length()+3),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            actorText.setText(styled);
        }
        text.addView(actorText);
        String reason=FinanceState.str(event,"reason");
        if(!reason.isEmpty())text.addView(label("Reason: “"+reason+"”",14,MUTED,false));
        line.addView(text,new LinearLayout.LayoutParams(0,-2,1));card.addView(line);
        if(sale!=null)line.setOnClickListener(v->detail(sale,kind));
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
        stylePicker(picker,names);
        field(form,"Sale",picker);
        EditText amount=input(form,"Amount received (FCFA)","",true);
        TextView hint=label("",13,MUTED,false);form.addView(hint);
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int i,long id){
                JsonObject s=open.get(i);
                long needed=FinanceDisplay.overdueDays(s)>0?0:Math.max(0,FinanceDisplay.number(s,"expectedUpfront")-FinanceDisplay.number(s,"received"));
                amount.setText(String.valueOf(needed>0?needed:FinanceDisplay.number(s,"outstanding")));
                hint.setText("Expected upfront: "+money(FinanceDisplay.number(s,"expectedUpfront"))+
                    ". Enter the amount actually received.");
            }
        });
        LinearLayout required=row();
        required.setBaselineAligned(false);
        LinearLayout referenceColumn=column(),dateColumn=column();
        required.addView(referenceColumn,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams dateParams=new LinearLayout.LayoutParams(0,-2,1);
        dateParams.leftMargin=dp(12);
        required.addView(dateColumn,dateParams);
        form.addView(required);
        EditText reference=input(referenceColumn,"Bank reference","",false);
        reference.setSingleLine(true);
        reference.setHint("TRF-884120");
        TextView date=dateField(dateColumn,"Value date");
        requiredCaption(referenceColumn); requiredCaption(dateColumn);
        for(View control:new View[]{reference,date}){
            ViewGroup.LayoutParams params=control.getLayoutParams();
            params.height=dp(52);control.setLayoutParams(params);
        }
        TextView bank=label("Company bank account",16,INK,false);
        bank.setGravity(Gravity.CENTER_VERTICAL);bank.setMinHeight(dp(52));
        bank.setPadding(dp(16),0,dp(16),0);bank.setBackground(inputSurface());
        field(form,"Received into",bank);
        evidenceField(form,"Bank advice (optional)");
        showForm("Record receipt",form,"Record receipt",()->{
            long value;
            try{value=Long.parseLong(amount.getText().toString().trim().replace(",",""));}catch(Exception e){amount.setError("Enter a whole FCFA amount");return false;}
            if(value<=0){amount.setError("Amount must be greater than zero");return false;}
            String ref=reference.getText().toString().trim();
            if(ref.isEmpty()){reference.setError("Give the bank reference — a receipt without one cannot be reconciled.");return false;}
            String day=String.valueOf(date.getTag());
            if(LocalDate.parse(day).isAfter(LocalDate.now())){date.setError("Value date cannot be in the future");return false;}
            JsonObject f=new JsonObject();f.addProperty("amountFcfa",value);f.addProperty("bankReference",ref);
            f.addProperty("valueDate",day);f.addProperty("bankAccount","Company bank account");
            addEvidence(f);
            submit("RECEIPT",open.get(picker.getSelectedItemPosition()),f,"RECEIPT_RECORDED");return true;
        });
    }
    private void reasonDialog(JsonObject sale,JsonObject original,String kind,String audit){
        LinearLayout form=column();
        if(kind.equals("WAIVER")){
            FrameLayout warning=new FrameLayout(this);
            GradientDrawable surface=bg(AMBER,17);surface.setStroke(dp(1),0xffdfcb9d);
            warning.setBackground(surface);warning.setPadding(dp(14),dp(14),dp(14),dp(14));
            LinearLayout line=row();line.setGravity(Gravity.TOP);
            ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_audit_warning);
            icon.setColorFilter(0xff805d11);line.addView(icon,dp(22),dp(22));
            TextView message=label("CEO only. This lets the truck leave before the "+money(shortfall(sale))+
                " upfront is recorded received. The waiver, your name and the reason stay on the sale, approval screen and audit trail.",15,0xff805d11,true);
            message.setPadding(dp(10),0,0,0);line.addView(message,new LinearLayout.LayoutParams(0,-2,1));
            warning.addView(line);form.addView(warning);
        }
        EditText reason=input(form,"Reason (required)","",false);
        reason.setMinLines(3);
        if(kind.equals("WAIVER")){
            reason.setGravity(Gravity.TOP|Gravity.START);
            ViewGroup.LayoutParams reasonSize=reason.getLayoutParams();reasonSize.height=dp(96);reason.setLayoutParams(reasonSize);
            reason.setHint("Why is this lot leaving before the upfront is recorded?");
            View caption=form.getChildAt(form.getChildCount()-2);
            if(caption instanceof TextView){
                android.text.SpannableString text=new android.text.SpannableString("Reason (required)");
                text.setSpan(new android.text.style.ForegroundColorSpan(0xffb3402a),7,text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ((TextView)caption).setText(text);
            }
            form.addView(label("Recorded by "+sessionManager.getUserName()+
                " (CEO). The upfront stays outstanding until the receipt is recorded — a waiver is not a payment.",13,MUTED,false));
        }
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
                    data=merged;render();
                    refreshOpenDetail();
                    Toast.makeText(this,"Recorded · syncing to the portal",Toast.LENGTH_SHORT).show();
                    load();
                });
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage()==null?"Could not record":e.getMessage(),Toast.LENGTH_LONG).show());}
        }).start();
    }
    private interface Save { boolean save(); }
    private void reverseReceiptPicker(JsonObject sale,List<JsonObject> receipts){
        LinearLayout rows=column();
        List<Runnable> choices=new ArrayList<>();
        for(int i=0;i<receipts.size();i++){
            JsonObject receipt=receipts.get(i);
            String choice=joined(money(FinanceDisplay.number(receipt,"amountFcfa")),
                FinanceState.str(receipt,"bankReference"),displayWhen(receipt,"valueDate"));
            TextView row=label(choice,16,INK,true);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinHeight(dp(56));
            row.setPadding(dp(16),dp(10),dp(16),dp(10));
            GradientDrawable surface=bg(WHITE,16);
            android.content.res.ColorStateList ripple=android.content.res.ColorStateList.valueOf(0x220E6B3C);
            row.setBackground(new android.graphics.drawable.RippleDrawable(ripple,surface,null));
            LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,-2);
            rows.addView(row,rowParams);
            choices.add(()->reasonDialog(sale,receipt,"RECEIPT_REVERSAL","RECEIPT_REVERSED"));
            if(i<receipts.size()-1){
                View divider=new View(this);divider.setBackgroundColor(0xffe9e1cf);
                LinearLayout.LayoutParams dividerParams=new LinearLayout.LayoutParams(-1,dp(1));
                dividerParams.setMargins(dp(12),dp(5),dp(12),dp(5));
                rows.addView(divider,dividerParams);
            }
        }
        FinanceFormDialog dialog=new FinanceFormDialog();
        dialog.title="Reverse receipt";dialog.form=rows;dialog.choiceActions=choices;dialog.choiceMode=true;
        dialog.show(getSupportFragmentManager(),"reverse-receipt-picker");
    }
    private void showForm(String title,LinearLayout form,String confirm,Save save){
        showForm(title,form,confirm,save,true);
    }
    private void showForm(String title,LinearLayout form,String confirm,Save save,boolean separateActions){
        FinanceFormDialog dialog=new FinanceFormDialog();
        dialog.title=title; dialog.form=form; dialog.confirm=confirm; dialog.save=save;dialog.separateActions=separateActions;
        dialog.show(getSupportFragmentManager(),"finance-form");
    }
    /** Uses the same rounded sheet, close control and actions as other Farm dialogs. */
    public static class FinanceFormDialog extends FarmDialogFragment {
        private String title,confirm;
        private LinearLayout form;
        private Save save;
        private boolean choiceMode;
        private boolean separateActions=true;
        private List<Runnable> choiceActions;
        private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
        @Override protected int pinnedHeaderChildCount(){return 1;}
        @Override protected boolean shouldSeparateSheetActions(){return separateActions;}
        @Override protected int maxSheetBodyHeightDp(){return 720;}
        @Override public Dialog onCreateDialog(Bundle state){
            if(form==null || (!choiceMode&&save==null)){
                return new Dialog(requireContext());
            }
            LinearLayout body=new LinearLayout(requireContext());
            body.setOrientation(LinearLayout.VERTICAL);
            body.setFocusableInTouchMode(true);
            body.requestFocus();
            TextView heading=new TextView(requireContext());
            heading.setText(title);
            heading.setPadding(0,0,dp(44),dp(16));
            body.addView(heading);
            body.addView(form,new LinearLayout.LayoutParams(-1,-2));
            form.clearFocus();
            LinearLayout actions=new LinearLayout(requireContext());
            Button cancel=new Button(requireContext());
            cancel.setText("Cancel");cancel.setAllCaps(false);cancel.setTextColor(INK);cancel.setBackground(pillBackground(SAND));
            if(choiceMode){
                actions.addView(cancel,new LinearLayout.LayoutParams(-1,dp(60)));
            }else{
                Button submit=new Button(requireContext());submit.setText(confirm);submit.setAllCaps(false);
                boolean destructive="Deactivate".equalsIgnoreCase(confirm);
                submit.setTextColor(destructive?0xffb3402a:WHITE);
                submit.setBackground(pillBackground(destructive?RED:GREEN));
                actions.addView(cancel,new LinearLayout.LayoutParams(0,dp(60),1));
                LinearLayout.LayoutParams primary=new LinearLayout.LayoutParams(0,dp(60),1);
                primary.leftMargin=dp(12);
                actions.addView(submit,primary);
                submit.setOnClickListener(v->{if(save.save())dismiss();});
            }
            LinearLayout.LayoutParams actionParams=new LinearLayout.LayoutParams(-1,-2);
            actionParams.topMargin=dp(24);
            body.addView(actions,actionParams);
            cancel.setOnClickListener(v->dismiss());
            if(choiceMode&&choiceActions!=null){
                for(int i=0;i<form.getChildCount();i++){
                    View child=form.getChildAt(i);
                    if(!(child instanceof TextView))continue;
                    final int choiceIndex=choicesForChild(form,i);
                    if(choiceIndex<0||choiceIndex>=choiceActions.size())continue;
                    child.setOnClickListener(v->{
                        Runnable choice=choiceActions.get(choiceIndex);
                        dismiss();
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(choice);
                    });
                }
            }
            return new MaterialAlertDialogBuilder(requireContext()).setView(body).create();
        }
        private GradientDrawable pillBackground(int color){GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(dp(32));return shape;}
        private int choicesForChild(LinearLayout parent,int childIndex){
            int row=0;
            for(int i=0;i<=childIndex;i++)if(parent.getChildAt(i) instanceof TextView)row++;
            return row-1;
        }
        @Override public void onStart(){
            super.onStart();
            if(form==null || (!choiceMode&&save==null))dismissAllowingStateLoss();
        }
    }
    private void stylePicker(Spinner picker,List<String> names){
        picker.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names){
            @Override public View getView(int position,View convertView,ViewGroup parent){
                TextView text=label(getItem(position),16,INK,false);
                text.setGravity(Gravity.CENTER_VERTICAL);
                text.setMinHeight(dp(52));text.setPadding(dp(16),dp(8),dp(40),dp(8));
                return text;
            }
        });
        picker.setBackground(inputSurface());
        picker.setMinimumHeight(dp(52));
        Drawable arrow=androidx.core.content.ContextCompat.getDrawable(this,R.drawable.ic_chevron_down);
        if(arrow!=null){
            arrow=arrow.mutate();arrow.setTint(MUTED);
            LayerDrawable layers=new LayerDrawable(new Drawable[]{inputSurface(),arrow});
            layers.setLayerSize(1,dp(20),dp(20));
            layers.setLayerGravity(1,Gravity.END|Gravity.CENTER_VERTICAL);
            layers.setLayerInsetRight(1,dp(14));
            picker.setBackground(layers);
        }
    }
    private void requiredCaption(LinearLayout column){
        if(column.getChildCount()==0 || !(column.getChildAt(0) instanceof TextView))return;
        TextView caption=(TextView)column.getChildAt(0);
        String text=caption.getText()+"\n(required)";
        android.text.SpannableString styled=new android.text.SpannableString(text);
        styled.setSpan(new android.text.style.ForegroundColorSpan(0xffb3402a),
            text.indexOf("(required)"),text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        caption.setText(styled);
    }
    private TextView dateField(LinearLayout form,String title){
        TextView date=label(displayDate(LocalDate.now()),16,INK,false);
        date.setPadding(dp(16),0,dp(16),0);date.setGravity(Gravity.CENTER_VERTICAL);date.setMinHeight(dp(52));date.setBackground(inputSurface());date.setTag(LocalDate.now().toString());
        field(form,title,date);
        date.setOnClickListener(v->{LocalDate d=LocalDate.parse(String.valueOf(date.getTag()));
            new DatePickerDialog(this,(p,y,m,day)->{String value=LocalDate.of(y,m+1,day).toString();date.setTag(value);date.setText(displayDate(LocalDate.parse(value)));},
                d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();});
        return date;
    }
    private String displayDate(LocalDate date){
        return date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH));
    }
    private EditText input(LinearLayout form,String title,String initial,boolean numeric){
        EditText edit=new EditText(this);edit.setText(initial);edit.setTextSize(16);edit.setTextColor(INK);
        if(numeric)edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        edit.setMinHeight(dp(52));edit.setPadding(dp(16),dp(10),dp(16),dp(10));edit.setBackground(inputSurface());field(form,title,edit);return edit;
    }
    private void field(LinearLayout box,String title,View view){
        TextView caption=label(title,14,MUTED,true);
        LinearLayout.LayoutParams captionParams=new LinearLayout.LayoutParams(-1,-2);
        captionParams.topMargin=dp(12);
        box.addView(caption,captionParams);
        box.addView(view);
    }
    private TextView label(String text,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(color);
        t.setPadding(0,dp(4),0,dp(4));
        t.setTypeface(ResourcesCompat.getFont(this,bold?R.font.manrope_extrabold:R.font.manrope_medium));return t;
    }
    private GradientDrawable inputSurface(){
        GradientDrawable surface=bg(0xfff6f1e7,16);
        surface.setStroke(dp(1),0xffe9e1cf);return surface;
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
