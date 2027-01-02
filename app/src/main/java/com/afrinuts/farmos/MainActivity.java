package com.afrinuts.farmos;

import com.afrinuts.farmos.data.sync.FirestoreSyncManager;
import com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity;
import com.afrinuts.farmos.ui.auth.LoginActivity;
import com.afrinuts.farmos.ui.farm.FarmHubActivity;
import com.afrinuts.farmos.ui.finance.FinanceHubActivity;

import com.afrinuts.farmos.data.repository.BlockRepository;
import com.afrinuts.farmos.data.repository.ExpenseRepository;
import com.afrinuts.farmos.data.repository.RevenueRepository;
import com.afrinuts.farmos.data.repository.TaskRepository;
import com.afrinuts.farmos.data.repository.SupplierRepository;
import com.afrinuts.farmos.data.repository.QualityBatchRepository;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.QuerySnapshot;
import com.afrinuts.farmos.ui.compliance.ComplianceHubActivity;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.view.View;
import android.view.ViewGroup;
import android.view.MotionEvent;
import java.text.SimpleDateFormat;

import android.content.Intent;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.os.IBinder;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.afrinuts.farmos.data.sync.SyncService;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.ui.sync.SyncStatusReceiver;
import android.os.Bundle;
import android.util.Log;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.BlockEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseEntity;
import com.afrinuts.farmos.data.local.entity.RevenueEntity;
import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.ui.theme.HomeChartView;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.remote.FirebaseManager;
import com.afrinuts.farmos.utils.SessionManager;
import com.afrinuts.farmos.ui.notifications.NotificationBell;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "AfriNutsFarmOS";
    private static final int SUPPLIER_GOAL = 1000;
    private final ExecutorService databaseExecutor = Executors.newSingleThreadExecutor();

    // Sync Components
    private SyncManager syncManager;
    private FirestoreSyncManager firestoreSyncManager;
    private SyncService syncService;
    private boolean isBound = false;
    private SyncStatusReceiver syncReceiver;
    private boolean isSyncInitialized = false;

    private static ExecutorService backgroundExecutor;

    // UI Elements - Bottom Navigation
    private LinearLayout navHome;
    private LinearLayout navFarm;
    private LinearLayout navFinance;
    private LinearLayout navAnalytics;
    private ImageView navHomeIcon;
    private ImageView navFarmIcon;
    private ImageView navFinanceIcon;
    private ImageView navAnalyticsIcon;
    private TextView navHomeText;
    private TextView navFarmText;
    private TextView navFinanceText;
    private TextView navAnalyticsText;
    private LinearLayout navCompliance;
    private ImageView navComplianceIcon;
    private TextView navComplianceText;
    private LinearLayout navPlant;
    private ImageView navPlantIcon;
    private TextView navPlantText;

    // UI Elements - Toolbar
    private View btnProfile;
    private TextView toolbarSyncStatus;
    private TextView toolbarUserName;
    private View syncStatusDot;
    private ImageButton btnToolbarSync;
    private ImageButton homeNotificationButton;
    private TextView homeNotificationBadge;

    // Financial Snapshot
    private TextView monthlyRevenueText;
    private TextView monthlyExpensesText;
    private TextView netProfitText;
    private TextView revenueTrend;
    private TextView expenseTrend;

    // Recent Activity
    private LinearLayout recentActivityContainer;

    // Offline Banner
    private View offlineBanner;

    // Data
    private AppDatabase database;
    private View complianceRoleCard;
    private FarmEntity currentFarm;
    private List<BlockEntity> allBlocks;
    private SessionManager sessionManager;
    private UserEntity currentUser;

    // Repositories
    private BlockRepository blockRepository;
    private ExpenseRepository expenseRepository;
    private RevenueRepository revenueRepository;
    private TaskRepository taskRepository;

    // Navigation state
    private int currentNavItem = 0; // Home, Farm, Finance, Analytics, Compliance, Plant

    private ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            SyncService.LocalBinder binder = (SyncService.LocalBinder) service;
            syncService = binder.getService();
            isBound = true;
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            isBound = false;
        }
    };

    // ========================================
    // LIFECYCLE
    // ========================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize session manager
        sessionManager = new SessionManager(this);

        Log.d("MainActivity", "isLoggedIn: " + sessionManager.isLoggedIn());
        Log.d("MainActivity", "savedInstanceState: " + savedInstanceState);

        // Check if user is logged in
        if (!sessionManager.isLoggedIn()) {
            Log.d("MainActivity", "Not logged in, redirecting to Login");
            redirectToLogin();
            return;
        }


        // Role-specific overview setup can immediately schedule local data reads.
        // Make the database available before configureRoleOverview() runs.
        database = AppDatabase.getInstance(this);

        initViews();
        setupBottomNavigation();
        setupToolbar();
        setupProfileButton();

        long defaultFarmId = 1L;
        blockRepository = new BlockRepository(this, defaultFarmId);
        expenseRepository = new ExpenseRepository(this, defaultFarmId);
        revenueRepository = new RevenueRepository(this, defaultFarmId);
        taskRepository = new TaskRepository(this, defaultFarmId);

        loadCurrentUser();
        ensureFarmExists();

        setupSyncManager();
    }

    @Override
    protected void onResume() {
        super.onResume();
        com.afrinuts.farmos.data.notifications.WarehousePushTokens.register(this);
        currentNavItem = 0;
        setNavItemSelected(0);
        loadFarmData();
        observeWarehouseOverview();
        com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.observeTasks(warehouseNoticeRefresh);
        refreshWarehouseRoleOverview();
        refreshQcOverview();
        refreshFieldOfficerOverview();
        if (sessionManager != null
                && sessionManager.getUserRole() == UserEntity.UserRole.COMPLIANCE_OFFICER
                && complianceRoleCard != null) {
            refreshComplianceRoleOverview(complianceRoleCard);
        }

        if (sessionManager.isLoggedIn()) {
            loadCurrentUser();
        }
        NotificationBell.refresh(this, homeNotificationBadge);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        // Shutdown executor gracefully
        if (databaseExecutor != null && !databaseExecutor.isShutdown()) {
            databaseExecutor.shutdown();
            try {
                // Wait up to 1 second for tasks to complete
                if (!databaseExecutor.awaitTermination(1, TimeUnit.SECONDS)) {
                    databaseExecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                databaseExecutor.shutdownNow();
            }
        }

        if (isBound) {
            unbindService(connection);
        }
        if (syncReceiver != null) {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(syncReceiver);
        }
        if (syncManager != null) {
            syncManager.shutdown();
        }
    }

    // ========================================
    // UI INITIALIZATION
    // ========================================

    private void initViews() {
        // Bottom Navigation
        navHome = findViewById(R.id.navHome);
        navFarm = findViewById(R.id.navFarm);
        navFinance = findViewById(R.id.navFinance);
        navAnalytics = findViewById(R.id.navAnalytics);
        navCompliance = findViewById(R.id.navCompliance);
        navPlant = findViewById(R.id.navPlant);
        navHomeIcon = findViewById(R.id.navHomeIcon);
        navFarmIcon = findViewById(R.id.navFarmIcon);
        navFinanceIcon = findViewById(R.id.navFinanceIcon);
        navAnalyticsIcon = findViewById(R.id.navAnalyticsIcon);
        navComplianceIcon = findViewById(R.id.navComplianceIcon);
        navPlantIcon = findViewById(R.id.navPlantIcon);
        navHomeText = findViewById(R.id.navHomeText);
        navFarmText = findViewById(R.id.navFarmText);
        navFinanceText = findViewById(R.id.navFinanceText);
        navAnalyticsText = findViewById(R.id.navAnalyticsText);
        navComplianceText = findViewById(R.id.navComplianceText);
        navPlantText = findViewById(R.id.navPlantText);
        navAnalyticsText.setText("Reports");
        navComplianceText.setText("Certs");



        // Toolbar
        btnToolbarSync = findViewById(R.id.btnToolbarSync);
        homeNotificationButton = findViewById(R.id.homeNotificationButton);
        btnProfile = findViewById(R.id.btnProfile);
        if (btnProfile instanceof TextView) ((TextView) btnProfile).setText(new UserEntity(sessionManager.getUserName(), null, null, null, null).getInitials());
        toolbarSyncStatus = findViewById(R.id.toolbarSyncStatus);
        syncStatusDot = findViewById(R.id.syncStatusDot);

        // Welcome Header
        configureRcnHero();
        configureRoleOverview();
        TextView overviewDateText = findViewById(R.id.overviewDateText);
        if (overviewDateText != null) {
            overviewDateText.setText(new SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(new Date()) + " · Odienné");
        }

        // Financial Snapshot

        // Recent Activity

        // Offline Banner
        offlineBanner = findViewById(R.id.offlineBanner);
    }

    private void setupBottomNavigation() {
        navHome.setOnClickListener(v -> navigateToHome());
        navFarm.setOnClickListener(v -> navigateToFarm());
        navFinance.setOnClickListener(v -> navigateToFinance());
        navAnalytics.setOnClickListener(v -> navigateToAnalytics());
        navCompliance.setOnClickListener(v -> navigateToCompliance());
        if (navPlant != null) navPlant.setOnClickListener(v -> navigateToPlant());

        // Set default selected state
        setNavItemSelected(0);
    }

    private void navigateToCompliance() {
        if (!com.afrinuts.farmos.utils.AccessMap.canOpenHub(4, sessionManager.getUserRole())) {
            android.widget.Toast.makeText(this, com.afrinuts.farmos.utils.AccessMap.hubDeniedMessage(4), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (currentNavItem == 4) return;
        currentNavItem = 4;
        setNavItemSelected(4);

        Intent intent = new Intent(MainActivity.this, ComplianceHubActivity.class);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void navigateToPlant() {
        // Plant renders its role-locked screen without loading Plant data.
        if (currentNavItem == 5) return;
        currentNavItem = 5;
        setNavItemSelected(5);
        startActivity(new Intent(MainActivity.this, com.afrinuts.farmos.ui.plant.PlantHubActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private String currentBusinessRoles() {
        android.os.StrictMode.ThreadPolicy previous = android.os.StrictMode.getThreadPolicy();
        try {
            android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder(previous).permitAll().build());
            UserEntity user = com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(this)
                    .userDao().getUserByUid(sessionManager.getUserUid());
            return user == null ? "" : user.getBusinessRoles();
        } catch (Exception ignored) { return ""; }
        finally { android.os.StrictMode.setThreadPolicy(previous); }
    }

    private void navigateToHome() {
        if (!com.afrinuts.farmos.utils.AccessMap.canOpenHub(0, sessionManager.getUserRole())) {
            Toast.makeText(this, com.afrinuts.farmos.utils.AccessMap.hubDeniedMessage(0), Toast.LENGTH_LONG).show();
            return;
        }
        if (currentNavItem == 0) return;
        currentNavItem = 0;
        setNavItemSelected(0);
        // Show home content (already visible)
        // Refresh data
        loadFarmData();
    }

    private void navigateToFarm() {
        if (!com.afrinuts.farmos.utils.AccessMap.canOpenHub(1, sessionManager.getUserRole())) {
            android.widget.Toast.makeText(this, com.afrinuts.farmos.utils.AccessMap.hubDeniedMessage(1), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (currentNavItem == 1) return;
        currentNavItem = 1;
        setNavItemSelected(1);
        startActivity(new Intent(MainActivity.this, FarmHubActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private void navigateToFinance() {
        if (!com.afrinuts.farmos.utils.AccessMap.canOpenHub(2,sessionManager.getUserRole(),sessionManager.getBusinessRoles())) {
            android.widget.Toast.makeText(this, com.afrinuts.farmos.utils.AccessMap.hubDeniedMessage(2), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (currentNavItem == 2) return;
        currentNavItem = 2;
        setNavItemSelected(2);
        startActivity(new Intent(MainActivity.this, FinanceHubActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private void navigateToAnalytics() {
        if (!com.afrinuts.farmos.utils.AccessMap.canOpenHub(3, sessionManager.getUserRole(), sessionManager.getBusinessRoles())) {
            android.widget.Toast.makeText(this, com.afrinuts.farmos.utils.AccessMap.hubDeniedMessage(3), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (currentNavItem == 3) return;
        currentNavItem = 3;
        setNavItemSelected(3);
        startActivity(new Intent(MainActivity.this, AnalyticsHubActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private boolean usesGreenRcnHero() {
        UserEntity.UserRole role = sessionManager.getUserRole();
        return role == UserEntity.UserRole.OWNER || role == UserEntity.UserRole.CEO
                || role == UserEntity.UserRole.MANAGER || role == UserEntity.UserRole.SUPERVISOR;
    }

    private void configureRcnHero() {
        com.google.android.material.card.MaterialCardView card = findViewById(R.id.homeRcnHero);
        HomeChartView chart = findViewById(R.id.homeRcnChart);
        if (card == null || chart == null) return;
        boolean green = usesGreenRcnHero();
        chart.setSeasonHero(green);
        ViewGroup axis = findViewById(R.id.homeRcnAxis);
        if (green) {
            axis.setVisibility(View.VISIBLE);
            chart.setContentDescription("Cumulative RCN received · Jan, Mar, May, Jul, Sep, Dec");
            return;
        }

        // Preserve the existing Overview appearance for the remaining roles.
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        if (tablet && card.getParent() instanceof View) {
            View row = (View) card.getParent();
            ViewGroup.LayoutParams rowParams = row.getLayoutParams();
            rowParams.height = dp(280);
            row.setLayoutParams(rowParams);
        }
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.surface));
        if (card.getChildCount() > 0) card.getChildAt(0).setBackground(null);
        TextView label = findViewById(R.id.homeRcnLabel);
        TextView number = findViewById(R.id.homeRcnNumber);
        TextView unit = findViewById(R.id.homeRcnUnit);
        TextView legacy = findViewById(R.id.homeRcnLegacySeason);
        label.setTextColor(0xFF3D3A35);
        label.setTextSize(tablet ? 18 : 15);
        number.setTextColor(0xFF1C1B1A);
        number.setTextSize(tablet ? 48 : 40);
        unit.setTextColor(0xFF3D3A35);
        unit.setTextSize(tablet ? 24 : 20);
        legacy.setTextColor(0xFF59544C);
        legacy.setVisibility(View.VISIBLE);
        for (int i = 0; i < axis.getChildCount(); i++)
            ((TextView) axis.getChildAt(i)).setTextColor(0xFF59544C);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) chart.getLayoutParams();
        lp.height = dp(tablet ? 68 : 88);
        lp.topMargin = dp(tablet ? 10 : 16);
        chart.setLayoutParams(lp);
    }

    private void configureRoleOverview() {
        UserEntity.UserRole role = sessionManager.getUserRole();
        if (role == UserEntity.UserRole.SUPERVISOR) {
            java.util.List<String> farmTabs = java.util.Arrays.asList(
                    com.afrinuts.farmos.utils.AccessMap.farmTabs(role, sessionManager.getBusinessRoles()));
            if (!farmTabs.contains("BLOCKS")) findViewById(R.id.homeBlockStatusCard).setVisibility(View.GONE);
            if (!farmTabs.contains("SUPPLIERS")) findViewById(R.id.homeSupplierCard).setVisibility(View.GONE);
        }
        if (role == UserEntity.UserRole.COMPLIANCE_OFFICER) {
            View date = findViewById(R.id.overviewDateText);
            if (date == null || !(date.getParent() instanceof View)
                    || !(((View) date.getParent()).getParent() instanceof View)
                    || !(((View) date.getParent()).getParent().getParent() instanceof LinearLayout)) return;
            LinearLayout content = (LinearLayout) ((View) date.getParent()).getParent().getParent();
            for (int i = 1; i < content.getChildCount(); i++) content.getChildAt(i).setVisibility(View.GONE);
            View roleCard = getLayoutInflater().inflate(R.layout.view_forklift_overview, content, false);
            complianceRoleCard = roleCard;
            content.addView(roleCard, Math.min(1, content.getChildCount()));
            View hero = roleCard.findViewById(R.id.forkliftHero);
            ((TextView) roleCard.findViewById(R.id.roleOverviewTitle)).setText("Compliance Officer");
            ((TextView) roleCard.findViewById(R.id.roleOverviewPurpose))
                    .setText("Keep certification evidence ready — publish only what is proven.");
            ImageView icon = roleCard.findViewById(R.id.roleOverviewIcon);
            icon.setImageResource(R.drawable.ic_overview_shield_check);
            icon.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
            ((TextView) roleCard.findViewById(R.id.roleOverviewAction)).setText("Open Certs ›");
            ((TextView) roleCard.findViewById(R.id.roleOverviewFirstLabel)).setText("Certification programmes");
            ((TextView) roleCard.findViewById(R.id.roleOverviewSecondLabel)).setText("Checks due");
            ((TextView) roleCard.findViewById(R.id.forkliftOccupiedCaption)).setText("Loading local work…");
            ((TextView) roleCard.findViewById(R.id.forkliftTasksCaption)).setText("Loading local work…");
            hero.setOnClickListener(v -> navigateToCompliance());
            refreshComplianceRoleOverview(roleCard);
            return;
        }
        if (role != UserEntity.UserRole.OPERATOR && role != UserEntity.UserRole.FORKLIFT_OPERATOR
                && role != UserEntity.UserRole.QC_OFFICER && role != UserEntity.UserRole.FIELD_OFFICER) return;
        View date = findViewById(R.id.overviewDateText);
        if (date == null || !(date.getParent() instanceof View)
                || !(((View) date.getParent()).getParent() instanceof View)
                || !(((View) date.getParent()).getParent().getParent() instanceof LinearLayout)) return;
        LinearLayout content = (LinearLayout) ((View) date.getParent()).getParent().getParent();
        for (int i = 1; i < content.getChildCount(); i++) content.getChildAt(i).setVisibility(View.GONE);
        View cards = getLayoutInflater().inflate(R.layout.view_forklift_overview, content, false);
        content.addView(cards);
        cards.findViewById(R.id.forkliftHero).setOnClickListener(v -> {
            if (role == UserEntity.UserRole.FIELD_OFFICER) navigateToFarm();
            else navigateToPlant();
        });
        if (role == UserEntity.UserRole.FIELD_OFFICER) {
            ((TextView) cards.findViewById(R.id.roleOverviewTitle)).setText("Field Officer");
            ((TextView) cards.findViewById(R.id.roleOverviewPurpose))
                    .setText("Onboard suppliers and record farm inspections.");
            ImageView icon = cards.findViewById(R.id.roleOverviewIcon);
            icon.setImageResource(R.drawable.ic_nav_sprout);
            icon.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
            ((TextView) cards.findViewById(R.id.roleOverviewAction)).setText("Open Farm · Suppliers ›");
            ((TextView) cards.findViewById(R.id.roleOverviewFirstLabel)).setText("Suppliers onboarded");
            ((TextView) cards.findViewById(R.id.roleOverviewSecondLabel)).setText("Inspections pending validation");
            ((TextView) cards.findViewById(R.id.forkliftOccupiedCaption)).setText("Loading local work…");
            return;
        }
        if (role == UserEntity.UserRole.OPERATOR || role == UserEntity.UserRole.QC_OFFICER) {
            boolean qc = role == UserEntity.UserRole.QC_OFFICER;
            ((TextView) cards.findViewById(R.id.roleOverviewTitle)).setText(qc ? "QC Officer" : "Plant Operator");
            ((TextView) cards.findViewById(R.id.roleOverviewPurpose)).setText(qc
                    ? "Check finished kernels and held lots." : "Run your assigned stage on the line.");
            android.widget.ImageView icon = cards.findViewById(R.id.roleOverviewIcon);
            icon.setImageResource(qc ? R.drawable.ic_overview_shield_check : R.drawable.ic_factory);
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            ((TextView) cards.findViewById(R.id.roleOverviewAction)).setText(qc
                    ? "Open Plant · Inventory ›" : "Open Plant · Line ›");
            if (!qc) {
                TextView stage = cards.findViewById(R.id.roleOverviewStage);
                stage.setVisibility(View.VISIBLE);
                stage.setText("No stage assigned");
            }
            if (qc) {
                ((TextView) cards.findViewById(R.id.roleOverviewFirstLabel)).setText("Quality batches");
                ((TextView) cards.findViewById(R.id.roleOverviewSecondLabel)).setText("Held bins");
                ((TextView) cards.findViewById(R.id.forkliftOccupiedCaption)).setText("Loading local work…");
            }
        }
        if (role != UserEntity.UserRole.QC_OFFICER)
            ((TextView) cards.findViewById(R.id.forkliftTasksCaption)).setText("Warehouse tasks still open");
    }

    private void refreshComplianceRoleOverview(View roleCard) {
        if (database == null || databaseExecutor.isShutdown()) return;
        databaseExecutor.execute(() -> {
            int programmeCount = -1;
            int checksDue = -1;
            boolean workUnavailable = false;
            try {
                FarmEntity farm = database.farmDao().getFirstFarm();
                if (farm != null) {
                    long farmId = farm.getId();
                    java.util.List<com.afrinuts.farmos.data.local.entity.CertificationEntity> certs =
                            database.certificationDao().getCertificationsByFarmId(farmId);
                    java.util.List<com.afrinuts.farmos.data.local.entity.DocumentEntity> docs =
                            database.documentDao().getDocumentsByFarmId(farmId);
                    java.util.List<com.afrinuts.farmos.data.local.entity.AuditEntity> audits =
                            database.auditDao().getAuditsByFarmId(farmId);
                    java.util.List<com.afrinuts.farmos.data.local.entity.InspectionEntity> inspections =
                            database.inspectionDao().getInspectionsByFarmId(farmId);
                    programmeCount = certs == null ? 0 : certs.size();
                    java.util.List<com.afrinuts.farmos.ui.compliance.DueExpiringAdapter.Row> rows =
                            com.afrinuts.farmos.ui.compliance.DueAlertRules.buildRows(
                                    certs, docs, audits, inspections, System.currentTimeMillis());
                    checksDue = 0;
                    for (com.afrinuts.farmos.ui.compliance.DueExpiringAdapter.Row row : rows)
                        if (row.viewType == 1) checksDue++;
                }
            } catch (Exception error) {
                workUnavailable = true;
                Log.w(TAG, "Unable to load Compliance overview counts", error);
            }
            final int finalProgrammeCount = programmeCount;
            final int finalChecksDue = checksDue;
            final boolean finalWorkUnavailable = workUnavailable;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || roleCard == null || !roleCard.isAttachedToWindow()) return;
                TextView programmeValue = roleCard.findViewById(R.id.forkliftOccupiedValue);
                TextView programmeCaption = roleCard.findViewById(R.id.forkliftOccupiedCaption);
                TextView dueValue = roleCard.findViewById(R.id.forkliftTasksValue);
                TextView dueCaption = roleCard.findViewById(R.id.forkliftTasksCaption);
                if (finalProgrammeCount < 0) programmeCaption.setText(finalWorkUnavailable
                        ? "Work data unavailable" : "No data yet");
                else {
                    programmeValue.setText(String.valueOf(finalProgrammeCount));
                    programmeValue.setVisibility(View.VISIBLE);
                    programmeCaption.setText("saved certification programmes");
                }
                if (finalChecksDue < 0) dueCaption.setText(finalWorkUnavailable
                        ? "Work data unavailable" : "No data yet");
                else {
                    dueValue.setText(String.valueOf(finalChecksDue));
                    dueValue.setVisibility(View.VISIBLE);
                    dueCaption.setText("in the existing Due window");
                }
            });
        });
    }

    private final android.os.Handler warehouseRefreshHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable warehouseNoticeRefresh=()->{
        if(!isFinishing()&&!isDestroyed())refreshWarehouseRoleOverview();
    };
    private final Runnable warehouseRefresh = () -> refreshWarehouseRoleOverview();
    private androidx.room.InvalidationTracker.Observer warehouseObserver;
    private void observeWarehouseOverview() {
        if (database == null || sessionManager == null || warehouseObserver != null) return;
        UserEntity.UserRole role = sessionManager.getUserRole();
        if (role != UserEntity.UserRole.FORKLIFT_OPERATOR && role != UserEntity.UserRole.OPERATOR) return;
        warehouseObserver = new androidx.room.InvalidationTracker.Observer("quality_batches",
                "warehouse_locations", "warehouse_parts", "warehouse_processing_picks",
                "location_moves", "processing_stage_records") {
            @Override public void onInvalidated(java.util.Set<String> tables) {
                warehouseRefreshHandler.removeCallbacks(warehouseRefresh);
                warehouseRefreshHandler.postDelayed(warehouseRefresh, 300);
            }
        };
        database.getInvalidationTracker().addObserver(warehouseObserver);
    }
    @Override protected void onPause() {
        com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.stopObservingTasks(warehouseNoticeRefresh);
        if (warehouseObserver != null && database != null) {
            database.getInvalidationTracker().removeObserver(warehouseObserver);
            warehouseObserver = null;
        }
        warehouseRefreshHandler.removeCallbacks(warehouseRefresh);
        ++warehouseOverviewGeneration;
        super.onPause();
    }

    private int warehouseOverviewGeneration;
    private void refreshWarehouseRoleOverview() {
        if (sessionManager == null || findViewById(R.id.forkliftHero) == null) return;
        UserEntity.UserRole role = sessionManager.getUserRole();
        if (role != UserEntity.UserRole.FORKLIFT_OPERATOR && role != UserEntity.UserRole.OPERATOR) return;
        int generation = ++warehouseOverviewGeneration;
        showForkliftCounts(null, null, "Loading local work…");
        if (database == null || databaseExecutor.isShutdown()) {
            showForkliftCounts(null, null, "Work data unavailable");
            return;
        }
        try {
            databaseExecutor.execute(() -> {
                String roles = "";
                long farmId = 1;
                try {
                    UserEntity user = sessionManager.getUserUid() == null
                            ? database.userDao().getUserById(sessionManager.getUserId())
                            : database.userDao().getUserByUid(sessionManager.getUserUid());
                    if (user != null) {
                        roles = user.getBusinessRoles();
                        farmId = user.getFarmId();
                        if (role == UserEntity.UserRole.OPERATOR) {
                            String label = com.afrinuts.farmos.utils.PlantAssignment.label(user);
                            runOnUiThread(() -> {
                                TextView view = findViewById(R.id.roleOverviewStage);
                                if (view != null && generation == warehouseOverviewGeneration) view.setText(label);
                            });
                        }
                    }
                    com.afrinuts.farmos.ui.plant.WarehouseFragment.loadOverviewCounts(
                        getApplicationContext(), farmId, databaseExecutor, roles,
                        new com.afrinuts.farmos.ui.plant.WarehouseFragment.OverviewCountsCallback() {
                            @Override public void onCounts(int occupied, int tasks) {
                                runOnUiThread(() -> {
                                    if (!isFinishing() && !isDestroyed() && generation == warehouseOverviewGeneration)
                                        showForkliftCounts(occupied, tasks, "");
                                });
                            }
                            @Override public void onUnavailable() { showWarehouseOverviewUnavailable(generation); }
                        });
                } catch (Exception e) {
                    Log.w(TAG, "Could not load warehouse overview", e);
                    showWarehouseOverviewUnavailable(generation);
                }
            });
        } catch (RejectedExecutionException e) { showForkliftCounts(null, null, "Work data unavailable"); }
    }
    private void showWarehouseOverviewUnavailable(int generation) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed() && generation == warehouseOverviewGeneration)
                showForkliftCounts(null, null, "Work data unavailable");
        });
    }
    private String overviewStageName(int stage) {
        String[] names = {"", "Intake / storage", "Calibration", "Steaming / roasting",
                "Shelling / cutting", "Borma drying", "Humidification", "Peeling",
                "Grading / colour sorting", "Packing / metal detection"};
        return names[stage];
    }

    private void refreshQcOverview() {
        if (sessionManager == null || sessionManager.getUserRole() != UserEntity.UserRole.QC_OFFICER
                || findViewById(R.id.forkliftHero) == null) return;
        int generation = ++warehouseOverviewGeneration;
        showForkliftCounts(null, null, "Loading local work…");
        if (database == null || databaseExecutor.isShutdown()) {
            showForkliftCounts(null, null, "Work data unavailable");
            return;
        }
        try {
            databaseExecutor.execute(() -> {
                Integer quality = null, held = null;
                try {
                    UserEntity user = sessionManager.getUserUid() == null
                            ? database.userDao().getUserById(sessionManager.getUserId())
                            : database.userDao().getUserByUid(sessionManager.getUserUid());
                    FarmEntity farm = user == null ? database.farmDao().getFirstFarm() : null;
                    if (user != null || farm != null) {
                        long farmId = user != null ? user.getFarmId() : farm.getId();
                        int total = database.qualityBatchDao().getTotalBatchCount(farmId);
                        int heldCount = 0;
                        for (com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity bin
                                : database.warehouseDao().locations(farmId))
                            if ("HELD".equals(bin.getZone()) && bin.getCurrentBatchId() != null) heldCount++;
                        quality = total;
                        held = heldCount;
                    }
                } catch (Exception e) { Log.w(TAG, "Could not load QC overview counts", e); }
                final Integer qualityCount = quality, heldCount = held;
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && generation == warehouseOverviewGeneration)
                        showForkliftCounts(qualityCount, heldCount, "Work data unavailable");
                });
            });
        } catch (RejectedExecutionException e) { showForkliftCounts(null, null, "Work data unavailable"); }
    }

    private void refreshFieldOfficerOverview() {
        if (sessionManager == null || sessionManager.getUserRole() != UserEntity.UserRole.FIELD_OFFICER
                || findViewById(R.id.forkliftHero) == null) return;
        int generation = ++warehouseOverviewGeneration;
        showForkliftCounts(null, null, "Loading local work…");
        if (database == null || databaseExecutor.isShutdown()) {
            showForkliftCounts(null, null, "Work data unavailable");
            return;
        }
        try {
            databaseExecutor.execute(() -> {
                Integer suppliers = null, inspections = null;
                try {
                    UserEntity user = sessionManager.getUserUid() == null
                            ? database.userDao().getUserById(sessionManager.getUserId())
                            : database.userDao().getUserByUid(sessionManager.getUserUid());
                    if (user != null && user.getFarmId() > 0) {
                        int total = database.supplierDao().getTotalSupplierCount(user.getFarmId());
                        int pending = database.supplierInspectionDao().countUnvalidatedByFarmId(user.getFarmId());
                        suppliers = total;
                        inspections = pending;
                    }
                } catch (Exception e) { Log.w(TAG, "Could not load Field Officer overview counts", e); }
                final Integer supplierCount = suppliers, inspectionCount = inspections;
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && generation == warehouseOverviewGeneration)
                        showForkliftCounts(supplierCount, inspectionCount, "Work data unavailable");
                });
            });
        } catch (RejectedExecutionException e) { showForkliftCounts(null, null, "Work data unavailable"); }
    }

    private void showForkliftCounts(Integer occupied, Integer tasks, String status) {
        TextView binValue = findViewById(R.id.forkliftOccupiedValue);
        TextView taskValue = findViewById(R.id.forkliftTasksValue);
        TextView binCaption = findViewById(R.id.forkliftOccupiedCaption);
        TextView taskCaption = findViewById(R.id.forkliftTasksCaption);
        if (binValue == null || taskValue == null || binCaption == null || taskCaption == null) return;
        boolean loaded = occupied != null && tasks != null;
        binValue.setVisibility(loaded ? View.VISIBLE : View.GONE);
        taskValue.setVisibility(loaded ? View.VISIBLE : View.GONE);
        if (loaded) {
            binValue.setText(String.format(Locale.getDefault(), "%,d", occupied));
            taskValue.setText(String.format(Locale.getDefault(), "%,d", tasks));
        }
        boolean qc = sessionManager.getUserRole() == UserEntity.UserRole.QC_OFFICER;
        boolean field = sessionManager.getUserRole() == UserEntity.UserRole.FIELD_OFFICER;
        binCaption.setText(loaded ? (field ? "Suppliers on the onboarding list"
                : qc ? "Batches with a quality record" : "Bins holding a batch or part") : status);
        taskCaption.setText(loaded ? (field ? "Inspections awaiting validation"
                : qc ? "Bins in Held / quarantine" : "Warehouse tasks still open") : "");
    }

    private void setNavItemSelected(int position) {
        int inactiveColor = Color.rgb(201, 194, 180);
        int activeColor = ContextCompat.getColor(this, android.R.color.white);
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        boolean financeAllowed=com.afrinuts.farmos.utils.AccessMap.canOpenHub(2,sessionManager.getUserRole(),sessionManager.getBusinessRoles());
        if (navFinance != null) navFinance.setVisibility((tablet || financeAllowed) ? View.VISIBLE : View.GONE);
        setHomeNavState(navHome, navHomeIcon, navHomeText, position == 0, inactiveColor, activeColor);
        setHomeNavState(navFarm, navFarmIcon, navFarmText, position == 1, inactiveColor, activeColor);
        if (navFinance != null) setHomeNavState(navFinance, navFinanceIcon, navFinanceText, position == 2, inactiveColor, activeColor);
        setHomeNavState(navAnalytics, navAnalyticsIcon, navAnalyticsText, position == 3, inactiveColor, activeColor);
        setHomeNavState(navCompliance, navComplianceIcon, navComplianceText, position == 4, inactiveColor, activeColor);
        if (navPlant != null) setHomeNavState(navPlant, navPlantIcon, navPlantText, position == 5, inactiveColor, activeColor);
        if (navAnalytics != null) navAnalytics.setVisibility(sessionManager.canViewAnalytics() ? View.VISIBLE : View.GONE);
        applyNavGeometry();
    }

    private void setHomeNavState(LinearLayout item, ImageView icon, TextView label, boolean active,
                                 int inactiveColor, int activeColor) {
        item.setOrientation(active ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        item.setGravity(android.view.Gravity.CENTER);
        item.setPadding(active ? dp(16) : 0, 0, active ? dp(16) : 0, 0);
        item.setBackgroundResource(active ? R.drawable.bg_nav_active_pill : 0);
        LinearLayout.LayoutParams fixedItem = (LinearLayout.LayoutParams) item.getLayoutParams();
        fixedItem.width = active ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(44);
        fixedItem.weight = 0;
        fixedItem.height = dp(48);
        item.setLayoutParams(fixedItem);
        ViewGroup.LayoutParams iconParams = icon.getLayoutParams();
        iconParams.width = dp(20);
        iconParams.height = dp(20);
        icon.setLayoutParams(iconParams);
        label.setTextSize(14);
        label.setTypeface(Typeface.create(ResourcesCompat.getFont(this, R.font.manrope_extrabold), Typeface.NORMAL));
        label.setVisibility(active ? View.VISIBLE : View.GONE);
        label.setTextColor(active ? activeColor : inactiveColor);
        label.setAlpha(1f);
        LinearLayout.LayoutParams labelParams = (LinearLayout.LayoutParams) label.getLayoutParams();
        labelParams.topMargin = active ? 0 : 4;
        labelParams.setMarginStart(active ? dp(7) : 0);
        label.setLayoutParams(labelParams);
        icon.setColorFilter(active ? activeColor : inactiveColor);
    }

    private void applyNavGeometry() {
        if (navHome == null || !(navHome.getParent() instanceof LinearLayout)) return;
        LinearLayout row = (LinearLayout) navHome.getParent();
        row.setPadding(dp(6), dp(6), dp(6), dp(6));
        row.removeAllViews();
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(0, 1, 1f);
        LinearLayout[] items = getResources().getConfiguration().smallestScreenWidthDp >= 600
                ? new LinearLayout[]{navHome, navFarm, navFinance, navAnalytics, navCompliance, navPlant}
                : com.afrinuts.farmos.utils.AccessMap.canOpenHub(2,sessionManager.getUserRole(),sessionManager.getBusinessRoles())
                    ? new LinearLayout[]{navHome, navFarm, navFinance, navAnalytics, navCompliance, navPlant}
                    : new LinearLayout[]{navHome, navFarm, navAnalytics, navCompliance, navPlant};
        if (sessionManager.getUserRole() == UserEntity.UserRole.FORKLIFT_OPERATOR
                || sessionManager.getUserRole() == UserEntity.UserRole.OPERATOR) {
            items = new LinearLayout[]{navHome, navPlant};
        }
        if (sessionManager.getUserRole() == UserEntity.UserRole.SUPERVISOR) {
            items = sessionManager.isNdcSupervisor()
                    ? new LinearLayout[]{navHome, navFarm, navPlant}
                    : new LinearLayout[]{navHome, navFarm};
        }
        if (sessionManager.getUserRole() == UserEntity.UserRole.QC_OFFICER) {
            items = new LinearLayout[]{navHome, navPlant, navAnalytics, navCompliance};
        }
        if (sessionManager.getUserRole() == UserEntity.UserRole.FIELD_OFFICER) {
            items = new LinearLayout[]{navHome, navFarm};
        }
        if (!sessionManager.canViewAnalytics()) {
            java.util.ArrayList<android.widget.LinearLayout> allowed = new java.util.ArrayList<>();
            for (android.widget.LinearLayout item : items) if (item != navAnalytics) allowed.add(item);
            items = allowed.toArray(new android.widget.LinearLayout[0]);
        }
        row.setWeightSum(items.length - 1f);
        for (int i = 0; i < items.length; i++) {
            LinearLayout item = items[i];
            boolean active = item == navHome && navHomeText.getVisibility() == View.VISIBLE
                    || item == navFarm && navFarmText.getVisibility() == View.VISIBLE
                    || item == navFinance && navFinanceText.getVisibility() == View.VISIBLE
                    || item == navAnalytics && navAnalyticsText.getVisibility() == View.VISIBLE
                    || item == navCompliance && navComplianceText.getVisibility() == View.VISIBLE
                    || item == navPlant && navPlantText.getVisibility() == View.VISIBLE;
            item.setVisibility(View.VISIBLE);
            item.setLayoutParams(new LinearLayout.LayoutParams(
                    active ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(44), dp(48)));
            row.addView(item);
            if (i < items.length - 1)
                row.addView(new android.widget.Space(this), new LinearLayout.LayoutParams(gap));
        }
    }

    private int getThemeColor(int attr) {
        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(attr, typedValue, true);
        return typedValue.data;
    }

    private void setupToolbar() {
        homeNotificationBadge = NotificationBell.wire(this, homeNotificationButton);
        NotificationBell.refresh(this, homeNotificationBadge);
        if (btnToolbarSync != null) {
            btnToolbarSync.setOnClickListener(v -> {
                if (currentFarm != null && syncManager != null) {
                    if (!syncManager.isSyncing()) {
                        Toast.makeText(this, "Syncing...", Toast.LENGTH_SHORT).show();
                        animateSyncButton(btnToolbarSync, true);
                        syncManager.forceSyncNow();
                    } else {
                        Toast.makeText(this, "Sync already in progress", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    Toast.makeText(this, "Sync not ready", Toast.LENGTH_SHORT).show();
                }
            });
        }

    }

    private void setupProfileButton() {
        if (btnProfile != null) {
            btnProfile.setOnClickListener(v -> showProfileMenu());
        }
    }

    private void showProfileMenu() {
        if (btnProfile == null) return;
        String uid = sessionManager.getUserUid();
        new Thread(() -> {
            com.afrinuts.farmos.data.local.entity.UserEntity currentUser = null;
            try {
                if (uid != null) currentUser = database.userDao().getUserByUid(uid);
            } catch (Exception ignored) { }
            boolean canAddLeave = sessionManager.isCEO() || sessionManager.isOwner()
                    || (currentUser != null && currentUser.getBusinessRolesList().contains("HR"));
            runOnUiThread(() -> showProfileMenu(canAddLeave));
        }, "account-menu-role-check").start();
    }

    private void showProfileMenu(boolean canAddLeave) {
        if (btnProfile == null || isFinishing()) return;
        PopupWindow popup = new PopupWindow(this);
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(20));
        background.setStroke(dp(1), 0xFFE9E1CF);
        menu.setBackground(background);
        menu.setElevation(dp(8));

        if (sessionManager.canManageUsers()) {
            addAccountMenuItem(menu, popup, "Team", R.drawable.ic_person_add, 0xFF1C1B1A, false, () -> {
                if (currentFarm != null) {
                    startActivity(new Intent(MainActivity.this, com.afrinuts.farmos.ui.users.UsersListActivity.class));
                }
            });
        }
        addAccountMenuItem(menu, popup, "Settings", R.drawable.ic_settings, 0xFF1C1B1A, false,
                () -> startActivity(new Intent(MainActivity.this, com.afrinuts.farmos.ui.settings.SettingsActivity.class)));
        if (sessionManager.isOwner() || sessionManager.isCEO() || sessionManager.isManager())
            addAccountMenuItem(menu, popup, "Sync Center", R.drawable.ic_sync, 0xFF1C1B1A, false,
                    () -> startActivity(new Intent(MainActivity.this, com.afrinuts.farmos.ui.sync.SyncCenterActivity.class)));
        if (com.afrinuts.farmos.utils.AccessMap.canOpenScreen("IntegrityCenterActivity", sessionManager.getUserRole()))
            addAccountMenuItem(menu, popup, "Integrity Center", R.drawable.ic_security, 0xFF1C1B1A, false,
                    () -> startActivity(new Intent(MainActivity.this, com.afrinuts.farmos.ui.integrity.IntegrityCenterActivity.class)));
        if (canAddLeave)
            addAccountMenuItem(menu, popup, "Add leave request", R.drawable.ic_calendar_add, 0xFF1C1B1A, false,
                    () -> com.afrinuts.farmos.ui.workforce.AddLeaveRequestDialog.newInstance()
                            .show(getSupportFragmentManager(), "AddLeaveRequestDialog"));
        View divider = new View(this);
        divider.setBackgroundColor(0xFFE9E1CF);
        menu.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        addAccountMenuItem(menu, popup, "Logout", R.drawable.ic_logout, 0xFFB3402A, true,
                this::showLogoutDialog);

        popup.setContentView(menu);
        popup.setWidth(dp(220));
        popup.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        popup.setElevation(dp(8));
        popup.showAsDropDown(btnProfile, -dp(172), dp(8));
    }

    private void addAccountMenuItem(LinearLayout menu, PopupWindow popup, String title, int iconRes,
                                    int textColor, boolean bold, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0xFFEFEAE2),
                new ColorDrawable(Color.TRANSPARENT), null));

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(textColor);
        row.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(textColor);
        label.setTextSize(15);
        label.setTypeface(Typeface.create(ResourcesCompat.getFont(this, bold ? R.font.manrope : R.font.manrope_medium),
                bold ? Typeface.BOLD : Typeface.NORMAL));
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelParams.setMarginStart(dp(12));
        row.addView(label, labelParams);

        menu.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        row.setOnClickListener(v -> {
            popup.dismiss();
            action.run();
        });
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    // ========================================
    // USER & SESSION
    // ========================================

    private void loadCurrentUser() {
        // First check if session is valid
        if (!sessionManager.isLoggedIn()) {
            Log.d(TAG, "Session not logged in, redirecting to login");
            redirectToLogin();
            return;
        }

        long userId = sessionManager.getUserId();
        String userUid = sessionManager.getUserUid();

        Log.d(TAG, "Loading user - ID: " + userId + ", UID: " + userUid);

        // Validate user ID
        if (userId <= 0) {
            Log.e(TAG, "Invalid user ID: " + userId);
            sessionManager.logout();
            redirectToLogin();
            return;
        }

        databaseExecutor.execute(() -> {
            UserEntity user = database.userDao().getUserById(userId);
            runOnUiThread(() -> {
                if (user == null) {
                    Log.e(TAG, "User ID " + userId + " not found in local database");

                    // Only try to recover if we have a valid UID
                    if (userUid != null && !userUid.isEmpty() && !"null".equals(userUid)) {
                        fetchUserFromFirestore(userUid);
                    } else {
                        Log.e(TAG, "No valid UID for recovery, logging out");
                        sessionManager.logout();
                        redirectToLogin();
                    }
                } else {
                    currentUser = user;

                    // Update toolbar with user name
                    String firstName = currentUser.getName() != null && !currentUser.getName().isEmpty()
                            ? currentUser.getName().split(" ")[0]
                            : "User";

                    if (toolbarUserName != null) {
                        toolbarUserName.setText("Hi, " + firstName);
                        toolbarUserName.setVisibility(View.VISIBLE);
                    }

                    // Only initialize sync if user is active
                    if (currentUser.isActive()) {
                        initializeSyncListener();
                    } else {
                        Log.e(TAG, "User is inactive, logging out");
                        sessionManager.logout();
                        redirectToLogin();
                    }
                }
            });
        });
    }

    private void fetchUserFromFirestore(String userUid) {
        Log.d(TAG, "Attempting to recover user from Firestore with UID: " + userUid);

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        db.collection("users").document(userUid).get()
                .addOnSuccessListener(documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        Boolean isActive = documentSnapshot.getBoolean("isActive");
                        if (isActive != null && !isActive) {
                            Log.e(TAG, "User is inactive in Firestore");
                            sessionManager.logout();
                            redirectToLogin();
                            return;
                        }

                        UserEntity user = documentToUser(documentSnapshot);
                        if (user != null) {
                            // Save to local database
                            databaseExecutor.execute(() -> {
                                // Check if user already exists to avoid duplicates
                                UserEntity existing = database.userDao().getUserByUid(user.getUid());
                                long id;
                                if (existing != null) {
                                    // Update existing
                                    user.setLocalId(existing.getLocalId());
                                    database.userDao().update(user);
                                    id = existing.getLocalId();
                                    Log.d(TAG, "Updated existing user from Firestore: " + user.getName());
                                } else {
                                    // Insert new
                                    id = database.userDao().insert(user);
                                    user.setLocalId(id);
                                    Log.d(TAG, "Created new user from Firestore: " + user.getName());
                                }

                                final long finalId = id;
                                runOnUiThread(() -> {
                                    currentUser = user;

                                    // Update session with correct local ID
                                    sessionManager.logout(); // Clear old session
                                    sessionManager.createLoginSession(user);

                                    String firstName = user.getName().split(" ")[0];
                                    if (toolbarUserName != null) {
                                        toolbarUserName.setText("Hi, " + firstName);
                                    }

                                    Toast.makeText(this, "Welcome back, " + firstName, Toast.LENGTH_SHORT).show();
                                    initializeSyncListener();
                                });
                            });
                        } else {
                            Log.e(TAG, "Failed to convert user from Firestore");
                            sessionManager.logout();
                            redirectToLogin();
                        }
                    } else {
                        Log.e(TAG, "User not found in Firestore");
                        sessionManager.logout();
                        redirectToLogin();
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Failed to fetch user from Firestore", e);
                    sessionManager.logout();
                    redirectToLogin();
                });
    }

    private UserEntity documentToUser(DocumentSnapshot doc) {
        try {
            String uid = doc.getId();
            String name = doc.getString("name");
            String roleStr = doc.getString("role");
            String phone = doc.getString("phone");
            String email = doc.getString("email");
            String bio = doc.getString("bio");
            String company = doc.getString("company");
            String title = doc.getString("title");
            Long lastLoginAt = doc.getLong("lastLoginAt");
            String lastLoginIp = doc.getString("lastLoginIp");
            String lastLoginDevice = doc.getString("lastLoginDevice");
            String authMethodStr = doc.getString("authMethod");
            Boolean isActive = doc.getBoolean("isActive");
            Long createdAt = doc.getLong("createdAt");
            Long updatedAt = doc.getLong("updatedAt");
            Long localId = doc.getLong("localId");

            // ✅ IMPORTANT: Get password hash from Firestore
            String passwordHash = doc.getString("passwordHash");

            UserEntity.UserRole role;
            try {
                role = UserEntity.UserRole.valueOf(roleStr);
            } catch (Exception e) {
                Log.e(TAG, "Invalid role: " + roleStr);
                return null;
            }

            Object farmIdObj = doc.get("farmId");
            long farmId = 1;
            if (farmIdObj instanceof Long) {
                farmId = (Long) farmIdObj;
            } else if (farmIdObj instanceof String) {
                try {
                    farmId = Long.parseLong((String) farmIdObj);
                } catch (NumberFormatException e) {
                    Log.e(TAG, "Invalid farmId format");
                }
            }

            UserEntity user;

            if (UserEntity.AuthMethod.PASSWORD.name().equals(authMethodStr)) {
                // ✅ For password users, use the Firebase Auth constructor
                user = new UserEntity(
                        uid,
                        name,
                        role,
                        phone,
                        email,
                        passwordHash != null ? passwordHash : "", // Use password hash from Firestore
                        farmId
                );
            } else {
                // For PIN users
                user = new UserEntity(
                        name,
                        role,
                        phone,
                        "", // pinHash will be set separately
                        farmId
                );
                user.setUid(uid);
            }

            user.setAuthMethod(UserEntity.AuthMethod.valueOf(authMethodStr));
            user.setActive(isActive != null ? isActive : true);
            if (createdAt != null) user.setCreatedAt(createdAt);
            user.setUpdatedAt(updatedAt != null ? updatedAt : (createdAt != null ? createdAt : 0));
            if (localId != null && localId > 0) user.setLocalId(localId);
            user.setBio(bio);
            user.setCompany(company);
            user.setTitle(title);
            if (lastLoginAt != null) user.setLastLoginAt(lastLoginAt);
            user.setLastLoginIp(lastLoginIp);
            user.setLastLoginDevice(lastLoginDevice);

            // ✅ For password users, ensure password hash is set
            if (UserEntity.AuthMethod.PASSWORD.name().equals(authMethodStr) && passwordHash != null) {
                user.setPasswordHash(passwordHash);
            }

            return user;
        } catch (Exception e) {
            Log.e(TAG, "Error converting document to user", e);
            return null;
        }
    }

    private void initializeSyncListener() {
        if (currentFarm == null) {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (currentFarm != null) {
                    setupSyncListener();
                }
            }, 500);
        } else {
            setupSyncListener();
        }
    }

    private void redirectToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

// ========================================
    // FARM MANAGEMENT
    // ========================================

    private void ensureFarmExists() {
        databaseExecutor.execute(() -> {
            FarmEntity existingFarm = database.farmDao().getFirstFarm();

            if (existingFarm == null) {
                Log.d(TAG, "No farm found. Creating default farm...");

                FarmEntity odienneFarm = new FarmEntity(
                        "AfriNuts Odienné",
                        "Odienné, Côte d'Ivoire",
                        35.0,
                        35.0,
                        100,
                        null
                );

                long id = database.farmDao().insert(odienneFarm);
                Log.d(TAG, "Created farm with ID: " + id);
                existingFarm = database.farmDao().getFirstFarm();
            }

            List<BlockEntity> farmBlocks = database.blockDao().getBlocksByFarmId(existingFarm.getId());
            boolean hasPlantedDate = false;
            for (BlockEntity block : farmBlocks) {
                Long plantedDate = block.getPlantedDate();
                if (plantedDate != null && plantedDate > 0) {
                    hasPlantedDate = true;
                    break;
                }
            }
            if (!hasPlantedDate) {
                if (Integer.valueOf(2024).equals(existingFarm.getPlantingYear())) {
                    existingFarm.setPlantingYear(null);
                    existingFarm.setUpdatedAt(System.currentTimeMillis());
                    database.farmDao().update(existingFarm);
                    Log.i(TAG, "Cleared legacy plantingYear 2024 for farm " + existingFarm.getId());
                }
                FirebaseManager.getInstance().clearLegacyPlantingYearIfUnplanted(String.valueOf(existingFarm.getId()));
            }

            final FarmEntity farm = existingFarm;

            runOnUiThread(() -> {
                currentFarm = farm;

                long farmId = farm.getId();
                blockRepository = new BlockRepository(MainActivity.this, farmId);
                expenseRepository = new ExpenseRepository(MainActivity.this, farmId);
                revenueRepository = new RevenueRepository(MainActivity.this, farmId);
                taskRepository = new TaskRepository(MainActivity.this, farmId);

                firestoreSyncManager = FirestoreSyncManager.getInstance(MainActivity.this);
                // Start the role-scoped pull as soon as the farm is known on a fresh install.
                // Repairs may require network calls and must not delay the first snapshot.
                firestoreSyncManager.startListening(String.valueOf(farmId), sessionManager.isOwner(),
                        sessionManager.getUserUid(), sessionManager.isSupervisor());
                runProductTypeBackfillBeforeListening(farmId, () ->
                        runKernelRatioBackfillBeforeListening(farmId, () ->
                                runQualityBatchesSplitBackfillBeforeListening(farmId, () ->
                                        runSupplierActivationRepairBeforeListening(farmId, () -> {
                            firestoreSyncManager.startListening(String.valueOf(farmId), sessionManager.isOwner(), sessionManager.getUserUid(), sessionManager.isSupervisor());

                            loadFarmData();

                            if (currentUser != null) {
                                initializeSyncListener();
                            }

                            if (sessionManager.isOwner()) {
                                loadUsersFromFirestore();
                            }
                        }))));

            });
        });
    }

    private void runProductTypeBackfillBeforeListening(long farmId, Runnable onComplete) {
        databaseExecutor.execute(() -> {
            android.content.SharedPreferences repairs =
                    getSharedPreferences("farm_os_repairs", MODE_PRIVATE);
            String doneKey = "product_type_backfill_v1_done";
            if (repairs.getBoolean(doneKey, false)) {
                runOnUiThread(onComplete);
                return;
            }

            syncManager.setSyncCenterContext(farmId, null);
            String[] batchNumbers = {
                    "AFN-COOP-CONV-260710-4A76",
                    "AFN-COOP-ORG-260710-C97E",
                    "AFN-FARM-ORG-260710-34D1",
                    "AFN-INDP-CONV-261108-DAF0D5",
                    "AFN-INDP-CONV-261111-0BE9A9",
                    "AFN-INDP-CONV-261121-1FB0B8",
                    "AFN-INDP-CONV-261127-E3A3E2",
                    "AFN-INDP-ORG-260710-8DD0"
            };

            try {
                for (String batchNumber : batchNumbers) {
                    try {
                        QualityBatchEntity batch = database.qualityBatchDao().getBatchByNumber(batchNumber);
                        if (batch == null) {
                            Log.i(TAG, "Backfill: batch " + batchNumber + " not found on this device");
                            continue;
                        }
                        String productType = batch.getProductType();
                        if (productType == null || productType.trim().isEmpty()) {
                            batch.setProductType("RCN");
                            batch.setUpdatedAt(System.currentTimeMillis());
                            database.qualityBatchDao().update(batch);
                            syncManager.queueForSync("quality_batch", batch.getId(),
                                    com.afrinuts.farmos.data.local.entity.SyncEntity.SyncAction.UPDATE);
                            Log.i(TAG, "Backfill: repaired batch " + batchNumber);
                        } else {
                            Log.i(TAG, "Backfill: batch " + batchNumber
                                    + " already set to " + productType);
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Backfill: failed for batch " + batchNumber, e);
                    }
                }
            } finally {
                repairs.edit().putBoolean(doneKey, true).apply();
                syncManager.triggerAutoSync();
                runOnUiThread(onComplete);
            }
        });
    }

    private void runKernelRatioBackfillBeforeListening(long farmId, Runnable onComplete) {
        databaseExecutor.execute(() -> {
            android.content.SharedPreferences repairs =
                    getSharedPreferences("farm_os_repairs", MODE_PRIVATE);
            String doneKey = "kernel_ratio_percent_backfill_v1_done";
            if (repairs.getBoolean(doneKey, false)) {
                runOnUiThread(onComplete);
                return;
            }

            syncManager.setSyncCenterContext(farmId, null);
            int repaired = 0;
            try {
                for (QualityBatchEntity batch : database.qualityBatchDao().getBatchesByFarmId(farmId)) {
                    try {
                        double ratio = batch.getKernelRatio();
                        // No real yield is below 1%: values in (0, 1) are stored fractions.
                        // This applies to RCN and kernel batches; percent values and zero stay unchanged.
                        if (ratio > 0 && ratio < 1) {
                            batch.setKernelRatio(ratio * 100);
                            batch.setUpdatedAt(System.currentTimeMillis());
                            database.qualityBatchDao().update(batch);
                            syncManager.queueForSync("quality_batch", batch.getId(),
                                    com.afrinuts.farmos.data.local.entity.SyncEntity.SyncAction.UPDATE);
                            repaired++;
                            Log.i(TAG, "Kernel ratio backfill: repaired batch " + batch.getBatchNumber()
                                    + " " + ratio + " -> " + batch.getKernelRatio());
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Kernel ratio backfill: failed for batch " + batch.getBatchNumber(), e);
                    }
                }
                Log.i(TAG, "Kernel ratio backfill: repaired " + repaired + " batches");
            } finally {
                repairs.edit().putBoolean(doneKey, true).apply();
                syncManager.triggerAutoSync();
                runOnUiThread(onComplete);
            }
        });
    }

    private void runQualityBatchesSplitBackfillBeforeListening(long farmId, Runnable onComplete) {
        databaseExecutor.execute(() -> {
            android.content.SharedPreferences repairs =
                    getSharedPreferences("farm_os_repairs", MODE_PRIVATE);
            String doneKey = "quality_batches_collection_split_v1_done";
            if (repairs.getBoolean(doneKey, false)) {
                runOnUiThread(onComplete);
                return;
            }

            // Collection routing is already handled by normal batch writes. Do not
            // re-upload unchanged local rows or rewrite their logical timestamps.
            repairs.edit().putBoolean(doneKey, true).apply();
            runOnUiThread(onComplete);
        });
    }

    private void runSupplierActivationRepairBeforeListening(long farmId, Runnable onComplete) {
        databaseExecutor.execute(() -> {
            syncManager.setSyncCenterContext(farmId, null);
            SupplierRepository supplierRepository = new SupplierRepository(this, farmId);
            QualityBatchRepository batchRepository = new QualityBatchRepository(this, farmId);
            List<SupplierEntity> suppliersToActivate = new ArrayList<>();
            try {
                for (SupplierEntity supplier : supplierRepository.getSuppliersSync()) {
                    if (supplier == null || supplier.getStatus() != SupplierEntity.SupplierStatus.PENDING) {
                        continue;
                    }
                    List<QualityBatchEntity> batches =
                            batchRepository.getBatchesBySupplierIdSync(supplier.getId());
                    if (batches != null && !batches.isEmpty()) {
                        suppliersToActivate.add(supplier);
                    } else {
                        Log.i(TAG, "Activation repair: " + supplier.getName() + " ("
                                + supplier.getId() + ") left Pending — no deliveries");
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Activation repair: failed while checking suppliers", e);
                runOnUiThread(onComplete);
                return;
            }

            activateNextPendingSupplier(supplierRepository, suppliersToActivate, 0,
                    onComplete);
        });
    }

    private void activateNextPendingSupplier(SupplierRepository supplierRepository,
            List<SupplierEntity> suppliers, int index, Runnable onComplete) {
        if (index >= suppliers.size()) {
            runOnUiThread(onComplete);
            return;
        }

        SupplierEntity supplier = suppliers.get(index);
        supplier.setStatus(SupplierEntity.SupplierStatus.ACTIVE);
        supplier.setActive(true);
        supplier.setUpdatedAt(System.currentTimeMillis());
        supplierRepository.updateSupplier(supplier, new SupplierRepository.RepositoryCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                Log.i(TAG, "Activation repair: " + supplier.getName() + " set Active");
                activateNextPendingSupplier(supplierRepository, suppliers, index + 1, onComplete);
            }

            @Override
            public void onError(String error) {
                Log.e(TAG, "Activation repair: failed for " + supplier.getName()
                        + " (" + supplier.getId() + "): " + error);
                activateNextPendingSupplier(supplierRepository, suppliers, index + 1, onComplete);
            }
        });
    }

    private void loadFarmData() {
        // ✅ Check if executor is still alive
        if (databaseExecutor == null || databaseExecutor.isShutdown() || databaseExecutor.isTerminated()) {
            Log.w(TAG, "loadFarmData called after executor shutdown");
            return;
        }

        try {
            databaseExecutor.execute(() -> {
                try {
                    FarmEntity farm = database.farmDao().getFirstFarm();

                    if (farm != null) {
                        List<BlockEntity> blocks = database.blockDao().getBlocksByFarmId(farm.getId());
                        loadHomeQualityMetrics(farm.getId());

                        final FarmEntity finalFarm = farm;
                        final List<BlockEntity> finalBlocks = blocks;
                        runOnUiThread(() -> {
                            currentFarm = finalFarm;
                            allBlocks = finalBlocks;
                            updateHomeBlockHeatmap(finalBlocks);
                        });
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error loading farm data", e);
                }
            });
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "loadFarmData rejected - executor already shut down", e);
        }
    }

    private void updateHomeBlockHeatmap(List<BlockEntity> blocks) {
        TextView averageSurvival = findViewById(R.id.homeAverageBlockSurvival);
        LinearLayout grid = findViewById(R.id.homeBlockHeatmapGrid);
        LinearLayout legend = findViewById(R.id.homeBlockHeatmapLegend);
        if (averageSurvival == null || grid == null || legend == null) return;

        int plantedCount = 0;
        double survivalTotal = 0;
        if (blocks != null) {
            for (BlockEntity block : blocks) {
                if (block != null && (block.isPlanted()
                        || block.getStatus() == BlockEntity.BlockStatus.SEEDLING
                        || block.getStatus() == BlockEntity.BlockStatus.CLEARED
                        || block.getStatus() == BlockEntity.BlockStatus.PLOWED)) {
                    plantedCount++;
                    survivalTotal += block.getSurvivalRate();
                }
            }
        }
        averageSurvival.setText(plantedCount == 0
                ? "—%"
                : String.format(Locale.getDefault(), "%.0f%%", survivalTotal / plantedCount));

        float density = getResources().getDisplayMetrics().density;
        int configuredWidthDp = getResources().getConfiguration().screenWidthDp;
        boolean tablet = configuredWidthDp >= 600;
        int gridWidthDp = Math.min(tablet ? 420 : 344, Math.max(36, configuredWidthDp - 80));
        int cellSize = Math.max(1, Math.min(Math.round((tablet ? 52 : 42) * density),
                (int) ((gridWidthDp - 36f) * density / 7f)));
        int gap = Math.round((tablet ? 8 : 6) * density);
        grid.removeAllViews();

        BlockEntity[] blocksByGridPosition = new BlockEntity[35];
        if (blocks != null) {
            for (BlockEntity block : blocks) {
                if (block == null || block.getBlockName() == null) continue;
                String name = block.getBlockName().trim().toUpperCase(Locale.ROOT);
                if (name.length() < 2) continue;
                char row = name.charAt(0);
                int column;
                try {
                    column = Integer.parseInt(name.substring(1));
                } catch (NumberFormatException ignored) {
                    continue;
                }
                int rowIndex = row - 'A';
                if (rowIndex >= 0 && rowIndex < 5 && column >= 1 && column <= 7) {
                    blocksByGridPosition[rowIndex * 7 + column - 1] = block;
                }
            }
        }

        for (int rowIndex = 0; rowIndex < 5; rowIndex++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, cellSize);
            if (rowIndex > 0) rowParams.topMargin = gap;
            grid.addView(row, rowParams);

            for (int column = 0; column < 7; column++) {
                int index = rowIndex * 7 + column;
                String blockName = String.valueOf((char) ('A' + rowIndex)) + (column + 1);
                BlockEntity block = blocksByGridPosition[index];
                BlockEntity.BlockStatus status = block == null || block.getStatus() == null
                        ? BlockEntity.BlockStatus.NOT_CLEARED : block.getStatus();
                TextView cell = new TextView(this);
                cell.setText(blockName);
                cell.setTextColor(Color.WHITE);
                cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, tablet ? 13 : 11);
                cell.setTypeface(ResourcesCompat.getFont(this, R.font.manrope_extrabold));
                cell.setGravity(android.view.Gravity.CENTER);
                cell.setIncludeFontPadding(false);
                cell.setBackground(createHeatmapCellBackground(status));
                cell.setContentDescription(blockName + " · " + status.getDisplayName());
                if (block != null) {
                    cell.setOnClickListener(v -> {
                        Intent intent = new Intent(MainActivity.this,
                                com.afrinuts.farmos.ui.farm.FarmHubActivity.class);
                        intent.putExtra(com.afrinuts.farmos.ui.farm.FarmHubActivity.EXTRA_OPEN_BLOCK_ID,
                                block.getId());
                        startActivity(intent);
                    });
                } else {
                    cell.setClickable(false);
                    cell.setFocusable(false);
                }
                LinearLayout.LayoutParams cellParams = new LinearLayout.LayoutParams(cellSize, cellSize);
                if (column > 0) cellParams.leftMargin = gap;
                row.addView(cell, cellParams);
            }
        }

        legend.removeAllViews();
        if (getResources().getConfiguration().screenWidthDp >= 600) {
            BlockEntity.BlockStatus[] tabletLegendOrder = {
                    BlockEntity.BlockStatus.PLANTED,
                    BlockEntity.BlockStatus.NOT_CLEARED,
                    BlockEntity.BlockStatus.SEEDLING,
                    BlockEntity.BlockStatus.CLEARED,
                    BlockEntity.BlockStatus.PLOWED,
                    BlockEntity.BlockStatus.HARVESTED
            };
            for (BlockEntity.BlockStatus status : tabletLegendOrder) {
                addHeatmapLegendRow(legend, new BlockEntity.BlockStatus[]{status}, density);
            }
        } else {
            addHeatmapLegendRow(legend, new BlockEntity.BlockStatus[]{
                    BlockEntity.BlockStatus.PLANTED,
                    BlockEntity.BlockStatus.NOT_CLEARED,
                    BlockEntity.BlockStatus.CLEARED
            }, density);
            addHeatmapLegendRow(legend, new BlockEntity.BlockStatus[]{
                    BlockEntity.BlockStatus.PLOWED,
                    BlockEntity.BlockStatus.HARVESTED,
                    BlockEntity.BlockStatus.SEEDLING
            }, density);
        }
    }

    private android.graphics.drawable.GradientDrawable createHeatmapCellBackground(
            BlockEntity.BlockStatus status) {
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(getHeatmapStatusColor(status));
        background.setCornerRadius(8 * getResources().getDisplayMetrics().density);
        return background;
    }

    private int getHeatmapStatusColor(BlockEntity.BlockStatus status) {
        if (status == null) status = BlockEntity.BlockStatus.HARVESTED;
        switch (status) {
            case NOT_CLEARED:
                return ContextCompat.getColor(this, android.R.color.holo_red_dark);
            case CLEARED:
                return ContextCompat.getColor(this, android.R.color.holo_orange_dark);
            case PLOWED:
                return ContextCompat.getColor(this, android.R.color.holo_blue_dark);
            case SEEDLING:
                return ContextCompat.getColor(this, android.R.color.holo_green_light);
            case PLANTED:
                return ContextCompat.getColor(this, R.color.primary);
            case HARVESTED:
                return ContextCompat.getColor(this, R.color.sandy);
            default:
                return ContextCompat.getColor(this, R.color.primary);
        }
    }

    private void addHeatmapLegendRow(LinearLayout legend, BlockEntity.BlockStatus[] statuses,
                                    float density) {
        boolean tablet = getResources().getConfiguration().screenWidthDp >= 600;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (legend.getChildCount() > 0) rowParams.topMargin = Math.round(8 * density);
        legend.addView(row, rowParams);

        for (int i = 0; i < statuses.length; i++) {
            BlockEntity.BlockStatus status = statuses[i];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(android.view.Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) itemParams.leftMargin = Math.round(14 * density);
            row.addView(item, itemParams);

            View swatch = new View(this);
            android.graphics.drawable.GradientDrawable swatchBackground =
                    new android.graphics.drawable.GradientDrawable();
            swatchBackground.setColor(getHeatmapStatusColor(status));
            swatchBackground.setCornerRadius(3 * density);
            swatch.setBackground(swatchBackground);
            item.addView(swatch, new LinearLayout.LayoutParams(
                    Math.round((tablet ? 12 : 10) * density),
                    Math.round((tablet ? 12 : 10) * density)));

            TextView label = new TextView(this);
            label.setText(status.getDisplayName());
            label.setTextColor(Color.parseColor("#3D3A35"));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, tablet ? 14 : 12);
            label.setTypeface(ResourcesCompat.getFont(this, R.font.manrope_bold));
            label.setIncludeFontPadding(false);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelParams.leftMargin = Math.round(6 * density);
            item.addView(label, labelParams);
        }
    }

    private void loadHomeQualityMetrics(long farmId) {
        if (databaseExecutor == null || databaseExecutor.isShutdown()) return;
        try {
            databaseExecutor.execute(() -> {
                try {
                    Calendar now = Calendar.getInstance();
                    Calendar start = (Calendar) now.clone();
                    start.set(Calendar.DAY_OF_YEAR, 1);
                    start.set(Calendar.HOUR_OF_DAY, 0);
                    start.set(Calendar.MINUTE, 0);
                    start.set(Calendar.SECOND, 0);
                    start.set(Calendar.MILLISECOND, 0);
                    long startOfYear = start.getTimeInMillis();
                    Calendar end = (Calendar) start.clone();
                    end.add(Calendar.YEAR, 1);
                    long endOfYear = end.getTimeInMillis();
                    List<QualityBatchEntity> batches = database.qualityBatchDao().getBatchesByFarmId(farmId);
                    List<SupplierEntity> suppliers = database.supplierDao().getSuppliersByFarmId(farmId);
                    Calendar priorStart = (Calendar) start.clone();
                    priorStart.add(Calendar.YEAR, -1);
                    Calendar priorCutoff = (Calendar) now.clone();
                    priorCutoff.add(Calendar.YEAR, -1);
                    priorCutoff.set(Calendar.HOUR_OF_DAY, 23);
                    priorCutoff.set(Calendar.MINUTE, 59);
                    priorCutoff.set(Calendar.SECOND, 59);
                    priorCutoff.set(Calendar.MILLISECOND, 999);
                    long priorStartMillis = priorStart.getTimeInMillis();
                    long priorCutoffMillis = priorCutoff.getTimeInMillis();
                    long nowMillis = now.getTimeInMillis();
                    double rcnKg = 0, currentYtdKg = 0, priorYtdKg = 0;
                    float[] monthlyKg = new float[12];
                    int premium = 0, standard = 0, reject = 0;
                    for (QualityBatchEntity batch : batches) {
                        if (batch == null || !batch.isRcn()) continue;
                        long date = batch.getProcessingDate();
                        double kg = Math.max(0, batch.getWeightKg());
                        if (date >= priorStartMillis && date <= priorCutoffMillis) priorYtdKg += kg;
                        if (date < startOfYear || date >= endOfYear) continue;
                        if (date <= nowMillis) currentYtdKg += kg;
                        rcnKg += kg;
                        Calendar batchDate = Calendar.getInstance();
                        batchDate.setTimeInMillis(date);
                        int month = batchDate.get(Calendar.MONTH);
                        monthlyKg[month] += (float) kg;
                        QualityBatchEntity.QualityGrade grade = batch.getQualityGrade();
                        if (grade == QualityBatchEntity.QualityGrade.PREMIUM) premium++;
                        else if (grade == QualityBatchEntity.QualityGrade.STANDARD) standard++;
                        else if (grade == QualityBatchEntity.QualityGrade.REJECT) reject++;
                    }
                    int graded = premium + standard + reject;
                    int onboarded = 0;
                    for (SupplierEntity supplier : suppliers) {
                        if (supplier.getStatus() == SupplierEntity.SupplierStatus.ACTIVE) onboarded++;
                    }
                    final double finalRcnKg = rcnKg;
                    final boolean greenHero = usesGreenRcnHero();
                    final Long seasonChange = priorYtdKg > 0
                            ? Math.round((currentYtdKg - priorYtdKg) * 100 / priorYtdKg) : null;
                    float[] cumulativeKg = monthlyKg.clone();
                    double runningKg = 0;
                    for (int month = 0; month < cumulativeKg.length; month++) {
                        runningKg += monthlyKg[month];
                        cumulativeKg[month] = (float) runningKg;
                    }
                    final float[] chartKg = greenHero ? cumulativeKg : monthlyKg;
                    final int finalPremium = premium, finalStandard = standard, finalReject = reject;
                    final int finalGraded = graded, finalOnboarded = onboarded;
                    final int finalSupplierTotal = SUPPLIER_GOAL;
                    runOnUiThread(() -> {
                        TextView rcn = findViewById(R.id.homeRcnNumber);
                        TextView premiumPercent = findViewById(R.id.homePremiumGradePercent);
                        TextView standardPercent = findViewById(R.id.homeStandardGradePercent);
                        TextView rejectPercent = findViewById(R.id.homeRejectGradePercent);
                        TextView gradedCount = findViewById(R.id.homeGradedCount);
                        TextView supplierOnboarded = findViewById(R.id.homeSupplierOnboarded);
                        TextView supplierTotal = findViewById(R.id.homeSupplierTotal);
                        TextView supplierRemaining = findViewById(R.id.homeSupplierRemaining);
                        TextView supplierProgressText = findViewById(R.id.homeSupplierProgressText);
                        ProgressBar supplierProgress = findViewById(R.id.homeSupplierProgress);
                        HomeChartView area = findViewById(R.id.homeRcnChart);
                        HomeChartView pie = findViewById(R.id.homeGradePie);
                        HomeChartView bars = findViewById(R.id.homeGradeBars);
                        if (rcn == null || premiumPercent == null || standardPercent == null || rejectPercent == null
                                || gradedCount == null || supplierOnboarded == null || supplierTotal == null
                                || supplierRemaining == null || supplierProgressText == null || supplierProgress == null
                                || area == null || pie == null || bars == null) return;
                        rcn.setText(String.format(Locale.getDefault(), "%,.0f", finalRcnKg));
                        area.setMode(HomeChartView.Mode.AREA);
                        area.setValues(chartKg);
                        TextView pill = findViewById(R.id.homeRcnPill);
                        if (pill != null && greenHero) {
                            if (seasonChange == null) {
                                pill.setVisibility(View.GONE);
                            } else {
                                String arrow = seasonChange < 0 ? "↘ −" : seasonChange > 0 ? "↗ +" : "→ ";
                                pill.setText(arrow + Math.abs(seasonChange) + "% vs last season");
                                pill.setVisibility(View.VISIBLE);
                            }
                        }
                        pie.setMode(HomeChartView.Mode.PIE);
                        pie.setValues(new float[]{finalPremium, finalStandard, finalReject});
                        bars.setMode(HomeChartView.Mode.BARS);
                        bars.setValues(new float[]{finalPremium, finalStandard, finalReject});
                        int[] gradePercentages = gradePercentages(finalPremium, finalStandard, finalReject);
                        premiumPercent.setText(gradePercentages[0] + "%");
                        standardPercent.setText(gradePercentages[1] + "%");
                        rejectPercent.setText(gradePercentages[2] + "%");
                        gradedCount.setText(String.valueOf(finalGraded));
                        supplierOnboarded.setText(String.valueOf(finalOnboarded));
                        supplierTotal.setText(String.format(Locale.getDefault(), "%,d", finalSupplierTotal));
                        int toGo = Math.max(finalSupplierTotal - finalOnboarded, 0);
                        if (getResources().getConfiguration().screenWidthDp >= 600) {
                            supplierRemaining.setText(toGo + " still to onboard");
                        } else {
                            supplierRemaining.setText(toGo + " to go");
                        }
                        int percent = finalSupplierTotal == 0 ? 0 : Math.round(finalOnboarded * 100f / finalSupplierTotal);
                        supplierProgress.setProgress(percent);
                        supplierProgressText.setText(percent + "%");
                    });
                } catch (Exception e) {
                    Log.e(TAG, "Error loading Home quality metrics", e);
                }
            });
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "Home quality metrics load rejected", e);
        }
    }

    private static int[] gradePercentages(int premium, int standard, int reject) {
        int[] counts = {Math.max(0, premium), Math.max(0, standard), Math.max(0, reject)};
        int total = counts[0] + counts[1] + counts[2];
        if (total == 0) return new int[]{0, 0, 0};

        int[] percentages = new int[3];
        float[] remainders = new float[3];
        int assigned = 0;
        for (int i = 0; i < counts.length; i++) {
            float exact = counts[i] * 100f / total;
            percentages[i] = (int) exact;
            remainders[i] = exact - percentages[i];
            assigned += percentages[i];
        }
        while (assigned < 100) {
            int next = 0;
            for (int i = 1; i < remainders.length; i++) {
                if (remainders[i] > remainders[next]) next = i;
            }
            percentages[next]++;
            remainders[next] = -1;
            assigned++;
        }
        return percentages;
    }

    private void updateFinancialSnapshot() {
        if (currentFarm == null) return;

        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.DAY_OF_MONTH, 1);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        long startOfMonth = calendar.getTimeInMillis();

        // Also get start of year for comparison
        Calendar yearCalendar = Calendar.getInstance();
        yearCalendar.set(Calendar.DAY_OF_YEAR, 1);
        yearCalendar.set(Calendar.HOUR_OF_DAY, 0);
        yearCalendar.set(Calendar.MINUTE, 0);
        yearCalendar.set(Calendar.SECOND, 0);
        long startOfYear = yearCalendar.getTimeInMillis();

        new Thread(() -> {
            double monthlyRevenue = 0;
            double monthlyExpenses = 0;
            double yearlyRevenue = 0;
            double yearlyExpenses = 0;
            double allTimeRevenue = 0;
            double allTimeExpenses = 0;

            // Calculate revenues
            List<RevenueEntity> revenues = database.revenueDao().getRevenuesByFarmId(currentFarm.getId());
            for (RevenueEntity revenue : revenues) {
                allTimeRevenue += revenue.getTotalAmount();

                long revenueDate = revenue.getCreatedAt();
                if (revenueDate >= startOfYear) {
                    yearlyRevenue += revenue.getTotalAmount();
                }
                if (revenueDate >= startOfMonth) {
                    monthlyRevenue += revenue.getTotalAmount();
                }
            }

            // Calculate expenses
            List<ExpenseEntity> expenses = database.expenseDao().getExpensesByFarmId(currentFarm.getId());
            for (ExpenseEntity expense : expenses) {
                long expenseDate = expense.getDate();
                allTimeExpenses += expense.getAmount();

                if (expenseDate >= startOfYear) {
                    yearlyExpenses += expense.getAmount();
                }
                if (expenseDate >= startOfMonth) {
                    monthlyExpenses += expense.getAmount();
                }
            }

            // Calculate trends (compare this month to previous month)
            double monthlyProfit = monthlyRevenue - monthlyExpenses;
            double yearlyProfit = yearlyRevenue - yearlyExpenses;
            double allTimeProfit = allTimeRevenue - allTimeExpenses;

            double revenueTrendPercent = calculateRevenueTrend();
            double expenseTrendPercent = calculateExpenseTrend();

            // Make them effectively final by creating local copies
            final double finalMonthlyRevenue = monthlyRevenue;
            final double finalMonthlyExpenses = monthlyExpenses;
            final double finalYearlyRevenue = yearlyRevenue;
            final double finalYearlyExpenses = yearlyExpenses;
            final double finalYearlyProfit = yearlyProfit;
            final double finalNetProfit = allTimeProfit;

            runOnUiThread(() -> {
                // Update the financial snapshot with YEARLY data (not monthly)
                monthlyRevenueText.setText(formatCurrency(finalYearlyRevenue));
                monthlyExpensesText.setText(formatCurrency(finalYearlyExpenses));
                netProfitText.setText(formatCurrency(finalYearlyProfit));
                netProfitText.setTextColor(finalYearlyProfit >= 0 ?
                        getColor(R.color.primary) : getColor(android.R.color.holo_red_dark));

                revenueTrend.setText(formatTrend(revenueTrendPercent));
                revenueTrend.setTextColor(revenueTrendPercent >= 0 ?
                        getColor(android.R.color.holo_green_dark) : getColor(android.R.color.holo_red_dark));

                expenseTrend.setText(formatTrend(expenseTrendPercent));
                expenseTrend.setTextColor(expenseTrendPercent <= 0 ?
                        getColor(android.R.color.holo_green_dark) : getColor(android.R.color.holo_red_dark));
            });
        }).start();
    }
    private double calculateRevenueTrend() {
        Calendar calendar = Calendar.getInstance();

        // Start of current year
        calendar.set(Calendar.DAY_OF_YEAR, 1);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        long thisYearStart = calendar.getTimeInMillis();

        // Start of last year
        calendar.add(Calendar.YEAR, -1);
        long lastYearStart = calendar.getTimeInMillis();

        double lastYearRevenue = 0;
        double thisYearRevenue = 0;

        List<RevenueEntity> revenues =
                database.revenueDao().getRevenuesByFarmId(currentFarm.getId());

        for (RevenueEntity revenue : revenues) {
            long revenueDate = revenue.getCreatedAt();

            if (revenueDate >= lastYearStart && revenueDate < thisYearStart) {
                lastYearRevenue += revenue.getTotalAmount();
            } else if (revenueDate >= thisYearStart) {
                thisYearRevenue += revenue.getTotalAmount();
            }
        }

        if (lastYearRevenue > 0) {
            return ((thisYearRevenue - lastYearRevenue) / lastYearRevenue) * 100;
        } else {
            return thisYearRevenue > 0 ? 100 : 0;
        }
    }

    private double calculateExpenseTrend() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.DAY_OF_MONTH, 1);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        long startOfMonth = calendar.getTimeInMillis();

        calendar.add(Calendar.MONTH, -1);
        long startOfLastMonth = calendar.getTimeInMillis();

        double currentMonthExpenses = 0;
        double lastMonthExpenses = 0;

        List<ExpenseEntity> expenses = database.expenseDao().getExpensesByFarmId(currentFarm.getId());
        for (ExpenseEntity expense : expenses) {
            if (expense.getDate() >= startOfMonth) {
                currentMonthExpenses += expense.getAmount();
            } else if (expense.getDate() >= startOfLastMonth) {
                lastMonthExpenses += expense.getAmount();
            }
        }

        if (lastMonthExpenses == 0) return 0;
        return ((currentMonthExpenses - lastMonthExpenses) / lastMonthExpenses) * 100;
    }

    private void loadRecentActivity() {
        if (currentFarm == null || recentActivityContainer == null) return;

        new Thread(() -> {
            long oneWeekAgo = System.currentTimeMillis() - (7 * 24 * 60 * 60 * 1000);
            List<TaskEntity> recentTasks = database.taskDao().getTasksByFarmId(currentFarm.getId());
            List<ExpenseEntity> recentExpenses = database.expenseDao().getExpensesByFarmId(currentFarm.getId());
            List<RevenueEntity> recentRevenues = database.revenueDao().getRevenuesByFarmId(currentFarm.getId());

            runOnUiThread(() -> {
                recentActivityContainer.removeAllViews();

                int count = 0;

                // Add tasks
                for (TaskEntity task : recentTasks) {
                    if (count >= 3) break;
                    if (task.getUpdatedAt() >= oneWeekAgo) {
                        String blockName = getBlockName(task.getBlockId());
                        String subtitle = blockName != null ? "Block " + blockName : task.getBlockDisplay();

                        addActivityItem(
                                task.getTitle(),
                                subtitle,
                                formatTimeAgo(task.getUpdatedAt()),
                                getTaskIcon(task.getType()),
                                task.getStatus() == TaskEntity.TaskStatus.COMPLETED
                        );
                        count++;
                    }
                }

                // Add expenses
                for (ExpenseEntity expense : recentExpenses) {
                    if (count >= 3) break;
                    if (expense.getUpdatedAt() >= oneWeekAgo) {
                        String blockName = getBlockName(expense.getBlockId());
                        String subtitle = blockName != null ? "Block " + blockName : "Farm-Wide";

                        addActivityItem(
                                expense.getCategory().getDisplayName(),
                                subtitle + " • " + formatCurrency(expense.getAmount()),
                                formatTimeAgo(expense.getDate()),
                                getExpenseIcon(expense.getCategory()),
                                false
                        );
                        count++;
                    }
                }

                // Add revenues
                for (RevenueEntity revenue : recentRevenues) {
                    if (count >= 3) break;
                    if (revenue.getUpdatedAt() >= oneWeekAgo) {
                        String subtitle = (revenue.getBatchNumber() != null && !revenue.getBatchNumber().isEmpty())
                                ? "Batch " + revenue.getBatchNumber()
                                : "Batch sale";

                        addActivityItem(
                                revenue.getQuality() != null
                                        ? revenue.getQuality().getDisplayName() + " Grade"
                                        : "Sale",
                                subtitle + " • " + formatCurrency(revenue.getTotalAmount()),
                                formatTimeAgo(revenue.getCreatedAt()),
                                getRevenueIcon(revenue.getQuality()),
                                true
                        );
                        count++;
                    }
                }

                if (count == 0) {
                    addActivityItem(
                            "No Recent Activity",
                            "Add blocks, tasks, or expenses to see activity here",
                            "",
                            R.drawable.ic_note,
                            false
                    );
                }
            });
        }).start();
    }

    private String getBlockName(Long blockId) {
        if (blockId == null || allBlocks == null) return null;
        for (BlockEntity block : allBlocks) {
            if (block.getId() == blockId) {
                return block.getBlockName();
            }
        }
        return null;
    }

    private void addActivityItem(String title, String subtitle, String time, int iconRes, boolean showStatus) {
        View itemView = getLayoutInflater().inflate(R.layout.item_recent_activity, recentActivityContainer, false);

        ImageView iconView = itemView.findViewById(R.id.activityIcon);
        TextView titleView = itemView.findViewById(R.id.activityTitle);
        TextView subtitleView = itemView.findViewById(R.id.activitySubtitle);
        TextView timeView = itemView.findViewById(R.id.activityTime);
        ImageView statusView = itemView.findViewById(R.id.activityStatus);

        iconView.setImageResource(iconRes);
        iconView.setColorFilter(getColor(R.color.primary));
        titleView.setText(title);
        subtitleView.setText(subtitle);
        timeView.setText(time);

        if (showStatus) {
            statusView.setVisibility(View.VISIBLE);
            statusView.setColorFilter(getColor(R.color.primary));
        } else {
            statusView.setVisibility(View.GONE);
        }

        recentActivityContainer.addView(itemView);
    }

    private String getNextAvailableBlockName() {
        if (allBlocks == null) return "A1";

        char[] rows = {'A', 'B', 'C', 'D', 'E'};
        int columns = 7;

        java.util.HashSet<String> existingNames = new java.util.HashSet<>();
        for (BlockEntity block : allBlocks) {
            existingNames.add(block.getBlockName());
        }

        for (char row : rows) {
            for (int col = 1; col <= columns; col++) {
                String blockName = row + String.valueOf(col);
                if (!existingNames.contains(blockName)) {
                    return blockName;
                }
            }
        }
        return "FULL";
    }


    // ========================================
    // SYNC MANAGEMENT
    // ========================================

    private void setupSyncManager() {
        syncManager = SyncManager.getInstance(this);
    }

    private void setupSyncListener() {
        if (isSyncInitialized) {
            Log.d(TAG, "Sync already initialized, skipping");
            return;
        }

        if (currentFarm == null || syncManager == null) {
            Log.d(TAG, "Cannot setup sync listener - farm or manager null");
            return;
        }

        Log.d(TAG, "Initializing SyncManager for farm: " + currentFarm.getId());

        syncManager.init(this, currentFarm.getId(), new SyncManager.SyncListener() {
            @Override
            public void onSyncStarted() {
                runOnUiThread(() -> {
                    if (toolbarSyncStatus != null) {
                        toolbarSyncStatus.setText("Syncing...");
                        toolbarSyncStatus.setVisibility(View.VISIBLE);
                    }
                    if (syncStatusDot != null) {
                        syncStatusDot.setVisibility(View.VISIBLE);
                    }
                    if (btnToolbarSync != null) {
                        animateSyncButton(btnToolbarSync, true);
                    }
                });
            }

            @Override
            public void onSyncCompleted(int syncedItems) {
                runOnUiThread(() -> {
                    if (toolbarSyncStatus != null) {
                        toolbarSyncStatus.setText("Synced");
                        toolbarSyncStatus.setVisibility(View.VISIBLE);
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            if (toolbarSyncStatus != null) {
                                toolbarSyncStatus.setVisibility(View.GONE);
                            }
                        }, 2000);
                    }
                    if (syncStatusDot != null) {
                        syncStatusDot.setVisibility(View.GONE);
                    }
                    if (btnToolbarSync != null) {
                        animateSyncButton(btnToolbarSync, false);
                    }
                    if (syncedItems > 0) {
                        Toast.makeText(MainActivity.this,
                                "Synced " + syncedItems + " item" + (syncedItems > 1 ? "s" : ""),
                                Toast.LENGTH_SHORT).show();
                    }
                    loadFarmData();
                });
            }

            @Override
            public void onSyncFailed(String error) {
                runOnUiThread(() -> {
                    if (toolbarSyncStatus != null) {
                        toolbarSyncStatus.setText("Sync failed");
                        toolbarSyncStatus.setVisibility(View.VISIBLE);
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            if (toolbarSyncStatus != null) {
                                toolbarSyncStatus.setVisibility(View.GONE);
                            }
                        }, 3000);
                    }
                    if (syncStatusDot != null) {
                        syncStatusDot.setVisibility(View.GONE);
                    }
                    if (btnToolbarSync != null) {
                        animateSyncButton(btnToolbarSync, false);
                    }
                    showExpenseReceiptFailureToasts(error);
                });
            }

            @Override
            public void onOfflineMode() {
                runOnUiThread(() -> showOfflineBanner());
            }

            @Override
            public void onOnlineMode() {
                runOnUiThread(() -> hideOfflineBanner());
            }
        });

        isSyncInitialized = true;
    }

    private void showExpenseReceiptFailureToasts(String error) {
        new Thread(() -> {
            com.afrinuts.farmos.data.local.database.AppDatabase db =
                    com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(MainActivity.this);
            java.util.List<com.afrinuts.farmos.data.local.entity.SyncEntity> pending = db.syncDao().getPendingSyncItems();
            java.util.List<String[]> receiptFailures = new java.util.ArrayList<>();
            java.util.List<String[]> paymentFailures = new java.util.ArrayList<>();
            for (com.afrinuts.farmos.data.local.entity.SyncEntity item : pending) {
                if ("expense_payment".equals(item.getEntityType()) && item.getErrorMessage() != null) {
                    try {
                        long farm=Long.parseLong(item.getFarmId());
                        com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity payment=db.expensePaymentDao().get(farm,item.getEntityStringId());
                        com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity parent=payment==null?null:db.expenseRecordDao().get(farm,payment.expenseId);
                        if(parent!=null){com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity category=db.expenseCategoryDao().get(farm,parent.categoryKey);paymentFailures.add(new String[]{parent.id,com.afrinuts.farmos.ui.finance.ExpensePolicy.label(parent.categoryKey,category)});}
                    } catch(Exception ignored) { }
                    continue;
                }
                if (!"expense_record".equals(item.getEntityType()) || item.getErrorMessage() == null
                        || !com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.isReceiptFailure(item.getErrorMessage())) continue;
                try {
                    long farm = Long.parseLong(item.getFarmId());
                    com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity expense =
                            db.expenseRecordDao().get(farm, item.getEntityStringId());
                    if (expense == null) continue;
                    com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity category =
                            db.expenseCategoryDao().get(farm, expense.categoryKey);
                    String name = com.afrinuts.farmos.ui.finance.ExpensePolicy.label(expense.categoryKey,category);
                    receiptFailures.add(new String[]{expense.id, name, item.getErrorMessage()});
                } catch (Exception ignored) { }
            }
            runOnUiThread(() -> {
                if (!receiptFailures.isEmpty()) {
                    for (String[] failed : receiptFailures) {
                        if (com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.shouldShowFailureToast(MainActivity.this,failed[0],failed[2])) {
                            Toast.makeText(MainActivity.this, com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.userMessage(failed[2], failed[1]), Toast.LENGTH_LONG).show();
                        }
                    }
                } else if (!paymentFailures.isEmpty()) {
                    String[] failed=paymentFailures.get(0);
                    android.content.SharedPreferences prefs=getSharedPreferences("expense_payment_failure_toasts",MODE_PRIVATE);
                    long now=System.currentTimeMillis(),last=prefs.getLong(failed[0],0);
                    if(last==0||now-last>30000){prefs.edit().putLong(failed[0],now).apply();Toast.makeText(MainActivity.this,failed[1]+" payment could not sync yet — open the expense to retry",Toast.LENGTH_LONG).show();}
                } else if (error != null && com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.isReceiptFailure(error)) {
                    Toast.makeText(MainActivity.this, com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.userMessage(error, "This expense"), Toast.LENGTH_LONG).show();
                } else if (error != null && error.contains("expense_attachments/")) {
                    Toast.makeText(MainActivity.this, "A saved expense receipt could not upload yet. Retry it from the expense detail.", Toast.LENGTH_LONG).show();
                } else if (error != null && error.startsWith("PERMISSION_DENIED")) {
                    Toast.makeText(MainActivity.this, "A saved change could not sync yet. It will retry after access is restored.", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(MainActivity.this, "Sync could not finish. Check your connection and try again.", Toast.LENGTH_SHORT).show();
                }
            });
        }, "sync-failure-message").start();
    }

    private void animateSyncButton(ImageButton button, boolean start) {
        if (button == null) return;

        if (start) {
            button.animate().cancel();
            button.animate()
                    .rotationBy(360)
                    .setDuration(1000)
                    .withEndAction(() -> {
                        button.setRotation(0);
                        if (syncManager != null && syncManager.isSyncing()) {
                            animateSyncButton(button, true);
                        }
                    })
                    .start();
        } else {
            button.animate().cancel();
            button.setRotation(0);
        }
    }

    private void showOfflineBanner() {
        if (offlineBanner != null) {
            offlineBanner.setVisibility(View.VISIBLE);
        }
    }

    private void hideOfflineBanner() {
        if (offlineBanner != null) {
            offlineBanner.setVisibility(View.GONE);
        }
    }

    // ========================================
    // USER SYNC FROM FIRESTORE
    // ========================================

    private void loadUsersFromFirestore() {
        if (currentFarm == null) return;

        // Check if activity is finishing or executor is shutdown
        if (isFinishing() || isDestroyed() || databaseExecutor == null || databaseExecutor.isShutdown()) {
            Log.d(TAG, "Activity is finishing or executor shutdown, skipping user sync");
            return;
        }

        Log.d(TAG, "Loading users from Firestore for farm: " + currentFarm.getId());

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        String farmId = String.valueOf(currentFarm.getId());

        db.collection("users")
                .whereEqualTo("farmId", farmId)
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    // Check again before processing
                    if (isFinishing() || isDestroyed() || databaseExecutor == null || databaseExecutor.isShutdown()) {
                        Log.d(TAG, "Activity destroyed during Firestore callback, skipping");
                        return;
                    }

                    List<UserEntity> firestoreUsers = new ArrayList<>();

                    for (DocumentSnapshot doc : queryDocumentSnapshots) {
                        UserEntity user = documentToUser(doc);
                        if (user != null) {
                            firestoreUsers.add(user);
                        }
                    }

                    Log.d(TAG, "Found " + firestoreUsers.size() + " users in Firestore");

                    // Check again before submitting to executor
                    if (isFinishing() || isDestroyed() || databaseExecutor == null || databaseExecutor.isShutdown()) {
                        Log.d(TAG, "Activity destroyed before executor submission, skipping");
                        return;
                    }

                    // Move database operations to background thread
                    databaseExecutor.execute(() -> {
                        // Check again inside the background thread
                        if (isFinishing() || isDestroyed()) {
                            Log.d(TAG, "Activity destroyed during background execution, skipping");
                            return;
                        }

                        for (UserEntity user : firestoreUsers) {
                            try {
                                UserEntity existing = database.userDao().getUserByEmail(user.getEmail());

                                if (existing == null) {
                                    long id = database.userDao().insert(user);
                                    user.setLocalId(id);
                                    Log.d(TAG, "✅ Inserted new user: " + user.getEmail());
                                } else {
                                    user.setLocalId(existing.getLocalId());
                                    database.userDao().update(user);
                                    Log.d(TAG, "✅ Updated existing user: " + user.getEmail());
                                }
                            } catch (Exception e) {
                                Log.e(TAG, "Error processing user: " + user.getEmail(), e);
                            }
                        }

                        // Update UI if activity is still alive
                        if (!isFinishing() && !isDestroyed()) {
                            runOnUiThread(() -> {
                                Log.d(TAG, "✅ User sync completed from Firestore");
                            });
                        }

                    });
                })
                .addOnFailureListener(e -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Log.e(TAG, "❌ Failed to load users from Firestore", e);
                    }
                });
    }

    // ========================================
    // DOCUMENT CONVERTERS
    // ========================================

    private BlockEntity documentToBlock(DocumentSnapshot doc) {
        try {
            long id = doc.getLong("id");
            String farmIdStr = doc.getString("farmId");
            long farmId = farmIdStr != null ? Long.parseLong(farmIdStr) : 1L;
            String blockName = doc.getString("blockName");
            double hectareSize = doc.getDouble("hectareSize");
            String status = doc.getString("status");
            Long clearedDate = doc.getLong("clearedDate");
            Long plowedDate = doc.getLong("plowedDate");
            Long plantedDate = doc.getLong("plantedDate");
            double survivalRate = doc.getDouble("survivalRate");
            long replacementCount = doc.getLong("replacementCount");
            String notes = doc.getString("notes");

            BlockEntity block = new BlockEntity(farmId, blockName, hectareSize, notes);
            block.setId(id);
            block.setStatus(BlockEntity.BlockStatus.valueOf(status));
            block.setClearedDate(clearedDate);
            block.setPlowedDate(plowedDate);
            block.setPlantedDate(plantedDate);
            block.setSurvivalRate(survivalRate);
            block.setReplacementCount((int) replacementCount);
            return block;
        } catch (Exception e) {
            Log.e(TAG, "Error converting document to block", e);
            return null;
        }
    }

    private ExpenseEntity documentToExpense(DocumentSnapshot doc) {
        try {
            long id = doc.getLong("id");
            String farmIdStr = doc.getString("farmId");
            long farmId = farmIdStr != null ? Long.parseLong(farmIdStr) : 1L;
            Long blockId = doc.contains("blockId") ? doc.getLong("blockId") : null;
            String category = doc.getString("category");
            double amount = doc.getDouble("amount");
            long date = doc.getLong("date");
            String description = doc.getString("description");
            return new ExpenseEntity(farmId, blockId,
                    ExpenseEntity.ExpenseCategory.valueOf(category), amount, date, description);
        } catch (Exception e) {
            Log.e(TAG, "Error converting document to expense", e);
            return null;
        }
    }

    private RevenueEntity documentToRevenue(DocumentSnapshot doc) {
        try {
            long id = doc.getLong("id");
            String farmIdStr = doc.getString("farmId");
            long farmId = farmIdStr != null ? Long.parseLong(farmIdStr) : 1L;

            Long batchId = doc.contains("batchId") ? doc.getLong("batchId") : null;
            Long supplierId = doc.contains("supplierId") ? doc.getLong("supplierId") : null;

            // 40→41: `harvestDate` was the user-picked sale date. Prefer it when
            // present (v40 Firestore docs still carry it); fall back to createdAt
            // for any doc already migrated or newly written.
            Long harvestDateObj = doc.getLong("harvestDate");
            Long createdAtObj = doc.getLong("createdAt");
            long saleDate = harvestDateObj != null
                    ? harvestDateObj
                    : (createdAtObj != null ? createdAtObj : System.currentTimeMillis());

            double quantityKg = doc.getDouble("quantityKg") != null ? doc.getDouble("quantityKg") : 0;
            double pricePerKg = doc.getDouble("pricePerKg") != null ? doc.getDouble("pricePerKg") : 0;
            String buyer = doc.getString("buyer");
            String quality = doc.getString("quality");
            String notes = doc.getString("notes");

            RevenueEntity.QualityGrade grade;
            try {
                grade = RevenueEntity.QualityGrade.valueOf(quality);
            } catch (IllegalArgumentException | NullPointerException e) {
                grade = RevenueEntity.QualityGrade.STANDARD;
            }

            RevenueEntity revenue = new RevenueEntity(
                    farmId, batchId, supplierId, saleDate,
                    quantityKg, pricePerKg, buyer, grade, notes);
            revenue.setId(id);

            // Preserve denormalized fields if the doc carries them
            if (doc.contains("batchNumber")) revenue.setBatchNumber(doc.getString("batchNumber"));
            if (doc.contains("supplierName")) revenue.setSupplierName(doc.getString("supplierName"));

            return revenue;
        } catch (Exception e) {
            Log.e(TAG, "Error converting document to revenue", e);
            return null;
        }
    }

    private TaskEntity documentToTask(DocumentSnapshot doc) {
        try {
            long id = doc.getLong("id");
            String farmIdStr = doc.getString("farmId");
            long farmId = farmIdStr != null ? Long.parseLong(farmIdStr) : 1L;
            Long blockId = doc.contains("blockId") ? doc.getLong("blockId") : null;
            String title = doc.getString("title");
            String description = doc.getString("description");
            String status = doc.getString("status");
            String type = doc.getString("type");
            long dueDate = doc.getLong("dueDate");
            Long completedDate = doc.contains("completedDate") ? doc.getLong("completedDate") : null;
            return new TaskEntity(farmId, blockId, title, description,
                    TaskEntity.TaskType.fromStoredName(type, "MainActivity"), TaskEntity.TaskStatus.valueOf(status), dueDate);
        } catch (Exception e) {
            Log.e(TAG, "Error converting document to task", e);
            return null;
        }
    }

    // ========================================
    // UTILITY
    // ========================================

    private void showLogoutDialog() {
        com.afrinuts.farmos.ui.LogoutConfirmationDialog.show(this, () -> {
                    // Clear everything before logout
                    sessionManager.logout();

                    // Also sign out from Firebase
                    com.afrinuts.farmos.data.notifications.WarehousePushTokens.signOut();

                    // Clear any pending sync
                    if (syncManager != null) {
                        syncManager.shutdown();
                    }

                    redirectToLogin();
                });
    }

    private int getTaskIcon(TaskEntity.TaskType type) {
        switch (type) {
            case CLEARING: return R.drawable.ic_tractor;
            case PLOWING: return R.drawable.ic_grain;
            case PLANTING: return R.drawable.ic_grass;
            case REPLACEMENT: return R.drawable.ic_sync;
            case FERTILIZING: return R.drawable.ic_fertilizer;
            case PRUNING: return R.drawable.ic_cut;
            case WEEDING: return R.drawable.ic_grass;
            case HARVEST: return R.drawable.ic_download;
            case IRRIGATION: return R.drawable.ic_water_drop;
            case LOADING: return R.drawable.ic_download;
            case UNLOADING: return R.drawable.ic_upload;
            case CLEANING:
            case CONTRACTOR_WORK: return R.drawable.ic_construction;
            case MAINTENANCE: return R.drawable.ic_construction;
            default: return R.drawable.ic_note;
        }
    }

    private int getExpenseIcon(ExpenseEntity.ExpenseCategory category) {
        switch (category) {
            case LAND_CLEARING: return R.drawable.ic_construction;
            case PLOWING: return R.drawable.ic_grain;
            case SEEDLINGS: return R.drawable.ic_grass;
            case LABOR: return R.drawable.ic_people;
            case SECURITY: return R.drawable.ic_security;
            case FENCING: return R.drawable.ic_fence;
            case FERTILIZER: return R.drawable.ic_fertilizer;
            case IRRIGATION: return R.drawable.ic_water_drop;
            case EQUIPMENT: return R.drawable.ic_construction;
            case MAINTENANCE: return R.drawable.ic_construction;
            default: return R.drawable.ic_money_off;
        }
    }

    private int getRevenueIcon(RevenueEntity.QualityGrade grade) {
        switch (grade) {
            case PREMIUM: return R.drawable.ic_star;
            case STANDARD: return R.drawable.ic_check_circle;
            case PROCESSING: return R.drawable.ic_factory;
            default: return R.drawable.ic_download;
        }
    }

    private String formatCurrency(double amount) {
        if (amount >= 1_000_000) {
            return String.format(Locale.getDefault(), "%.1fM XOF", amount / 1_000_000);
        } else if (amount >= 1_000) {
            return String.format(Locale.getDefault(), "%.0fK XOF", amount / 1_000);
        }
        return String.format(Locale.getDefault(), "%.0f XOF", amount);
    }

    private String formatTrend(double percent) {
        return String.format(Locale.getDefault(), "%+.1f%%", percent);
    }

    private String formatTimeAgo(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;

        if (diff < 60 * 1000) {
            return "Just now";
        } else if (diff < 60 * 60 * 1000) {
            long minutes = diff / (60 * 1000);
            return minutes + " min ago";
        } else if (diff < 24 * 60 * 60 * 1000) {
            long hours = diff / (60 * 60 * 1000);
            return hours + " hour" + (hours > 1 ? "s" : "") + " ago";
        } else if (diff < 7 * 24 * 60 * 60 * 1000) {
            long days = diff / (24 * 60 * 60 * 1000);
            return days + " day" + (days > 1 ? "s" : "") + " ago";
        } else {
            SimpleDateFormat sdf = new SimpleDateFormat("MMM dd", Locale.getDefault());
            return sdf.format(new Date(timestamp));
        }
    }
}
