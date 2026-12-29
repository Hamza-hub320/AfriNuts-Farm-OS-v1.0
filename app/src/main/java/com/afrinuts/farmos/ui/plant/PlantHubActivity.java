package com.afrinuts.farmos.ui.plant;

import android.content.Intent;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.StrictMode;
import android.view.Gravity;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.AlphaAnimation;
import android.view.animation.ScaleAnimation;
import android.view.animation.LinearInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.Button;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.repository.StageRecordRepository;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.ui.BaseHubActivity;
import com.afrinuts.farmos.ui.notifications.NotificationBell;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

public class PlantHubActivity extends BaseHubActivity implements PlantHomeFragment.Listener, InventoryFragment.Listener {
    private ViewPager2 pager;
    private TabLayout tabs;
    private FloatingActionButton fab;
    private UserEntity localUser;
    private String businessRoles = "";
    private boolean canRecordStage;
    private PlantPagerAdapter adapter;
    private ViewGroup detailHost;
    private TextView detailEmptyState;
    private TextView lineStatusTitle, lineStatusSubtitle, lineStatusSince;
    private View lineStatusDot;
    private View lineStatusContainer, plantHeaderRow;
    private LinearLayout machinesChrome;
    private TextView machineLineTitle, machineLineSubtitle;
    private ViewGroup plantMainContent;
    private boolean warehouseDetailVisible;
    private boolean machineDetailVisible;
    private String selectedMachine;
    private String selectedLotId;
    private final ViewPager2.OnPageChangeCallback fabPageCallback = new ViewPager2.OnPageChangeCallback() {
        @Override public void onPageSelected(int position) {
            if(machineDetailVisible && (adapter==null || position>=adapter.keys.size() || !"MACHINES".equals(adapter.keys.get(position)))) clearMachineDetail();
            updateFabForTab(position); updateHubChrome();
            if(adapter!=null && position<adapter.keys.size() && "MACHINES".equals(adapter.keys.get(position))){adapter.machines.refresh();refreshMachinesChrome();}
        }
    };
    private final androidx.room.InvalidationTracker.Observer stageRecordsObserver = new androidx.room.InvalidationTracker.Observer("processing_stage_records") {
        @Override public void onInvalidated(java.util.Set<String> tables) {
            runOnUiThread(() -> { if (!isFinishing()) { if (adapter != null) { adapter.refreshLine(); adapter.refreshInventory(); } refreshPlantSummary(); } });
        }
    };

    @Override protected int getLayoutResourceId() { return R.layout.activity_plant_hub; }
    @Override protected int getCurrentNavItem() { return 5; }

    @Override protected boolean checkRoleAccess() {
        localUser = readCurrentUser();
        businessRoles = localUser == null ? "" : localUser.getBusinessRoles();
        return AccessMap.canOpenHub(5, sessionManager.getUserRole(), businessRoles);
    }

    @Override protected boolean showRoleLockedScreen() { return true; }

    @Override protected String getAccessDeniedMessage() {
        if (sessionManager.isFieldSupervisor()) return AccessMap.fieldFarmOnlyMessage();
        if (sessionManager.isSupervisor() && sessionManager.getSupervisorArea() == null) return AccessMap.supervisorAreaDeniedMessage();
        return AccessMap.hubDeniedMessage(5);
    }

    private UserEntity readCurrentUser() {
        // Room disallows main-thread queries. Resolve the small session lookup on IO
        // before constructing role-scoped tabs.
        FutureTask<UserEntity> lookup=new FutureTask<>(() ->
            AppDatabase.getInstance(getApplicationContext()).userDao().getUserByUid(sessionManager.getUserUid()));
        new Thread(lookup,"plant-session").start();
        try{return lookup.get(3,java.util.concurrent.TimeUnit.SECONDS);}
        catch(Exception e){lookup.cancel(true);return null;}
    }

    @Override protected void onHubCreate(Bundle state) {
        if(state!=null)selectedMachine=state.getString("selectedMachine");
        if (roleLocked) {
            ViewGroup main = findViewById(R.id.plantMainContent);
            wirePlantHeader(true);
            tabs = findViewById(R.id.tabLayout);
            pager = findViewById(R.id.viewPager);
            fab = findViewById(R.id.fabAction);
            if (pager != null) pager.setVisibility(View.GONE);
            if (fab != null) fab.setVisibility(View.GONE);
            if (tabs != null) {
                tabs.removeAllTabs();
                for (String label : new String[]{"Line", "Inventory", "Machines", "Warehouse"}) {
                    TabLayout.Tab tab = tabs.newTab().setText(label);
                    tabs.addTab(tab, false);
                    ViewGroup strip = tabs.getChildAt(0) instanceof ViewGroup
                            ? (ViewGroup) tabs.getChildAt(0) : null;
                    if (strip != null && strip.getChildCount() > 0) {
                        strip.getChildAt(strip.getChildCount() - 1).setOnTouchListener((v, event) -> true);
                    }
                }
                tabs.selectTab(tabs.getTabAt(0));
            }

            FrameLayout lockedArea = new FrameLayout(this);
            LinearLayout.LayoutParams areaParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            main.addView(lockedArea, areaParams);

            LinearLayout message = new LinearLayout(this);
            message.setOrientation(LinearLayout.VERTICAL);
            message.setGravity(Gravity.CENTER_HORIZONTAL);
            message.setPadding(dp(20), dp(12), dp(20), dp(12));
            FrameLayout.LayoutParams messageParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER);

            FrameLayout medallion = new FrameLayout(this);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(Color.parseColor("#F3EAD8"));
            medallion.setBackground(circle);
            ImageView lock = new ImageView(this);
            lock.setImageResource(R.drawable.ic_attention_lock);
            lock.setColorFilter(Color.parseColor("#806221"));
            FrameLayout.LayoutParams lockParams = new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER);
            medallion.addView(lock, lockParams);
            message.addView(medallion, new LinearLayout.LayoutParams(dp(64), dp(64)));

            TextView title = new TextView(this);
            title.setText("Plant isn't part of your role");
            title.setTextColor(Color.parseColor("#1C1B1A"));
            title.setTextSize(18);
            title.setGravity(Gravity.CENTER);
            title.setFontFeatureSettings("kern");
            title.setTypeface(ResourcesCompat.getFont(this, R.font.manrope_extrabold));
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            titleParams.topMargin = dp(18);
            message.addView(title, titleParams);

            TextView explanation = new TextView(this);
            explanation.setText(plantRoleExplanation());
            explanation.setTextColor(Color.parseColor("#59544C"));
            explanation.setTextSize(16);
            explanation.setGravity(Gravity.CENTER);
            explanation.setTypeface(ResourcesCompat.getFont(this, R.font.manrope_medium));
            LinearLayout.LayoutParams explanationParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            explanationParams.topMargin = dp(8);
            message.addView(explanation, explanationParams);
            lockedArea.addView(message, messageParams);
            return;
        }
        getSupportFragmentManager().setFragmentResultListener("plant_stage_saved", this, (key, result) -> { if (adapter != null) { adapter.refreshLine(); adapter.refreshInventory(); } refreshPlantSummary(); });
        getSupportFragmentManager().setFragmentResultListener(PlantBatchPickerDialog.RESULT_REQUEST, this,
                (key, result) -> handleBatchPickerResult(result));
        pager = findViewById(R.id.viewPager);
        tabs = findViewById(R.id.tabLayout);
        fab = findViewById(R.id.fabAction);
        plantHeaderRow = findViewById(R.id.plantHeaderRow);
        plantMainContent = findViewById(R.id.plantMainContent);
        detailHost = findViewById(R.id.detailContentContainer);
        detailEmptyState = findViewById(R.id.detailEmptyState);
        if (getResources().getConfiguration().smallestScreenWidthDp >= 600
                && getSupportFragmentManager().findFragmentById(R.id.detailContentContainer) == null
                && detailHost != null && detailHost.getChildCount() == 0) showSelectLotMessage();
        else if (detailEmptyState != null) detailEmptyState.setVisibility(View.GONE);
        wirePlantHeader(false);
        canRecordStage = AccessMap.canUseFab("RECORD_STAGE", sessionManager.getUserRole(), businessRoles);
        setupTabs();
        handleWarehouseNotification(getIntent());
        handleBinQr(getIntent());
        insertLineStatusUnderTabs();
        insertMachinesChrome();
        if (getResources().getConfiguration().smallestScreenWidthDp >= 600 && pager != null)
            pager.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
                if (isWarehouseSelected() && fab != null) fab.setTranslationX(-0.62f * Math.max(0,r-l-dp(16))-dp(12));
            });
        AppDatabase.getInstance(this).getInvalidationTracker().addObserver(stageRecordsObserver);
        if (fab != null) {
            fab.setContentDescription("Record a stage");
            fab.setOnClickListener(v -> {
                if (isMachinesSelected()) { if(adapter!=null)adapter.machines.record(); }
                else if (isWarehouseSelected()) { if (adapter != null) adapter.openWarehouseSetup(); }
                else openRecordDialog();
            });
            fab.setOnLongClickListener(v -> {
                if(isMachinesSelected()) { if(adapter!=null)adapter.machines.addMachine(); return true; }
                if (canStartProcessing()) openSendToProcessing();
                return true;
            });
        }
        if(fab!=null)fab.setOnTouchListener(new View.OnTouchListener(){
            final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
            boolean held,tracking;
            final Runnable hold=()->{held=true;if(adapter!=null)adapter.machines.addMachine();};
            @Override public boolean onTouch(View v,android.view.MotionEvent e){
                if(!isMachinesSelected())return false;
                switch(e.getActionMasked()){
                    case android.view.MotionEvent.ACTION_DOWN:
                        held=false;tracking=true;handler.postDelayed(hold,550);v.setPressed(true);return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if(e.getX()<0||e.getY()<0||e.getX()>v.getWidth()||e.getY()>v.getHeight()){
                            handler.removeCallbacks(hold);tracking=false;v.setPressed(false);
                        }return true;
                    case android.view.MotionEvent.ACTION_UP:
                        handler.removeCallbacks(hold);v.setPressed(false);
                        if(tracking&&!held)v.performClick();tracking=false;return true;
                    case android.view.MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(hold);tracking=false;v.setPressed(false);return true;
                    default:return true;
                }
            }
        });
        SyncManager.getInstance(this).init(this, localUser == null ? 1 : localUser.getFarmId(), new SyncManager.SyncListener() {
            public void onSyncStarted() {} public void onSyncCompleted(int count) { if (adapter != null) { adapter.refreshLine(); adapter.refreshInventory(); } refreshPlantSummary(); } public void onSyncFailed(String error) {}
            public void onOfflineMode() {} public void onOnlineMode() {}
        });
    }

    private void wirePlantHeader(boolean locked) {
        TextView date = findViewById(R.id.plantDateText);
        if (date != null) {
            String pattern = locked ? "EEE, d MMM yyyy" : "EEE, MMM d";
            date.setText(new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date()));
        }
        wireNotificationBell(R.id.plantNotificationButton);
        View profile = findViewById(R.id.plantProfileButton);
        if (profile instanceof TextView) {
            ((TextView) profile).setText(new UserEntity(sessionManager.getUserName(), null, null, null, null).getInitials());
        }
        if (profile != null) profile.setOnClickListener(v -> showAccountMenu(profile));
    }

    private String plantRoleExplanation() {
        UserEntity.UserRole role = sessionManager.getUserRole();
        if (role == UserEntity.UserRole.COMPLIANCE_OFFICER) {
            return "Compliance Officers work with certification and compliance — the Plant hub isn't shown for this role.";
        }
        if (role == UserEntity.UserRole.FIELD_OFFICER) {
            return "Field Officers work with suppliers — the Plant hub isn't shown for this role.";
        }
        if (role == UserEntity.UserRole.MANAGER) {
            if (hasPlantBusinessRole("COMMERCIAL_DIRECTOR")) {
                return "Commercial Directors work with buyers and sales — the Plant hub isn't shown for this role.";
            }
            if (hasPlantBusinessRole("FARM_DIRECTOR")) {
                return "Farm Directors work with farms and suppliers — the Plant hub isn't shown for this role.";
            }
        }
        return "The Plant hub isn't shown for this role.";
    }

    private boolean hasPlantBusinessRole(String wanted) {
        if (businessRoles == null) return false;
        for (String role : businessRoles.split(",")) {
            if (wanted.equalsIgnoreCase(role.trim())) return true;
        }
        return false;
    }

    private void setupTabs() {
        List<String> keys = new ArrayList<>();
        java.util.Collections.addAll(keys, AccessMap.hubTabs(5, sessionManager.getUserRole(), businessRoles));
        adapter = new PlantPagerAdapter(this, keys);
        pager.setAdapter(adapter);
        new TabLayoutMediator(tabs, pager, (tab, position) -> tab.setText(title(keys.get(position)))).attach();
        pager.registerOnPageChangeCallback(fabPageCallback);
        updateFabForTab(pager.getCurrentItem());
        if (getResources().getConfiguration().smallestScreenWidthDp >= 600) {
            tabs.setTabMode(TabLayout.MODE_FIXED);
            tabs.setTabGravity(TabLayout.GRAVITY_FILL);
        }
    }

    private void updateFabForTab(int position) {
        if (fab == null || adapter == null) return;
        boolean lineSelected = position >= 0 && position < adapter.keys.size()
                && "LINE".equals(adapter.keys.get(position));
        boolean warehouseSelected=position>=0&&position<adapter.keys.size()&&"WAREHOUSE".equals(adapter.keys.get(position));
        boolean canSetup=AccessMap.canUseFab("WAREHOUSE_SETUP",sessionManager.getUserRole(),businessRoles);
        boolean machinesSelected=position>=0&&position<adapter.keys.size()&&"MACHINES".equals(adapter.keys.get(position));
        boolean canMachines=AccessMap.canRecordDowntime(sessionManager.getUserRole(),businessRoles);
        fab.setContentDescription(machinesSelected?"Record downtime":warehouseSelected?"Add bay / bin":"Record a stage");
        boolean detail=warehouseSelected&&warehouseDetailVisible&&getResources().getConfiguration().smallestScreenWidthDp<600;
        fab.setVisibility(!detail&&((canRecordStage&&lineSelected)||(warehouseSelected&&canSetup)||(machinesSelected&&canMachines))?View.VISIBLE:View.GONE);
    }

    public void setWarehouseDetailVisible(boolean visible) {
        warehouseDetailVisible = visible;
        updateHubChrome();
    }

    private void updateHubChrome() {
        if (pager == null || adapter == null) return;
        int position = pager.getCurrentItem();
        boolean warehouse = position >= 0 && position < adapter.keys.size() && "WAREHOUSE".equals(adapter.keys.get(position));
        boolean line = position >= 0 && position < adapter.keys.size() && "LINE".equals(adapter.keys.get(position));
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        boolean detail = warehouse && warehouseDetailVisible && !tablet;
        if (tablet && pager.getParent() instanceof ViewGroup) {
            View pane = (View) pager.getParent();
            ViewGroup.LayoutParams params = pane.getLayoutParams();
            if (params instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams row = (LinearLayout.LayoutParams) params;
                boolean machines=isMachinesSelected();
                int width = warehouse || machines ? 0 : dp(380);
                float weight = warehouse ? 1f : machines ? .47f : 0f;
                if (row.width != width || row.weight != weight) {
                    row.width = width; row.weight = weight; pane.setLayoutParams(row);
                    pane.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                        @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
                            if (r-l == or-ol) return;
                            v.removeOnLayoutChangeListener(this);
                            pager.post(() -> {
                                if (pager == null) return;
                                int current = pager.getCurrentItem();
                                pager.setCurrentItem(current, false);
                                if (pager.getChildAt(0) instanceof androidx.recyclerview.widget.RecyclerView)
                                    ((androidx.recyclerview.widget.RecyclerView) pager.getChildAt(0)).scrollToPosition(current);
                            });
                        }
                    });
                }
            }
            View outerDetail = findViewById(R.id.detailContainer);
            if (outerDetail != null) outerDetail.setVisibility(warehouse ? View.GONE : View.VISIBLE);
            pane.setBackgroundResource(warehouse ? 0 : R.drawable.bg_plant_tablet_pane);
            if (fab != null) fab.setTranslationX(warehouse ? -0.62f * Math.max(0, pager.getWidth()-dp(16))-dp(12) : 0);
        }
        if (plantHeaderRow != null) plantHeaderRow.setVisibility(detail ? View.GONE : View.VISIBLE);
        if (tabs != null) tabs.setVisibility(detail || warehouse
                && sessionManager.getUserRole()==UserEntity.UserRole.FORKLIFT_OPERATOR
                && adapter.keys.size()==1 ? View.GONE : View.VISIBLE);
        if(machinesChrome!=null) machinesChrome.setVisibility(isMachinesSelected()?View.VISIBLE:View.GONE);
        if (lineStatusContainer != null) lineStatusContainer.setVisibility(line && !detail ? View.VISIBLE : View.GONE);
        boolean phoneDetail = detail && getResources().getConfiguration().smallestScreenWidthDp < 600;
        setNavbarVisibleImmediately(!phoneDetail);
        if (plantMainContent != null) {
            int bottom = dp(phoneDetail ? 20 : 76);
            plantMainContent.setPadding(plantMainContent.getPaddingLeft(), plantMainContent.getPaddingTop(), plantMainContent.getPaddingRight(), bottom);
        }
        updateFabForTab(position);
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out){
        super.onSaveInstanceState(out);out.putString("selectedMachine",selectedMachine);
    }
    private boolean isMachinesSelected(){return adapter!=null&&pager!=null&&pager.getCurrentItem()<adapter.keys.size()&&"MACHINES".equals(adapter.keys.get(pager.getCurrentItem()));}
    String selectedMachineId(){return selectedMachine;}
    void focusMachines(){if(adapter!=null)adapter.machines.focusList();}
    void showNoMachineDetail(){
        if(!isMachinesSelected())return;
        clearMachineDetail();
        if(detailEmptyState!=null)detailEmptyState.setText("No machine available");
    }
    void showMachineDetail(long farm,String id){
        if(!isMachinesSelected()||detailHost==null||getResources().getConfiguration().smallestScreenWidthDp<600)return;
        selectedMachine=id;
        Fragment old=getSupportFragmentManager().findFragmentById(R.id.detailContentContainer);
        if(old instanceof MachineDetailFragment && id.equals(old.getArguments().getString("id")))return;
        if(detailEmptyState!=null)detailEmptyState.setVisibility(View.GONE);
        machineDetailVisible=true;
        getSupportFragmentManager().beginTransaction().replace(R.id.detailContentContainer,MachineDetailFragment.create(farm,id)).commit();
    }
    void clearMachineDetail(){
        machineDetailVisible=false;
        Fragment old=getSupportFragmentManager().findFragmentById(R.id.detailContentContainer);
        if(old instanceof MachineDetailFragment)getSupportFragmentManager().beginTransaction().remove(old).commit();
        if(detailEmptyState!=null){detailEmptyState.setText("Select a machine to view details");detailEmptyState.setVisibility(View.VISIBLE);}
    }
    private boolean isWarehouseSelected(){return adapter!=null&&pager!=null&&pager.getCurrentItem()<adapter.keys.size()&&"WAREHOUSE".equals(adapter.keys.get(pager.getCurrentItem()));}
    private String title(String key) { return "LINE".equals(key) ? "Line" : "INVENTORY".equals(key) ? "Inventory" : "MACHINES".equals(key)?"Machines":"Warehouse"; }

    private void insertMachinesChrome(){
        if(getResources().getConfiguration().smallestScreenWidthDp>=600)return;
        View tab=findViewById(R.id.tabLayout);
        if(!(tab.getParent() instanceof LinearLayout))return;
        LinearLayout host=(LinearLayout)tab.getParent();
        machinesChrome=new LinearLayout(this);machinesChrome.setOrientation(LinearLayout.VERTICAL);
        machinesChrome.setVisibility(View.GONE);
        boolean management=AccessMap.canManageMachines(sessionManager.getUserRole(),businessRoles);
        if(!management&&!sessionManager.isNdcSupervisor())return;
        LinearLayout strip=MachineUi.column(this);MachineUi.pad(strip,12);
        strip.setBackground(MachineUi.bg(this,0xffe3f0e7,18,0));
        machineLineTitle=MachineUi.text(this,management?"Line status":"Capacity utilisation",14,MachineUi.GREEN,true);
        machineLineSubtitle=MachineUi.text(this,management?"No lots in process yet.":"No data yet · Nameplate not set",13,MachineUi.MUTED,false);
        strip.addView(machineLineTitle);strip.addView(machineLineSubtitle);
        MachineUi.add(machinesChrome,strip,-1,-2,8);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(8);
        host.addView(machinesChrome,host.indexOfChild(tab)+1,p);
        refreshMachinesChrome();
    }
    private void refreshMachinesChrome(){
        if(machinesChrome==null||localUser==null)return;
        long farm=localUser.getFarmId();
        new Thread(()->{
            AppDatabase db=AppDatabase.getInstance(getApplicationContext());
            java.util.Set<String> ids=new java.util.HashSet<>();
            for(com.afrinuts.farmos.data.local.entity.QualityBatchEntity b:db.qualityBatchDao().getActiveBatchesByFarmId(farm))ids.add(String.valueOf(b.getId()));
            java.util.Map<String,StageRecordEntity> latest=new java.util.HashMap<>();
            for(StageRecordEntity r:db.stageRecordDao().getAll())if(ids.contains(r.getBatchId())){
                StageRecordEntity old=latest.get(r.getBatchId());
                if(old==null||r.getStage()>old.getStage()||(r.getStage()==old.getStage()&&r.getDate()>old.getDate()))latest.put(r.getBatchId(),r);
            }
            java.util.Set<String> stages=new java.util.LinkedHashSet<>();
            for(StageRecordEntity r:latest.values())if(r.getStage()<9)stages.add(com.afrinuts.farmos.data.repository.MachineStore.stageLabel(r.getStage()));
            runOnUiThread(()->{
                if(isFinishing()||sessionManager.isNdcSupervisor()||machineLineSubtitle==null)return;
                machineLineTitle.setText(stages.isEmpty()?"Line status":"Line running");
                machineLineSubtitle.setText(stages.isEmpty()?"No lots in process yet.":String.join(" · ",stages));
            });
        }).start();
    }

    private void insertLineStatusUnderTabs() {
        if (getResources().getConfiguration().smallestScreenWidthDp >= 600) return;
        View tab = findViewById(R.id.tabLayout);
        if (!(tab.getParent() instanceof LinearLayout)) return;
        LinearLayout host = (LinearLayout) tab.getParent();
        int index = host.indexOfChild(tab) + 1;
        LinearLayout status = new LinearLayout(this);
        lineStatusContainer = status;
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(dp(16), dp(16), dp(16), dp(16));
        status.setMinimumHeight(dp(80));
        GradientDrawable statusBackground = new GradientDrawable();
        statusBackground.setColor(0xFFE3F0E7);
        statusBackground.setCornerRadius(dp(20));
        status.setBackground(statusBackground);

        FrameLayout indicator = new FrameLayout(this);
        GradientDrawable halo = new GradientDrawable(); halo.setColor(0xFFB8DCC7); halo.setCornerRadius(dp(99));
        indicator.setBackground(halo);
        View dot = new View(this);
        GradientDrawable dotBg = new GradientDrawable(); dotBg.setColor(0xFF0E6B3C); dotBg.setCornerRadius(dp(99));
        dot.setBackground(dotBg);
        FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(dp(10), dp(10), Gravity.CENTER);
        indicator.addView(dot, dotParams);
        LinearLayout.LayoutParams indicatorParams = new LinearLayout.LayoutParams(dp(20), dp(20));
        indicatorParams.rightMargin = dp(10);
        status.addView(indicator, indicatorParams);
        lineStatusDot = indicator;
        AnimationSet pulse = new AnimationSet(true);
        ScaleAnimation scale = new ScaleAnimation(.78f, 1.12f, .78f, 1.12f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f);
        AlphaAnimation alpha = new AlphaAnimation(.6f, 1f);
        pulse.addAnimation(scale); pulse.addAnimation(alpha); pulse.setDuration(900); pulse.setRepeatMode(Animation.REVERSE); pulse.setRepeatCount(Animation.INFINITE); pulse.setInterpolator(new LinearInterpolator());
        dot.startAnimation(pulse);

        LinearLayout labels = new LinearLayout(this); labels.setOrientation(LinearLayout.VERTICAL);
        lineStatusTitle = text("Line status", 14, 0xFF0A5530, true);
        lineStatusSubtitle = text("No lots in process yet.", 12, 0xFF3D3A35, false);
        labels.addView(lineStatusTitle); labels.addView(lineStatusSubtitle);
        status.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        lineStatusSince = text("", 13, 0xFF0A5530, true);
        lineStatusSince.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        status.addView(lineStatusSince);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12); params.bottomMargin = dp(12);
        host.addView(status, Math.min(index, host.getChildCount()), params);
        updateHubChrome();
        if (sessionManager.isNdcSupervisor()) {
            lineStatusDot.setVisibility(View.GONE); lineStatusSince.setVisibility(View.GONE);
            lineStatusTitle.setText("Capacity utilisation"); lineStatusSubtitle.setText("— · Nameplate not set");
        } else refreshPlantSummary();
    }

    private TextView text(String value, int size, int color, boolean bold) { TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color); if (bold) t.setTypeface(null, Typeface.BOLD); return t; }
    private int dp(float n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    private void refreshPlantSummary() {
        final UserEntity user = localUser;
        final String uid = sessionManager.getUserUid();
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(getApplicationContext());
            UserEntity summaryUser = user;
            if (summaryUser == null && uid != null) summaryUser = db.userDao().getUserByUid(uid);
            final long farmId = summaryUser == null ? 1 : summaryUser.getFarmId();
            java.util.Set<String> batchIds = new java.util.HashSet<>();
            for (QualityBatchEntity batch : db.qualityBatchDao().getActiveBatchesByFarmId(farmId)) batchIds.add(String.valueOf(batch.getId()));
            List<StageRecordEntity> rows = db.stageRecordDao().getAll();
            rows.removeIf(record -> !batchIds.contains(record.getBatchId()));
            java.util.Map<String, StageRecordEntity> latest = new java.util.HashMap<>();
            for (StageRecordEntity record : rows) {
                StageRecordEntity prior = latest.get(record.getBatchId());
                if (prior == null || record.getStage() > prior.getStage() || (record.getStage() == prior.getStage() && record.getDate() > prior.getDate())) latest.put(record.getBatchId(), record);
            }
            List<StageRecordEntity> activeRecords = new ArrayList<>();
            int active = 0; long since = Long.MAX_VALUE;
            for (StageRecordEntity record : latest.values()) if (record.getStage() < 9) {
                active++; activeRecords.add(record); since = Math.min(since, record.getDate());
            }
            Set<String> stageNames = new LinkedHashSet<>(), shifts = new LinkedHashSet<>();
            for (StageRecordEntity record : activeRecords) { stageNames.add(shortStageName(record.getStage())); if (record.getShift() != null && !record.getShift().trim().isEmpty()) shifts.add(record.getShift().trim()); }
            StringBuilder stages = new StringBuilder(); int shown = 0;
            for (String name : stageNames) { if (shown++ == 2) break; if (stages.length() > 0) stages.append(" · "); stages.append(name); }
            String subtitle = stages.length() == 0 ? "No lots in process yet." : stages.toString() + (shifts.isEmpty() ? "" : " — " + String.join(" · ", shifts));
            final boolean running = active > 0;
            final String subtitleText = subtitle;
            final String sinceText = running ? "Since " + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(since)) : "";
            runOnUiThread(() -> {
                if (lineStatusTitle == null || sessionManager.isNdcSupervisor()) return;
                lineStatusTitle.setText(running ? "Line running" : "Line status");
                lineStatusSubtitle.setText(subtitleText);
                lineStatusSince.setText(sinceText);
                lineStatusDot.setVisibility(running ? View.VISIBLE : View.INVISIBLE);
            });
        }).start();
    }

    private static String shortStageName(int stage) {
        switch (stage) {
            case 1: return "Intake / storage";
            case 2: return "Calibration";
            case 3: return "Steaming / roasting";
            case 4: return "Shelling / cutting";
            case 5: return "Borma drying";
            case 6: return "Humidification";
            case 7: return "Peeling";
            case 8: return "Grading / colour sorting";
            default: return "Packing / metal detection";
        }
    }

    void refreshLineStatus() { refreshPlantSummary(); }

    @Override protected void onResume() {
        super.onResume();
        if (roleLocked) return;
        if (adapter != null) adapter.refreshLine();
        refreshPlantSummary();
    }

    @Override protected void onDestroy() {
        if (!roleLocked) AppDatabase.getInstance(this).getInvalidationTracker().removeObserver(stageRecordsObserver);
        if (pager != null) pager.unregisterOnPageChangeCallback(fabPageCallback);
        super.onDestroy();
    }
    private void showAccountMenu(View anchor) {
        String uid = sessionManager.getUserUid();
        new Thread(() -> {
            UserEntity currentUser = null;
            try {
                if (uid != null) currentUser = AppDatabase.getInstance(getApplicationContext()).userDao().getUserByUid(uid);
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
                startActivity(new Intent(this, com.afrinuts.farmos.ui.users.UsersListActivity.class)));
        addMenuRow(menu, popup, "Settings", R.drawable.ic_settings, () ->
                startActivity(new Intent(this, com.afrinuts.farmos.ui.settings.SettingsActivity.class)));
        if (sessionManager.isOwner() || sessionManager.isCEO() || sessionManager.isManager())
            addMenuRow(menu, popup, "Sync Center", R.drawable.ic_sync, () ->
                    startActivity(new Intent(this, com.afrinuts.farmos.ui.sync.SyncCenterActivity.class)));
        if (AccessMap.canOpenScreen("IntegrityCenterActivity", sessionManager.getUserRole()))
            addMenuRow(menu, popup, "Integrity Center", R.drawable.ic_security, () ->
                    startActivity(new Intent(this, com.afrinuts.farmos.ui.integrity.IntegrityCenterActivity.class)));
        if (canAddLeave) addMenuRow(menu, popup, "Add leave request", R.drawable.ic_calendar_add, () ->
                com.afrinuts.farmos.ui.workforce.AddLeaveRequestDialog.newInstance()
                        .show(getSupportFragmentManager(), "AddLeaveRequestDialog"));
        View divider = new View(this);
        divider.setBackgroundColor(0xFFE9E1CF);
        menu.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        addMenuRow(menu, popup, "Logout", R.drawable.ic_logout, () ->
                com.afrinuts.farmos.ui.LogoutConfirmationDialog.show(this, () -> {
                    sessionManager.logout();
                    com.afrinuts.farmos.data.notifications.WarehousePushTokens.signOut();
                    Intent intent = new Intent(this, com.afrinuts.farmos.ui.auth.LoginActivity.class);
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
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor("Logout".equals(title) ? 0xFFB3402A : 0xFF1C1B1A);
        label.setTextSize(15);
        label.setTypeface(Typeface.create(ResourcesCompat.getFont(this, R.font.manrope_medium), Typeface.NORMAL));
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.setMarginStart(dp(12));
        row.addView(label, labelParams);
        menu.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));
        row.setOnClickListener(v -> { popup.dismiss(); action.run(); });
    }
    private boolean hasCfoOrCoo(String roles) { if (roles == null) return false; for (String role : roles.split(",")) if ("CFO".equalsIgnoreCase(role.trim()) || "COO".equalsIgnoreCase(role.trim())) return true; return false; }
    private boolean canStartProcessing() { return AccessMap.canSendToProcessing(sessionManager.getUserRole(), businessRoles); }
    public String getBusinessRoles() { return businessRoles; }

    private void openRecordDialog() {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(getApplicationContext());
            java.util.Set<String> farmBatchIds = new java.util.HashSet<>();
            long farmId = localUser == null ? 1 : localUser.getFarmId();
            for (QualityBatchEntity batch : db.qualityBatchDao().getActiveBatchesByFarmId(farmId)) farmBatchIds.add(String.valueOf(batch.getId()));
            List<StageRecordEntity> records = db.stageRecordDao().getAll();
            records.removeIf(record -> !farmBatchIds.contains(record.getBatchId()));
            java.util.Map<String, Integer> nextStageByBatch = new java.util.LinkedHashMap<>();
            for (StageRecordEntity record : records) nextStageByBatch.put(record.getBatchId(), Math.max(nextStageByBatch.containsKey(record.getBatchId()) ? nextStageByBatch.get(record.getBatchId()) : 0, record.getStage()));
            List<String> batchIds = new ArrayList<>();
            for (java.util.Map.Entry<String, Integer> entry : nextStageByBatch.entrySet()) if (entry.getValue() < 9) batchIds.add(entry.getKey());
            if (sessionManager.getUserRole() == UserEntity.UserRole.OPERATOR)
                batchIds.removeIf(id -> !com.afrinuts.farmos.utils.PlantAssignment.allows(localUser, nextStageByBatch.get(id) + 1));
            runOnUiThread(() -> chooseBatchForRecord(batchIds));
        }).start();
    }

    private void chooseBatchForRecord(List<String> batchIds) {
        if (batchIds.isEmpty()) { Toast.makeText(this, "No lots in process yet.", Toast.LENGTH_SHORT).show(); return; }
        batchLabels(batchIds, labels -> PlantBatchPickerDialog.newInstance(
                "Record a stage · Choose lot", labels, batchIds, "record", null)
                .show(getSupportFragmentManager(), "plant_batch_picker"));
    }

    private void handleBatchPickerResult(Bundle result) {
        String action = result.getString(PlantBatchPickerDialog.ARG_ACTION, "");
        String selectedKey = result.getString(PlantBatchPickerDialog.ARG_SELECTED_KEY);
        if (selectedKey == null) return;
        if ("record".equals(action)) {
            new Thread(() -> {
                List<StageRecordEntity> stages = AppDatabase.getInstance(getApplicationContext()).stageRecordDao().getByBatchId(selectedKey);
                int next = 1; for (StageRecordEntity stage : stages) next = Math.max(next, stage.getStage() + 1);
                int nextStage = Math.min(9, next);
                runOnUiThread(() -> RecordStageDialog.newInstance(selectedKey, nextStage, false).show(getSupportFragmentManager(), "record_stage"));
            }).start();
        } else if ("processing".equals(action)) {
            sendRcnLotFromDetail(this, selectedKey);
        }
    }
    private void batchLabels(List<String> ids, java.util.function.Consumer<List<String>> callback) {
        new Thread(() -> {
            List<String> labels = new ArrayList<>();
            for (String id : ids) try { QualityBatchEntity b = AppDatabase.getInstance(getApplicationContext()).qualityBatchDao().getBatchById(Long.parseLong(id)); labels.add(b == null ? id : com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),WarehouseProgramme.of(b))); } catch (Exception e) { labels.add(id); }
            runOnUiThread(() -> callback.accept(labels));
        }).start();
    }

    private void openSendToProcessing() {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(getApplicationContext());
            List<QualityBatchEntity> available = db.qualityBatchDao().getActiveBatchesByFarmId(localUser == null ? 1 : localUser.getFarmId());
            List<StageRecordEntity> inProcess = db.stageRecordDao().getAll();
            long farmId = localUser == null ? 1 : localUser.getFarmId();
            List<com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity> warehouseMoves = db.warehouseDao().moves(farmId);
            java.util.Set<String> masterBatchNumbers = new java.util.HashSet<>();
            java.util.Set<String> exportedMasterBatchNumbers = new java.util.HashSet<>();
            for (com.afrinuts.farmos.data.local.entity.MasterBatchTraceabilityEntity master : db.masterTraceabilityDao().getAll()) {
                if (master.getFarmId() != farmId) continue;
                for (String number : master.getBatchNumbers()) {
                    masterBatchNumbers.add(number);
                    if (master.getExportDate() > 0) exportedMasterBatchNumbers.add(number);
                }
            }
            available.removeIf(b -> {
                if (!db.processingPickDao().pending(farmId,b.getId()).isEmpty()) return true;
                if (!"RCN".equalsIgnoreCase(b.getProductType()) || b.getQualityGrade() == QualityBatchEntity.QualityGrade.REJECT) return true;
                for (StageRecordEntity record : inProcess) if (String.valueOf(b.getId()).equals(record.getBatchId())) return true;
                if (!db.revenueDao().getRevenuesByBatchId(b.getId()).isEmpty()) return true;
                com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity trace = db.batchTraceabilityDao().getByQualityBatchId(b.getId());
                if (trace != null && trace.getQualityBatchId() != null
                        && com.afrinuts.farmos.ui.plant.WarehouseLocationDisplay.dispatched(trace.getQualityBatchId(), warehouseMoves)) return true;
                if (trace == null && !masterBatchNumbers.contains(b.getBatchNumber())) return true;
                return exportedMasterBatchNumbers.contains(b.getBatchNumber());
            });
            available.sort((a,b) -> Long.compare(a.getProcessingDate(), b.getProcessingDate()));
            InventoryFragment.loadQueueStatuses(statuses -> {
                if (!statuses.isKnown()) {
                    runOnUiThread(() -> Toast.makeText(PlantHubActivity.this,
                            "Queue check failed: " + (statuses.error == null ? "Please retry." : statuses.error), Toast.LENGTH_LONG).show());
                    return;
                }
                available.removeIf(batch -> statuses.activeOffers.contains(String.valueOf(batch.getId()))
                        || statuses.activeOffers.contains(batch.getBatchNumber())
                        || Boolean.TRUE.equals(statuses.received.get(batch.getBatchNumber())));
                runOnUiThread(() -> chooseProcessingBatch(available));
            });
        }).start();
    }
    private void chooseProcessingBatch(List<QualityBatchEntity> batches) {
        if (batches.isEmpty()) { Toast.makeText(this, "No available RCN batches.", Toast.LENGTH_SHORT).show(); return; }
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<String> keys = new ArrayList<>();
        for (QualityBatchEntity batch : batches) {
            labels.add(com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),WarehouseProgramme.of(batch)) + " · " + BatchGradeDisplay.quality(batch) + " · "
                    + String.format(Locale.getDefault(), "%.0f kg", batch.getWeightKg()));
            keys.add(String.valueOf(batch.getId()));
        }
        PlantBatchPickerDialog.newInstance("Send a lot to processing", labels, keys, "processing",
                keys.get(0)).show(getSupportFragmentManager(), "plant_batch_picker");
    }
    private boolean isActiveSaleOffer(String status) {
        if (status == null) return true;
        String value = status.trim().toUpperCase(Locale.ROOT);
        return !"REJECTED".equals(value) && !"CANCELLED".equals(value) && !"CANCELED".equals(value) && !"EXPIRED".equals(value);
    }
    @Override public void onLotSelected(String batchId) {
        if (getResources().getConfiguration().smallestScreenWidthDp >= 600 && detailHost != null) {
            selectedLotId = batchId;
            if (adapter != null) adapter.line.setSelectedLotId(batchId);
            if (detailEmptyState != null) detailEmptyState.setVisibility(View.GONE);
            getSupportFragmentManager().beginTransaction().replace(R.id.detailContentContainer, LotDetailFragment.newInstance(batchId)).commit();
        } else {
            Intent intent = new Intent(this, LotDetailActivity.class); intent.putExtra(LotDetailActivity.EXTRA_BATCH_ID, batchId); startActivity(intent);
        }
    }

    @Override public void onInventoryLotSelected(String batchId, String kind) {
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        if (tablet && detailHost != null) {
            if (detailEmptyState != null) detailEmptyState.setVisibility(View.GONE);
            if (adapter != null) adapter.inventory.setSelectedLot(batchId, kind);
            Fragment detail;
            if ("WIP".equals(kind)) detail = LotDetailFragment.newInstance(batchId, true);
            else if ("RCN".equals(kind)) detail = RcnDetailFragment.newInstance(batchId);
            else detail = FinishedKernelsDetailFragment.newInstance(batchId);
            getSupportFragmentManager().beginTransaction().replace(R.id.detailContentContainer, detail).commit();
        } else {
            Intent intent = new Intent(this, InventoryDetailActivity.class);
            intent.putExtra(InventoryDetailActivity.EXTRA_BATCH_ID, batchId);
            intent.putExtra(InventoryDetailActivity.EXTRA_KIND, kind);
            startActivity(intent);
        }
    }

    public void clearLotSelection() {
        selectedLotId = null;
        if (adapter != null) adapter.line.setSelectedLotId(null);
        if (detailHost == null) return;
        androidx.fragment.app.Fragment detail = getSupportFragmentManager().findFragmentById(R.id.detailContentContainer);
        if (detail != null) getSupportFragmentManager().beginTransaction().remove(detail).commitNow();
        showSelectLotMessage();
    }

    public void clearInventorySelection() {
        if (adapter != null) adapter.inventory.setSelectedLot(null, null);
        if (detailHost == null) return;
        androidx.fragment.app.Fragment detail = getSupportFragmentManager().findFragmentById(R.id.detailContentContainer);
        if (detail != null) getSupportFragmentManager().beginTransaction().remove(detail).commitNow();
        showSelectLotMessage();
    }

    void sendInventoryRcn(String batchId) { sendRcnLotFromDetail(this, batchId); }

    static void sendRcnLotFromDetail(android.app.Activity host, String batchId) {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(host.getApplicationContext());
            SessionManager session = new SessionManager(host);
            UserEntity user = db.userDao().getUserByUid(session.getUserUid());
            long farmId = user == null ? 1 : user.getFarmId();
            List<QualityBatchEntity> allBatches = db.qualityBatchDao().getActiveBatchesByFarmId(farmId);
            List<StageRecordEntity> stages = db.stageRecordDao().getAll();
            StageRecordEntity latestShiftRecord=null;for(StageRecordEntity record:stages)if(record.getShift()!=null&&!record.getShift().trim().isEmpty()&&(latestShiftRecord==null||record.getDate()>latestShiftRecord.getDate()))latestShiftRecord=record;final String activeShift=latestShiftRecord==null?"Shift not recorded":latestShiftRecord.getShift().trim();
            Map<String,List<StageRecordEntity>> stageMap=new java.util.HashMap<>();for(StageRecordEntity record:stages)stageMap.computeIfAbsent(record.getBatchId(),k->new ArrayList<>()).add(record);
            Set<Long> revenueIds=new java.util.HashSet<>(),traceIds=new java.util.HashSet<>(),exportedIds=new java.util.HashSet<>();
            List<com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity> warehouseMoves=db.warehouseDao().moves(farmId);
            for(QualityBatchEntity candidate:allBatches){if(!db.revenueDao().getRevenuesByBatchId(candidate.getId()).isEmpty())revenueIds.add(candidate.getId());com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity trace=db.batchTraceabilityDao().getByQualityBatchId(candidate.getId());if(trace!=null){traceIds.add(candidate.getId());if(com.afrinuts.farmos.ui.plant.WarehouseLocationDisplay.dispatched(candidate.getId(),warehouseMoves))exportedIds.add(candidate.getId());}}
            InventoryFragment.loadQueueStatuses(statuses->{
                if(!statuses.isKnown()){host.runOnUiThread(()->Toast.makeText(host,"Queue check failed: " + (statuses.error == null ? "Please retry." : statuses.error),Toast.LENGTH_LONG).show());return;}
                InventoryFragment.RcnQueue queue=InventoryFragment.buildRcnQueue(allBatches,stageMap,revenueIds,traceIds,exportedIds,statuses.activeOffers,statuses.received);
                int index=-1;for(int n=0;n<queue.lots.size();n++)if(String.valueOf(queue.lots.get(n).getId()).equals(batchId)){index=n;break;}
                if(index<0){host.runOnUiThread(()->Toast.makeText(host,"This lot is no longer available in RCN inventory.",Toast.LENGTH_SHORT).show());return;}
                QualityBatchEntity lot=queue.lots.get(index),oldest=index>0?queue.lots.get(0):null;
                host.runOnUiThread(()->{if(oldest==null)ProcessingPicks.request(host,lot,null,activeShift,null);else FifoOverrideDialog.show(host,lot,oldest,reason->ProcessingPicks.request(host,lot,"FIFO override: "+reason,activeShift,oldest.getBatchNumber()));});
            });
        }).start();
    }

    private void showSelectLotMessage() {
        if (detailEmptyState != null) detailEmptyState.setVisibility(View.VISIBLE);
    }

    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        if (roleLocked) return;
        setIntent(intent);
        handleWarehouseNotification(intent);
        handleBinQr(intent);
    }
    private void handleBinQr(android.content.Intent intent){
        if(intent==null||adapter==null||pager==null)return;
        String code=intent.getStringExtra("warehouse_bin_code");if(code==null)return;
        intent.removeExtra("warehouse_bin_code");
        UserEntity.UserRole role=sessionManager.getUserRole();
        if(role==UserEntity.UserRole.FORKLIFT_OPERATOR||role==UserEntity.UserRole.OPERATOR||role==UserEntity.UserRole.FIELD_OFFICER)return;
        int index=adapter.keys.indexOf("WAREHOUSE");if(index<0)return;
        pager.setCurrentItem(index,false);pager.post(()->{if(adapter!=null)adapter.warehouse.openBinCode(code);});
    }
    private void handleWarehouseNotification(android.content.Intent intent) {
        // FCM's system-rendered notification supplies its data as plain extras.
        if(intent!=null && "warehouse_task".equals(intent.getStringExtra("type"))){
            android.os.Bundle extras=intent.getExtras();
            if(extras!=null)for(String key:new java.util.ArrayList<>(extras.keySet())){
                Object value=extras.get(key);
                if(value instanceof String)intent.putExtra("wh_"+key,(String)value);
            }
        }
        if(intent==null || intent.getStringExtra("wh_eventId")==null || adapter==null || pager==null)return;
        if(!com.afrinuts.farmos.data.notifications.WarehousePushTokens.eligible(this))return;
        if(!java.util.Objects.equals(sessionManager.getUserUid(),intent.getStringExtra("wh_uid")))return;
        int index=adapter.keys.indexOf("WAREHOUSE");if(index<0)return;
        com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.markSeen(
            intent.getStringExtra("wh_farmId"),intent.getStringExtra("wh_eventId"));
        pager.setCurrentItem(index,false);
        if("DISPATCH_READY".equals(intent.getStringExtra("wh_taskType"))){
            adapter.warehouse.openDispatchNotice(intent.getStringExtra("wh_batchId"));return;
        }
        if("STAGING_READY".equals(intent.getStringExtra("wh_taskType"))){
            adapter.warehouse.openWarehouseMap("STAGING");return;
        }
        if("true".equals(intent.getStringExtra("wh_blocked")) &&
                sessionManager.getUserRole()!=UserEntity.UserRole.FORKLIFT_OPERATOR){
            adapter.warehouse.openWarehouseMap(intent.getStringExtra("wh_zone"));return;
        }
        adapter.warehouse.highlightTask(intent.getStringExtra("wh_batchId"),
            intent.getStringExtra("wh_taskType"),intent.getStringExtra("wh_partIndex"));
    }

    @Override public void onSendLotToProcessing() { if (canStartProcessing()) openSendToProcessing(); }
    @Override public void onPutawayBatchSelected(String batchId) {
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",sessionManager.getUserRole(),businessRoles))return;
        if(adapter==null||pager==null)return;int index=adapter.keys.indexOf("WAREHOUSE");if(index<0){Toast.makeText(this,"Warehouse access is not available for this role.",Toast.LENGTH_SHORT).show();return;}
        pager.setCurrentItem(index,false);pager.post(()->{if(adapter!=null)adapter.openPutawayForBatch(batchId);});
    }

    static class PlantPagerAdapter extends FragmentStateAdapter {
        final PlantHubActivity host; final List<String> keys; final PlantHomeFragment line = new PlantHomeFragment(); final InventoryFragment inventory = new InventoryFragment(); final MachinesFragment machines; final WarehouseFragment warehouse; final List<Fragment> fragments = new ArrayList<>(); PlantPagerAdapter(PlantHubActivity a,List<String> k){super(a);host=a;keys=k;machines=MachinesFragment.newInstance(a.localUser==null?1:a.localUser.getFarmId());warehouse=WarehouseFragment.newInstance(a.localUser==null?1:a.localUser.getFarmId());for(String key:k)fragments.add("LINE".equals(key)?line:"INVENTORY".equals(key)?inventory:"WAREHOUSE".equals(key)?warehouse:"MACHINES".equals(key)?machines:PlantHomeFragment.empty("Nothing here yet."));}
        void refreshLine(){line.refresh(); host.refreshLineStatus();}
        void refreshInventory(){inventory.refresh();}
        void openWarehouseSetup(){if(warehouse.isAdded())warehouse.openSetup();}
        void openPutawayForBatch(String batchId){warehouse.openPutawayForBatch(batchId);}
        @NonNull @Override public Fragment createFragment(int p){return fragments.get(p);}
        @Override public int getItemCount(){return keys.size();}
    }

    public static class PlantBatchPickerDialog extends com.afrinuts.farmos.ui.farm.FarmDialogFragment {
        static final String RESULT_REQUEST = "plant_batch_picker_result";
        static final String ARG_ACTION = "action";
        static final String ARG_SELECTED_KEY = "selected_key";
        static final String ARG_OLDEST_KEY = "oldest_key";
        static final String ARG_SELECTED_INDEX = "selected_index";
        private static final String ARG_TITLE = "title";
        private static final String ARG_LABELS = "labels";
        private static final String ARG_KEYS = "keys";

        static PlantBatchPickerDialog newInstance(String title, List<String> labels,
                                                   List<String> keys, String action, String oldestKey) {
            PlantBatchPickerDialog dialog = new PlantBatchPickerDialog();
            Bundle args = new Bundle();
            args.putString(ARG_TITLE, title);
            args.putStringArrayList(ARG_LABELS, new ArrayList<>(labels));
            args.putStringArrayList(ARG_KEYS, new ArrayList<>(keys));
            args.putString(ARG_ACTION, action);
            args.putString(ARG_OLDEST_KEY, oldestKey);
            dialog.setArguments(args);
            return dialog;
        }

        @Override protected boolean shouldScrollSheetBody() { return false; }
        @Override protected boolean shouldSeparateSheetActions() { return false; }
        @Override protected int sheetCloseTopInsetDp() { return 0; }

        @NonNull @Override public android.app.Dialog onCreateDialog(@Nullable Bundle state) {
            Bundle args = getArguments();
            String titleText = args == null ? "Choose a lot" : args.getString(ARG_TITLE, "Choose a lot");
            ArrayList<String> labels = args == null ? new ArrayList<>() : args.getStringArrayList(ARG_LABELS);
            ArrayList<String> keys = args == null ? new ArrayList<>() : args.getStringArrayList(ARG_KEYS);
            if (labels == null) labels = new ArrayList<>();
            if (keys == null) keys = new ArrayList<>();
            final ArrayList<String> optionKeys = keys;

            LinearLayout content = new LinearLayout(requireContext());
            content.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(requireContext());
            title.setText(titleText);
            title.setTextSize(20);
            title.setTextColor(0xFF1C1B1A);
            title.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(requireContext(), R.font.manrope_extrabold));
            title.setPadding(0, 0, dp(48), dp(8));
            content.addView(title, new LinearLayout.LayoutParams(-1, -2));

            ScrollView scroll = new ScrollView(requireContext());
            scroll.setVerticalScrollBarEnabled(false);
            LinearLayout rows = new LinearLayout(requireContext());
            rows.setOrientation(LinearLayout.VERTICAL);
            int count = Math.min(labels.size(), optionKeys.size());
            for (int i = 0; i < count; i++) {
                final int selectedIndex = i;
                TextView row = new TextView(requireContext());
                row.setText(labels.get(i));
                row.setTextSize(15);
                row.setTextColor(0xFF1C1B1A);
                row.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(requireContext(), R.font.manrope_medium));
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(12), dp(16), dp(12));
                row.setMinHeight(dp(56));
                row.setBackground(inputBackground());
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                rowParams.bottomMargin = dp(8);
                rows.addView(row, rowParams);
                row.setOnClickListener(v -> {
                    Bundle result = new Bundle();
                    result.putString(ARG_ACTION, args == null ? "" : args.getString(ARG_ACTION, ""));
                    result.putString(ARG_SELECTED_KEY, optionKeys.get(selectedIndex));
                    result.putString(ARG_OLDEST_KEY, args == null ? null : args.getString(ARG_OLDEST_KEY));
                    result.putInt(ARG_SELECTED_INDEX, selectedIndex);
                    getParentFragmentManager().setFragmentResult(RESULT_REQUEST, result);
                    dismiss();
                });
            }
            scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
            int desiredHeight = Math.min(dp(440), Math.max(dp(56), count * dp(64)));
            content.addView(scroll, new LinearLayout.LayoutParams(-1, desiredHeight));

            Button cancel = new Button(requireContext());
            cancel.setText("Cancel");
            cancel.setAllCaps(false);
            cancel.setSingleLine(true);
            cancel.setTextSize(15);
            cancel.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(requireContext(), R.font.manrope_bold));
            cancel.setTextColor(0xFF1C1B1A);
            cancel.setMinWidth(0);
            cancel.setPadding(dp(12), 0, dp(12), 0);
            cancel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFF3EAD8));
            LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(-1, dp(52));
            cancelParams.topMargin = dp(16);
            content.addView(cancel, cancelParams);
            cancel.setOnClickListener(v -> dismiss());
            return new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setView(content).create();
        }

        private int dp(float value) {
            return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
        }

        private GradientDrawable inputBackground() {
            GradientDrawable background = new GradientDrawable();
            background.setColor(0xFFF6F1E7);
            background.setCornerRadius(dp(16));
            background.setStroke(dp(1), 0xFFE9E1CF);
            return background;
        }
    }
}
