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
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.utils.*;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.*;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;

public class FinanceHubActivity extends FinanceOverviewScreen {
    TextView paymentEvidenceStatus;
    boolean approvalsQueueOpen;
    boolean expenseCategoriesOpen;
    boolean recurringTemplatesOpen;
    boolean expenseReportsOpen;
    boolean recurringTemplateDetailOpen;
    boolean recurringDetailFromHome;
    boolean recurringEditorOpen;
    boolean expenseReportDetailOpen;
    boolean recurringListenerError;
    private com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity receiptExpenseTarget;

    void pickExpenseReceipt(com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity expense,TextView button){
        receiptExpenseTarget=expense;evidencePicker=button;
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        pick.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","image/*"});startActivityForResult(pick,4721);
    }

    @Override protected void onActivityResult(int request,int result,Intent intent) {
        super.onActivityResult(request,result,intent);
        if(request==4722){if(result==RESULT_OK&&intent!=null&&intent.getData()!=null)RecurringTemplatesScreen.contractPicked(this,intent.getData());return;}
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
                runOnUiThread(()->{if(receiptExpenseTarget!=null){com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity expense=receiptExpenseTarget;receiptExpenseTarget=null;evidencePicker=null;ExpenseLifecycle.attachReceipt(this,expense,file,display,message->runOnUiThread(()->{Toast.makeText(this,message,Toast.LENGTH_LONG).show();ExpenseDetailScreen.show(this,expense,null);}));return;}pendingEvidence=file;pendingEvidenceName=display;if(target!=null){
                    target.setText(display);
                    setPaymentEvidenceAttached();
                    if(target.getParent() instanceof ViewGroup){
                        ViewGroup parent=(ViewGroup)target.getParent();View required=parent.findViewWithTag("attachment_required");
                        if(required instanceof TextView){((TextView)required).setText("ATTACHED");((TextView)required).setTextColor(FinanceHubState.MUTED);}
                        else {View optional=parent.findViewWithTag("attachment_optional");if(optional!=null)optional.setVisibility(View.GONE);}
                    }
                    androidx.fragment.app.Fragment active=getSupportFragmentManager().findFragmentByTag("finance-form");if(active instanceof FinanceUi.FinanceFormDialog){FinanceUi.FinanceFormDialog dialog=(FinanceUi.FinanceFormDialog)active;if(dialog.form!=null){View route=dialog.form.findViewById(R.id.expense_route_refresh);Object refresh=route==null?null:route.getTag(R.id.expense_route_refresh);if(refresh instanceof Runnable)((Runnable)refresh).run();dialog.refreshActions();}}
                }});
            } catch(Exception e) {runOnUiThread(()->Toast.makeText(this,"Could not attach file",Toast.LENGTH_LONG).show());}
        }).start();
    }

    private void setPaymentEvidenceAttached() {
        View status=paymentEvidenceStatus;
        if(status==null||!status.isAttachedToWindow()){
            androidx.fragment.app.Fragment fragment=getSupportFragmentManager().findFragmentByTag("finance-form");
            if(fragment instanceof FinanceUi.FinanceFormDialog){
                FinanceUi.FinanceFormDialog dialog=(FinanceUi.FinanceFormDialog)fragment;
                if(dialog.getDialog()!=null&&dialog.getDialog().getWindow()!=null)status=dialog.getDialog().getWindow().getDecorView().findViewWithTag("payment_evidence_status");
            }
        }
        if(status instanceof TextView){paymentEvidenceStatus=(TextView)status;paymentEvidenceStatus.setText("ATTACHED");paymentEvidenceStatus.setTextColor(FinanceHubState.MUTED);paymentEvidenceStatus.setBackground(bg(0xfff6f1e7,24));}
    }

    @Override protected int getLayoutResourceId(){return R.layout.activity_finance_hub;}
    @Override protected int getCurrentNavItem(){return 2;}
    @Override protected boolean checkRoleAccess(){
        return AccessMap.canOpenScreen("FinanceHubActivity",sessionManager.getUserRole(),sessionManager.getBusinessRoles());
    }
    @Override protected String getAccessDeniedMessage(){return AccessMap.hubDeniedMessage(2);}
    String financeCurrentUserName(){return sessionManager.getUserName();}
    @Override protected void onHubCreate(Bundle state) {
        capacity=AccessMap.financeCapacity(sessionManager.getUserRole(),sessionManager.getBusinessRoles());
        keys=AccessMap.hubTabs(2,sessionManager.getUserRole(),sessionManager.getBusinessRoles());
        if(keys.length==0){finish();return;}
        TextView title=findViewById(R.id.financeTitleText);
        if(title!=null)title.setText("Finance");
        TextView date=findViewById(R.id.financeDateText);
        if(date!=null)date.setText(new SimpleDateFormat("EEE, MMM d",Locale.getDefault()).format(new Date()));
        wireNotificationBell(R.id.financeNotificationButton);
        View profile=findViewById(R.id.financeProfileButton);
        if(profile instanceof TextView)((TextView)profile).setText(new com.afrinuts.farmos.data.local.entity.UserEntity(sessionManager.getUserName(),null,null,null,null).getInitials());
        if(profile!=null)profile.setOnClickListener(v->showAccountMenu(profile));
        tabs=findViewById(R.id.tabLayout); fab=findViewById(R.id.fabAdd);
        if(tabs!=null){tabs.setTabMode(TabLayout.MODE_FIXED);tabs.setTabGravity(TabLayout.GRAVITY_FILL);tabs.setBackground(bg(0xffefe8d8,30));}
        detailPane=findViewById(R.id.detailContainer);
        financeScroll=findViewById(R.id.financeScroll);
        content=findViewById(R.id.financeScreenContent);
        chartSticky=findViewById(R.id.chartSticky);
        accountDetailSticky=findViewById(R.id.accountDetailSticky);
        journalEntrySticky=findViewById(R.id.journalEntrySticky);
        trialBalanceSticky=findViewById(R.id.trialBalanceSticky);
        profitLossSticky=findViewById(R.id.profitLossSticky);
        balanceSheetSticky=findViewById(R.id.balanceSheetSticky);
        marginSticky=findViewById(R.id.marginSticky);
        arapSticky=findViewById(R.id.arapSticky);
        for(String key:keys){String text=key.equals("SALE_PAYMENTS")?"Sales":key.equals("EXPENSES")?"Expenses":key.equals("FINANCE_AUDIT")?"Audit":key.equals("ACCOUNTING")?"Accounting":"Overview";TextView tabText=label(text,11,MUTED,true);tabText.setSingleLine(true);tabText.setGravity(Gravity.CENTER);tabText.setHorizontallyScrolling(false);tabs.addTab(tabs.newTab().setCustomView(tabText));}
        tabs.post(this::configureTabSizing);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener(){
            public void onTabSelected(TabLayout.Tab t){
                if(!"EXPENSES".equals(keys[t.getPosition()])){ExpenseReportsScreen.clearDrill();approvalsQueueOpen=false;expenseCategoriesOpen=false;recurringTemplatesOpen=false;recurringTemplateDetailOpen=false;expenseReportsOpen=false;expenseReportDetailOpen=false;}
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

    private final android.os.Handler dayHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable dayRefresh=new Runnable(){
        @Override public void run(){
            render();refreshOpenDetail();scheduleDayRefresh();
        }
    };

    @Override protected void onResume(){
        super.onResume();scheduleDayRefresh();render();refreshOpenDetail();
    }
    @Override protected void onPause(){
        dayHandler.removeCallbacks(dayRefresh);super.onPause();
    }

    /** Uses the same rounded sheet, close control and actions as other Farm dialogs. */

    private void configureTabSizing(){
        if(tabs==null)return;
        boolean chiefTabs=tabs.getTabCount()==5;
        if(!chiefTabs){
            tabs.setTabMode(TabLayout.MODE_FIXED);
            tabs.setTabGravity(TabLayout.GRAVITY_FILL);
            styleTabs(tabs.getSelectedTabPosition());
            return;
        }
        ViewGroup strip=tabs.getChildCount()>0&&tabs.getChildAt(0) instanceof ViewGroup?(ViewGroup)tabs.getChildAt(0):null;
        if(strip!=null)for(int i=0;i<strip.getChildCount();i++){
            View tab=strip.getChildAt(i);
            tab.setMinimumWidth(0);
            tab.setPaddingRelative(0,tab.getPaddingTop(),0,tab.getPaddingBottom());
        }
        float slotWidth=tabs.getWidth()/5f;
        float availableTextWidth=slotWidth-dp(8);
        float largestAtEleven=0f;
        for(int i=0;i<tabs.getTabCount();i++){
            View view=tabs.getTabAt(i)==null?null:tabs.getTabAt(i).getCustomView();
            if(view instanceof TextView){
                TextView text=(TextView)view;
                largestAtEleven=Math.max(largestAtEleven,text.getPaint().measureText(text.getText().toString()));
            }
        }
        float labelSize=largestAtEleven<=availableTextWidth?11f:10f;
        tabs.setTabMode(TabLayout.MODE_FIXED);
        tabs.setTabGravity(TabLayout.GRAVITY_FILL);
        for(int i=0;i<tabs.getTabCount();i++){
            View view=tabs.getTabAt(i)==null?null:tabs.getTabAt(i).getCustomView();
            if(view instanceof TextView)((TextView)view).setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,labelSize);
        }
        if(largestAtEleven>availableTextWidth){
            float largestAtTen=largestAtEleven*10f/11f;
            if(largestAtTen>availableTextWidth){
                tabs.setTabMode(TabLayout.MODE_SCROLLABLE);
                tabs.setTabGravity(TabLayout.GRAVITY_CENTER);
                if(strip!=null)for(int i=0;i<strip.getChildCount();i++)strip.getChildAt(i).setMinimumWidth(dp(48));
            }
        }
        styleTabs(tabs.getSelectedTabPosition());
    }

    protected void styleTabs(int selected){if(tabs==null)return;boolean chiefTabs=tabs.getTabCount()==5;for(int i=0;i<tabs.getTabCount();i++){View v=tabs.getTabAt(i)==null?null:tabs.getTabAt(i).getCustomView();if(v instanceof TextView){TextView text=(TextView)v;text.setTextColor(i==selected?WHITE:MUTED);int side=chiefTabs?dp(2):dp(20);text.setPadding(side,dp(10),side,dp(10));text.setBackground(!chiefTabs&&i==selected?bg(GREEN,26):null);}}}
    protected void scheduleDayRefresh(){
        dayHandler.removeCallbacks(dayRefresh);
        java.time.ZonedDateTime now=java.time.ZonedDateTime.now();
        long delay=java.time.Duration.between(now,now.toLocalDate().plusDays(1).atStartOfDay(now.getZone())).toMillis();
        dayHandler.postDelayed(dayRefresh,Math.max(1000,delay));
    }
    protected void showAccountMenu(View anchor) {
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
    protected void showAccountMenu(View anchor, boolean canAddLeave) {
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
                    ExpenseReportsScreen.clearDrill();expenseReportsOpen=false;expenseReportDetailOpen=false;sessionManager.logout();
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
    protected void addMenuRow(LinearLayout menu, PopupWindow popup, String title, int iconRes, Runnable action) {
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

    protected void openSaleFromEntry(AccountingCore.Entry e){String source=e.sourceId==null?"":e.sourceId;String id=source.startsWith("SALE_INVOICE:")?source.substring("SALE_INVOICE:".length()):source;for(JsonObject sale:sales())if(id.equals(FinanceState.str(sale,"offerId"))){accountingRoute="HOME";render();detail(sale);return;}Toast.makeText(this,"Linked sale is not available on this device.",Toast.LENGTH_LONG).show();}
    protected void openLotFromEntry(String reference){String lot=reference;new Thread(()->{QualityBatchEntity batch=null;try{batch=AppDatabase.getInstance(this).qualityBatchDao().getBatchByNumber(lot);if(batch==null){for(QualityBatchEntity candidate:AppDatabase.getInstance(this).qualityBatchDao().getBatchesByFarmId(farm))if(candidate.getBatchNumber()!=null&&(candidate.getBatchNumber().endsWith(lot)||lot.endsWith(candidate.getBatchNumber()))){batch=candidate;break;}}}catch(Exception ignored){}QualityBatchEntity match=batch;runOnUiThread(()->{if(match==null){Toast.makeText(this,"Linked lot is not available on this device.",Toast.LENGTH_LONG).show();return;}Intent intent=new Intent(this,com.afrinuts.farmos.ui.quality.QualityBatchDetailActivity.class);intent.putExtra(com.afrinuts.farmos.ui.quality.QualityBatchDetailActivity.EXTRA_BATCH_ID,match.getId());startActivity(intent);});}).start();}

    protected void render(){
        if(content==null||tabs==null||keys==null)return;
        supplierPositionCache=null;
        if(financeScroll!=null&&!restoreMarginListScroll)financeScroll.post(()->financeScroll.scrollTo(0,0));
        accountingBookList=null;
        int pos=Math.max(0,tabs.getSelectedTabPosition());
        String key=keys[Math.min(pos,keys.length-1)];
        boolean approvalsQueuePage="EXPENSES".equals(key)&&approvalsQueueOpen;
        boolean expenseCategoriesPage="EXPENSES".equals(key)&&expenseCategoriesOpen;
        boolean recurringTemplatesPage="EXPENSES".equals(key)&&recurringTemplatesOpen;
        boolean expenseReportsPage="EXPENSES".equals(key)&&expenseReportsOpen;
        boolean expenseReportDetailPage=expenseReportsPage&&expenseReportDetailOpen;
        boolean recurringTemplateDetailPage=recurringTemplatesPage&&recurringTemplateDetailOpen;
        int screenShell=financeScreenShell(key,accountingRoute);
        financeScroll.removeAllViews();
        content=(LinearLayout)getLayoutInflater().inflate(screenShell,financeScroll,false);
        financeScroll.addView(content);
        boolean accountDetailPage="ACCOUNTING".equals(key)&&"ACCOUNT".equals(accountingRoute);
        boolean journalEntryPage="ACCOUNTING".equals(key)&&"ENTRY".equals(accountingRoute);
        boolean trialBalancePage="ACCOUNTING".equals(key)&&"TRIAL".equals(accountingRoute);
        boolean profitLossPage="ACCOUNTING".equals(key)&&"PL".equals(accountingRoute);
        boolean balanceSheetPage="ACCOUNTING".equals(key)&&"BS".equals(accountingRoute);
        boolean marginPage="ACCOUNTING".equals(key)&&("MARGIN_LIST".equals(accountingRoute)||"MARGIN".equals(accountingRoute));
        boolean arapPage="ACCOUNTING".equals(key)&&"ARAP".equals(accountingRoute);
        if(tabs!=null)tabs.setVisibility(profitLossPage||balanceSheetPage||marginPage?View.GONE:View.VISIBLE);
        if(accountDetailSticky!=null){accountDetailSticky.removeAllViews();accountDetailSticky.setVisibility(accountDetailPage?View.VISIBLE:View.GONE);}
        if(journalEntrySticky!=null){journalEntrySticky.removeAllViews();journalEntrySticky.setVisibility(journalEntryPage?View.VISIBLE:View.GONE);if(journalEntryPage)journalEntryTopBar();}
        if(trialBalanceSticky!=null){trialBalanceSticky.removeAllViews();trialBalanceSticky.setVisibility(trialBalancePage?View.VISIBLE:View.GONE);if(trialBalancePage)trialBalanceTopBar();}
        if(profitLossSticky!=null){profitLossSticky.removeAllViews();profitLossSticky.setVisibility(profitLossPage?View.VISIBLE:View.GONE);if(profitLossPage)profitLossTopBar();}
        if(balanceSheetSticky!=null){balanceSheetSticky.removeAllViews();balanceSheetSticky.setVisibility(balanceSheetPage?View.VISIBLE:View.GONE);if(balanceSheetPage)balanceSheetTopBar();}
        if(marginSticky!=null){marginSticky.removeAllViews();marginSticky.setVisibility(marginPage?View.VISIBLE:View.GONE);if(marginPage)marginTopBar();}
        if(arapSticky!=null){arapSticky.removeAllViews();arapSticky.setVisibility(arapPage?View.VISIBLE:View.GONE);if(arapPage)arapTopBar();}
        LinearLayout recurringSticky=findViewById(R.id.recurringTemplateSticky);if(recurringSticky!=null){recurringSticky.removeAllViews();recurringSticky.setVisibility(recurringTemplateDetailPage?View.VISIBLE:View.GONE);}
        LinearLayout expenseReportSticky=findViewById(R.id.expenseReportSticky);if(expenseReportSticky!=null){expenseReportSticky.removeAllViews();expenseReportSticky.setVisibility(expenseReportDetailPage?View.VISIBLE:View.GONE);}
        View financeHeader=findViewById(R.id.financeHeader);if(financeHeader!=null)financeHeader.setVisibility(accountDetailPage||journalEntryPage||trialBalancePage||profitLossPage||balanceSheetPage||marginPage||arapPage||recurringTemplateDetailPage||expenseReportDetailPage?View.GONE:View.VISIBLE);
        View rootContent=findViewById(R.id.financeRootContent);if(rootContent!=null)rootContent.setPadding(rootContent.getPaddingLeft(),recurringTemplateDetailPage||expenseReportDetailPage?0:accountDetailPage||journalEntryPage||trialBalancePage||profitLossPage||balanceSheetPage||marginPage||arapPage?0:dp(20),rootContent.getPaddingRight(),rootContent.getPaddingBottom());
        tabs.setVisibility(accountDetailPage||journalEntryPage||trialBalancePage||profitLossPage||balanceSheetPage||marginPage||arapPage||recurringTemplateDetailPage||expenseReportDetailPage?View.GONE:View.VISIBLE);
        if(fab!=null)fab.setVisibility(expenseReportDetailPage?View.GONE:View.VISIBLE);
        setNavbarVisibleImmediately(!expenseReportDetailPage);
        boolean chartPage="ACCOUNTING".equals(key)&&"CHART".equals(accountingRoute);
        if(chartSticky!=null)chartSticky.setVisibility(chartPage?View.VISIBLE:View.GONE);
        int contentBottom=expenseReportDetailPage?16:(!approvalsQueuePage&&!expenseCategoriesPage&&!recurringTemplatesPage&&!expenseReportsPage&&"EXPENSES".equals(key))?160:84;
        content.setPadding(0,dp(accountDetailPage||journalEntryPage||trialBalancePage||profitLossPage||balanceSheetPage||marginPage||arapPage||chartPage||recurringTemplateDetailPage||expenseReportDetailPage?0:12),0,dp(contentBottom));
        boolean add=("EXPENSES".equals(key)&&!approvalsQueuePage&&!expenseCategoriesPage&&!recurringTemplatesPage&&!expenseReportsPage)||((key.equals("OVERVIEW")||key.equals("SALE_PAYMENTS")||("ACCOUNTING".equals(key)&&("CHART".equals(accountingRoute)||"JOURNALS".equals(accountingRoute))))&&chief());
        fab.setVisibility(add?View.VISIBLE:View.GONE);
        fab.setContentDescription("EXPENSES".equals(key)?"Record expense":"ACCOUNTING".equals(key)?("CHART".equals(accountingRoute)?"Add account":"Add journal entry"):"Record receipt");
        fab.setOnClickListener(v->{if("EXPENSES".equals(key))ExpensesScreen.showRecord(this);else if("ACCOUNTING".equals(key)){if("CHART".equals(accountingRoute))newAccountDialog();else manualJournalDialog();}else receiptDialog(null);});
        if(offline&&!"ACCOUNTING".equals(key))content.addView(label("Offline · showing saved sales",14,MUTED,true));
        if(!loaded&&!data.has("sales")&& !"EXPENSES".equals(key)){
            content.addView(label("Loading finance…",15,MUTED,false));
            if(!key.equals("OVERVIEW"))return;
        }
        if(key.equals("OVERVIEW"))overview();
        else if(key.equals("SALE_PAYMENTS"))salesList();
        else if(key.equals("EXPENSES")){if(approvalsQueuePage)ApprovalsQueueScreen.render(this);else if(expenseCategoriesPage)ExpenseCategoriesScreen.render(this);else if(recurringTemplatesPage&&recurringTemplateDetailOpen)RecurringTemplatesScreen.renderDetail(this);else if(recurringTemplatesPage)RecurringTemplatesScreen.render(this);else if(expenseReportsPage)ExpenseReportsScreen.render(this);else ExpensesScreen.render(this);}
        else if(key.equals("ACCOUNTING"))accountingScreen();
        else auditList(null,content);
        String link=getIntent().getStringExtra(EXTRA_FINANCE_SALE_ID);
        if(loaded && !openedFromLink && link!=null && !link.isEmpty()) {
            openedFromLink=true;
            for(JsonObject sale:sales()) if(link.equals(FinanceState.str(sale,"offerId"))) {
                content.post(()->detail(sale)); break;
            }
        }
        if(financeScroll!=null){if(restoreMarginListScroll){int y=marginListScrollY;content.post(()->{financeScroll.scrollTo(0,y);restoreMarginListScroll=false;});}else content.post(()->financeScroll.scrollTo(0,0));}
    }
    private int financeScreenShell(String key,String route){
        if("EXPENSES".equals(key))return expenseReportsOpen?R.layout.finance_screen_expense_reports:R.layout.finance_screen_expenses;
        if("OVERVIEW".equals(key))return R.layout.finance_screen_overview;
        if("SALE_PAYMENTS".equals(key))return R.layout.finance_screen_sales;
        if("FINANCE_AUDIT".equals(key))return R.layout.finance_screen_audit;
        if("CHART".equals(route))return R.layout.finance_screen_chart_of_accounts;
        if("ACCOUNT".equals(route))return R.layout.finance_screen_account_detail;
        if("JOURNALS".equals(route))return R.layout.finance_screen_journal_list;
        if("ENTRY".equals(route))return R.layout.finance_screen_journal_entry;
        if("TRIAL".equals(route))return R.layout.finance_screen_trial_balance;
        if("PL".equals(route))return R.layout.finance_screen_profit_loss;
        if("BS".equals(route))return R.layout.finance_screen_balance_sheet;
        if("MARGIN_LIST".equals(route))return R.layout.finance_screen_lot_margin_list;
        if("MARGIN".equals(route))return R.layout.finance_screen_lot_margin_detail;
        if("ARAP".equals(route))return R.layout.finance_screen_who_owes_whom;
        return R.layout.finance_screen_accounting_home;
    }

    @Override public void onBackPressed(){if("ENTRY".equals(accountingRoute)&&returnFromExpenseJournal())return;if(expenseReportsOpen&&ExpenseReportsScreen.onBack(this))return;super.onBackPressed();}

    protected boolean returnFromExpenseJournal(){
        String expenseId=expenseJournalOriginId;
        if(expenseId==null||expenseId.isEmpty())return false;
        int restoreY=expenseJournalOriginScrollY;
        expenseJournalOriginId="";
        expenseJournalOriginScrollY=0;
        selectedEntryId="";
        accountingRoute="HOME";
        new Thread(()->{
            ExpenseRecordEntity expense;
            try{expense=AppDatabase.getInstance(this).expenseRecordDao().get(farm,expenseId);}catch(Exception ignored){expense=null;}
            ExpenseRecordEntity result=expense;
            runOnUiThread(()->{
                if(isFinishing())return;
                if(result==null){Toast.makeText(this,"The originating expense is not available on this device.",Toast.LENGTH_LONG).show();return;}
                int expensesIndex=-1;
                if(keys!=null)for(int i=0;i<keys.length;i++)if("EXPENSES".equals(keys[i])){expensesIndex=i;break;}
                if(expensesIndex<0){Toast.makeText(this,"Expenses are not available for this role.",Toast.LENGTH_LONG).show();return;}
                if(tabs.getSelectedTabPosition()==expensesIndex)render();else tabs.getTabAt(expensesIndex).select();
                if(financeScroll!=null)financeScroll.post(()->financeScroll.scrollTo(0,restoreY));
                ExpenseDetailScreen.show(this,result,null);
            });
        },"expense-journal-return").start();
        return true;
    }

    protected void accountingScreen(){
        if(!chief()){content.addView(label("Accounting is available to the Owner, CEO and CFO.",15,MUTED,false));return;}
        if("HOME".equals(accountingRoute)){accountingHome();return;}
        if("ACCOUNT".equals(accountingRoute)){accountDetailScreen();return;}
        if("CHART".equals(accountingRoute)){chartScreen();return;}
        if(!"ENTRY".equals(accountingRoute)&&!"TRIAL".equals(accountingRoute)&&!"PL".equals(accountingRoute)&&!"BS".equals(accountingRoute)&&!"MARGIN".equals(accountingRoute)&&!"MARGIN_LIST".equals(accountingRoute)&&!"ARAP".equals(accountingRoute)){
            LinearLayout bar=row();bar.setGravity(Gravity.CENTER_VERTICAL);
            TextView back=label("‹  Accounting",16,GREEN,true);back.setPadding(0,dp(5),dp(12),dp(8));back.setOnClickListener(v->{if("ARAP".equals(accountingRoute)&&!arapReturnAccountCode.isEmpty()){selectedAccountCode=arapReturnAccountCode;arapReturnAccountCode="";accountingRoute="ACCOUNT";}else accountingRoute="HOME";render();});
            bar.addView(back);content.addView(bar);
        }
        switch(accountingRoute){
            case "JOURNALS": journalsScreen();break;
            case "ENTRY": entryScreen();break;
            case "TRIAL": statementScreen("TRIAL");break;
            case "PL": statementScreen("PL");break;
            case "BS": statementScreen("BS");break;
            case "MARGIN_LIST": marginListScreen();break;
            case "MARGIN": marginDetailScreen();break;
            case "ARAP": arapScreen();break;
            default: accountingRoute="HOME";accountingHome();
        }
    }
}
