package com.afrinuts.farmos.ui.notifications;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.animation.ValueAnimator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ImageButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.AuditEntity;
import com.afrinuts.farmos.data.local.entity.CertificationEntity;
import com.afrinuts.farmos.data.local.entity.DocumentEntity;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.data.local.entity.InspectionEntity;
import com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.ui.BaseActivity;
import com.afrinuts.farmos.ui.farm.FarmHubActivity;
import com.afrinuts.farmos.ui.compliance.AuditDetailActivity;
import com.afrinuts.farmos.ui.compliance.CertificationDetailActivity;
import com.afrinuts.farmos.ui.compliance.ComplianceHubActivity;
import com.afrinuts.farmos.ui.compliance.DocumentDetailActivity;
import com.afrinuts.farmos.ui.compliance.DueAlertRules;
import com.afrinuts.farmos.ui.compliance.DueExpiringAdapter;
import com.afrinuts.farmos.ui.compliance.InspectionDetailActivity;
import com.afrinuts.farmos.ui.integrity.IntegrityFindingDetailActivity;
import com.afrinuts.farmos.ui.sync.SyncCenterActivity;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NotificationsActivity extends BaseActivity {
    private static final int INK = 0xFF1C1B1A;
    private static final int MUTED = 0xFF59544C;
    private static final int GREEN = 0xFF0E6B3C;
    private static final int RED = 0xFFB3402A;
    private static final String PREFS = "notifications_inbox_v1";
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Alert> visibleAlerts = new ArrayList<>();
    private LinearLayout warehouseRows;
    private TextView warehouseHeader;
    private com.google.firebase.firestore.ListenerRegistration warehouseListener;
    private final List<com.google.firebase.firestore.DocumentSnapshot> warehouseItems=new ArrayList<>();
    private String warehouseFarm;
    private LinearLayout dueRows;
    private LinearLayout syncRows;
    private LinearLayout assignedRows;
    private LinearLayout leaveRows;
    private TextView leaveHeader;
    private TextView assignedHeader;
    private TextView dueHeader;
    private TextView syncHeader;
    private TextView emptyView;
    private TextView markAllRead;
    private List<DueExpiringAdapter.Row> dueItems = new ArrayList<>();
    private List<Alert> syncAlerts = new ArrayList<>();
    private List<Alert> assignedFindingAlerts = new ArrayList<>();
    private List<LeaveNotifications.LeaveNotification> leaveNotifications = new ArrayList<>();
    private AppDatabase database;
    private boolean fieldOfficer,warehouseOnly;
    private final Runnable warehouseChanged=()->refreshWarehouseItems();
    private void refreshWarehouseItems(){
        if(isFinishing()||isDestroyed())return;
        warehouseItems.clear();
        warehouseItems.addAll(com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents());
        if(!warehouseItems.isEmpty()){
            com.google.firebase.firestore.DocumentReference ref=warehouseItems.get(0).getReference();
            if(ref.getParent().getParent()!=null)warehouseFarm=ref.getParent().getParent().getId();
        }
        render();
    }
    private boolean warehouseOnlyRole(){
        String role=String.valueOf(sessionManager.getUserRole());
        return "FORKLIFT_OPERATOR".equals(role)||"OPERATOR".equals(role)||"QC_OFFICER".equals(role);
    }
    @Override protected void onStart(){
        super.onStart();
        com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.observeTasks(warehouseChanged);
        if(dueRows!=null)refreshWarehouseItems();
    }
    @Override protected void onStop(){
        com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.stopObservingTasks(warehouseChanged);
        super.onStop();
    }

    @Override protected boolean checkRoleAccess() { return true; }

    @Override protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!sessionManager.isLoggedIn()) return;
        setContentView(R.layout.activity_notifications);
        database = AppDatabase.getInstance(getApplicationContext());
        dueRows = findViewById(R.id.dueRows);
        syncRows = findViewById(R.id.syncRows);
        dueHeader = findViewById(R.id.dueHeader);
        syncHeader = findViewById(R.id.syncHeader);
        LinearLayout notificationContent = (LinearLayout) dueRows.getParent();
        warehouseHeader=text("WAREHOUSE TASKS",13,GREEN,true);
        warehouseHeader.setLetterSpacing(0.12f);
        warehouseRows=new LinearLayout(this);warehouseRows.setOrientation(LinearLayout.VERTICAL);
        notificationContent.addView(warehouseHeader,0);
        notificationContent.addView(warehouseRows,1);
        warehouseHeader.setVisibility(View.GONE);
        // The runtime publishes only tasks present in the shared Warehouse projection.
        leaveHeader = text("LEAVE", 13, GREEN, true);
        leaveHeader.setLetterSpacing(0.12f);
        leaveRows = new LinearLayout(this);
        leaveRows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams leaveRowsParams = new LinearLayout.LayoutParams(-1, -2);
        leaveRowsParams.topMargin = dp(8);
        leaveRowsParams.bottomMargin = dp(20);
        notificationContent.addView(leaveHeader, 0);
        notificationContent.addView(leaveRows, 1, leaveRowsParams);
        assignedHeader = text("ASSIGNED TO YOU", 13, GREEN, true);
        assignedHeader.setLetterSpacing(0.12f);
        assignedRows = new LinearLayout(this);
        assignedRows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams assignedRowsParams = new LinearLayout.LayoutParams(-1, -2);
        assignedRowsParams.topMargin = dp(8);
        assignedRowsParams.bottomMargin = dp(20);
        notificationContent.addView(assignedHeader, 2);
        notificationContent.addView(assignedRows, 3, assignedRowsParams);
        emptyView = findViewById(R.id.emptyNotifications);
        markAllRead = findViewById(R.id.markAllRead);
        ((ImageButton) findViewById(R.id.toolbarBack)).setOnClickListener(v -> finish());
        markAllRead.setOnClickListener(v -> markVisibleRead());
        fieldOfficer = sessionManager.isFieldOfficer();
        warehouseOnly=warehouseOnlyRole();
        if(!warehouseOnly)loadLeaveNotifications();
        if (fieldOfficer || warehouseOnly) { render(); return; }
        io.execute(() -> {
            FarmEntity farm = database.farmDao().getFirstFarm();
            if (farm == null) { runOnUiThread(this::render); return; }
            if (isFinishing()) return;
            runOnUiThread(() -> observeFarm(farm.getId()));
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (leaveRows != null && !warehouseOnly) loadLeaveNotifications();
    }

    private void watchWarehouseTasks() {
        if(!com.afrinuts.farmos.data.notifications.WarehousePushTokens.eligible(this))return;
        String uid=sessionManager.getUserUid();
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users").document(uid).get()
          .addOnSuccessListener(user->{
            if(isFinishing()||isDestroyed()||!user.exists()||user.get("farmId")==null)return;
            warehouseFarm=String.valueOf(user.get("farmId"));
            com.google.firebase.firestore.Query q=com.google.firebase.firestore.FirebaseFirestore.getInstance()
              .collection("farms").document(warehouseFarm).collection("warehouse_notification_events");
            if(sessionManager.isSupervisor())q=q.whereEqualTo("supervisorVisible",true);
            warehouseListener=q.addSnapshotListener((snap,error)->{
                if(snap==null||isFinishing()||isDestroyed())return;
                warehouseItems.clear();
                for(com.google.firebase.firestore.DocumentSnapshot doc:snap.getDocuments())
                    if("OPEN".equals(doc.getString("state")))warehouseItems.add(doc);
                render();
            });
          });
    }
    private View warehouseCard(com.google.firebase.firestore.DocumentSnapshot doc){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16),dp(14),dp(16),dp(14));card.setBackground(cardShape(0xFFE3F0E7));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);card.setLayoutParams(lp);
        java.util.Map<String,String> notice=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.from(doc,sessionManager.getUserUid(),warehouseFarm);
        if(com.afrinuts.farmos.data.notifications.StagingNotice.isStaging(notice)){
            card.addView(text("In staging · "+notice.get("lot"),16,INK,true));
            card.addView(text(com.afrinuts.farmos.data.notifications.StagingNotice.details(notice),14,MUTED,false));
            LinearLayout pills=new LinearLayout(this);
            for(String key:new String[]{"programme","grade"}){
                String label=notice.get(key);if(label==null||label.isEmpty())continue;
                TextView pill=text(label,12,0xFF0E6B3C,true);pill.setBackground(shape(0xFFD5E9DB));
                pill.setPadding(dp(10),dp(4),dp(10),dp(4));LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-2,-2);
                pp.rightMargin=dp(6);pp.topMargin=dp(8);pills.addView(pill,pp);
            }
            card.addView(pills);
            TextView action=text("View staging ›",14,0xFF0E6B3C,true);action.setPadding(0,dp(8),0,0);card.addView(action);
            card.setOnClickListener(v->com.afrinuts.farmos.data.notifications.StagingNotice.open(this,notice));
            return card;
        }
        card.addView(text(com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.type(notice)+" · "+notice.get("lot"),16,INK,true));
        card.addView(text(com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.part(notice)+" · "+
          com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.quantity(notice),14,MUTED,false));
        card.addView(text(com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeFrom(notice)+" → "+
          com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeTo(notice),14,INK,true));
        if(com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.blocked(notice))
          card.addView(text(notice.get("reason"),13,0xFFB3402A,false));
        LinearLayout pills=new LinearLayout(this);
        for(String key:new String[]{"programme","grade"}){
            String label=notice.get(key);if(label==null||label.isEmpty())continue;
            TextView pill=text(label,12,0xFF0E6B3C,true);pill.setBackground(shape(0xFFD5E9DB));
            pill.setPadding(dp(10),dp(4),dp(10),dp(4));LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-2,-2);
            pp.rightMargin=dp(6);pp.topMargin=dp(8);pills.addView(pill,pp);
        }
        card.addView(pills);
        TextView action=text("View task ›",14,0xFF0E6B3C,true);action.setPadding(0,dp(8),0,0);card.addView(action);
        card.setOnClickListener(v->{
            com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.markSeen(warehouseFarm,doc.getId());
            Intent i=new Intent(this,com.afrinuts.farmos.ui.plant.PlantHubActivity.class);
            i.putExtra("wh_uid",sessionManager.getUserUid()).putExtra("wh_farmId",warehouseFarm)
              .putExtra("wh_eventId",doc.getId()).putExtra("wh_batchId",String.valueOf(doc.get("batchId")))
              .putExtra("wh_taskType",String.valueOf(doc.get("type"))).putExtra("wh_partIndex",String.valueOf(doc.get("partIndex")))
              .putExtra("wh_blocked",String.valueOf(com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.blocked(notice)))
              .putExtra("wh_zone",doc.getString("zone"));
            startActivity(i);
        });return card;
    }

    private void loadLeaveNotifications() {
        LeaveNotifications.fetchOwn(this, notifications -> {
            if (isFinishing() || isDestroyed()) return;
            leaveNotifications = notifications == null ? new ArrayList<>() : notifications;
            render();
        });
    }

    private void observeFarm(long farmId) {
        LiveData<List<CertificationEntity>> certs = database.certificationDao().getCertificationsByFarmIdLiveData(farmId);
        LiveData<List<DocumentEntity>> docs = database.documentDao().getDocumentsByFarmIdLiveData(farmId);
        LiveData<List<AuditEntity>> audits = database.auditDao().getAuditsByFarmIdLiveData(farmId);
        LiveData<List<InspectionEntity>> inspections = database.inspectionDao().getInspectionsByFarmIdLiveData(farmId);
        certs.observe(this, rows -> { latestCertifications = rows == null ? new ArrayList<>() : rows; rebuildDue(); });
        docs.observe(this, rows -> { latestDocs = rows; rebuildDue(); });
        audits.observe(this, rows -> { latestAudits = rows; rebuildDue(); });
        inspections.observe(this, rows -> { latestInspections = rows; rebuildDue(); });
        database.integrityFindingDao().listByFarm(farmId).observe(this, rows -> {
            List<Alert> latest = new ArrayList<>();
            String currentUid = sessionManager.getUserUid();
            if (rows != null && currentUid != null) {
                for (IntegrityFindingEntity finding : rows) {
                    if (!currentUid.equals(finding.getOwnerId())) continue;
                    if (!"OPEN".equals(finding.getStatus()) && !"UNDER_REVIEW".equals(finding.getStatus())) continue;
                    latest.add(Alert.forIntegrity(finding));
                }
            }
            assignedFindingAlerts = latest;
            render();
        });
        database.syncDao().getPendingSyncItemsLiveData().observe(this, rows -> {
            List<SyncEntity> failed = new ArrayList<>();
            if (rows != null) for (SyncEntity row : rows) if (row.getStatus() == SyncEntity.SyncStatus.FAILED) failed.add(row);
            io.execute(() -> {
                List<Alert> latest = new ArrayList<>();
                Set<String> keys = new HashSet<>();
                Map<String, List<SyncEntity>> failedGroups = new LinkedHashMap<>();
                for (SyncEntity row : failed) {
                    String cause = NotificationBell.shortError(row.getErrorMessage());
                    String groupKey = NotificationBell.groupIdentity(row.getEntityType(), cause);
                    failedGroups.computeIfAbsent(groupKey, ignored -> new ArrayList<>()).add(row);
                }
                for (List<SyncEntity> group : failedGroups.values()) {
                    SyncEntity first = group.get(0);
                    Alert alert;
                    if (group.size() == 1) {
                        alert = Alert.forSync(first, SyncCenterActivity.resolveLabel(database, first));
                    } else {
                        String cause = NotificationBell.shortError(first.getErrorMessage());
                        int maxAttempt = 0;
                        for (SyncEntity row : group) maxAttempt = Math.max(maxAttempt, row.getAttemptCount());
                        String attention = maxAttempt >= 7 ? "Needs attention" : "Failed";
                        String type = first.getEntityType() == null ? "record" : first.getEntityType().trim().toLowerCase(Locale.ROOT);
                        type = type.replace('_', ' ');
                        String typeLabel = type.isEmpty() ? "Record" : type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1);
                        String title = group.size() + " " + typeLabel + " uploads failed";
                        String body = attention + " · Attempt " + maxAttempt + " · " + cause;
                        alert = Alert.forSyncGroup(first, title, body,
                                NotificationBell.syncGroupKey(first.getEntityType(), cause), group.size());
                    }
                    if (keys.add(alert.key)) latest.add(alert);
                }
                runOnUiThread(() -> { if (!isFinishing()) { syncAlerts = latest; render(); } });
            });
        });
    }

    private List<CertificationEntity> latestCertifications = new ArrayList<>();
    private List<DocumentEntity> latestDocs = new ArrayList<>();
    private List<AuditEntity> latestAudits = new ArrayList<>();
    private List<InspectionEntity> latestInspections = new ArrayList<>();

    private void rebuildDue() {
        dueItems = DueAlertRules.buildRows(latestCertifications, latestDocs, latestAudits, latestInspections, System.currentTimeMillis());
        render();
    }

    private void render() {
        if (dueRows == null) return;
        dueRows.removeAllViews();
        syncRows.removeAllViews();
        assignedRows.removeAllViews();
        leaveRows.removeAllViews();
        if(warehouseRows!=null){
            warehouseRows.removeAllViews();
            for(com.google.firebase.firestore.DocumentSnapshot doc:warehouseItems)warehouseRows.addView(warehouseCard(doc));
            warehouseRows.setVisibility(warehouseItems.isEmpty()?View.GONE:View.VISIBLE);
            warehouseHeader.setVisibility(warehouseItems.isEmpty()?View.GONE:View.VISIBLE);
        }
        for (LeaveNotifications.LeaveNotification notification : leaveNotifications) {
            leaveRows.addView(makeLeaveCard(notification));
        }
        visibleAlerts.clear();
        Set<String> renderedKeys = new HashSet<>();
        if (!fieldOfficer && !warehouseOnly) {
            for (Alert alert : assignedFindingAlerts) {
                if (!renderedKeys.add(alert.key)) continue;
                visibleAlerts.add(alert);
                assignedRows.addView(makeAlertCard(alert));
            }
            for (DueExpiringAdapter.Row row : dueItems) {
                if (row.alertKey == null || !renderedKeys.add(row.alertKey)) continue;
                Alert alert = Alert.forDue(row);
                visibleAlerts.add(alert);
                dueRows.addView(makeAlertCard(alert));
            }
            for (Alert alert : syncAlerts) {
                if (!renderedKeys.add(alert.key)) continue;
                visibleAlerts.add(alert);
                syncRows.addView(makeAlertCard(alert));
            }
        }
        boolean showAssigned = !assignedFindingAlerts.isEmpty() && !fieldOfficer && !warehouseOnly;
        assignedHeader.setVisibility(showAssigned ? View.VISIBLE : View.GONE);
        assignedRows.setVisibility(showAssigned ? View.VISIBLE : View.GONE);
        boolean showLeave = !leaveNotifications.isEmpty() && !warehouseOnly;
        leaveHeader.setVisibility(showLeave ? View.VISIBLE : View.GONE);
        leaveRows.setVisibility(showLeave ? View.VISIBLE : View.GONE);
        boolean showDue = !dueItems.isEmpty() && !fieldOfficer && !warehouseOnly;
        dueHeader.setVisibility(showDue ? View.VISIBLE : View.GONE);
        dueRows.setVisibility(showDue ? View.VISIBLE : View.GONE);
        boolean showSync = !syncAlerts.isEmpty() && !fieldOfficer && !warehouseOnly;
        syncHeader.setVisibility(showSync ? View.VISIBLE : View.GONE);
        syncRows.setVisibility(showSync ? View.VISIBLE : View.GONE);
        boolean hasNotifications = !visibleAlerts.isEmpty() || !leaveNotifications.isEmpty() || !warehouseItems.isEmpty();
        emptyView.setVisibility(hasNotifications ? View.GONE : View.VISIBLE);
        markAllRead.setVisibility(hasNotifications ? View.VISIBLE : View.GONE);
        boolean allRead = !visibleAlerts.isEmpty();
        android.content.SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        for (Alert alert : visibleAlerts) {
            if (!preferences.getBoolean(NotificationBell.readKey(alert.key), false)) {
                allRead = false;
                break;
            }
        }
        if (allRead) for (LeaveNotifications.LeaveNotification notification : leaveNotifications) {
            if (!notification.read) { allRead = false; break; }
        }
        markAllRead.setText(allRead ? "Mark all unread" : "Mark all read");
    }

    private View makeLeaveCard(LeaveNotifications.LeaveNotification notification) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(8);
        card.setLayoutParams(cardParams);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(20));
        background.setStroke(dp(1), 0xFFE9E1CF);
        card.setBackground(background);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView body = text(LeaveNotifications.displayText(notification), 14.5f, INK, true);
        header.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
        boolean read = notification.read;
        TextView state = text(read ? "Read" : "New", 11.5f, read ? MUTED : GREEN, true);
        state.setPadding(dp(9), dp(4), dp(9), dp(4));
        state.setBackground(shape(read ? 0xFFF3EAD8 : 0xFFE3F0E7));
        header.addView(state);
        card.addView(header);
        TextView relativeDate = text(LeaveNotifications.relativeDate(notification.createdAt), 12.5f, MUTED, false);
        LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(-1, -2);
        dateParams.topMargin = dp(5);
        card.addView(relativeDate, dateParams);
        card.setOnClickListener(v -> {
            notification.read = true;
            LeaveNotifications.markRead(this, notification);
            render();
            startActivity(new Intent(this, FarmHubActivity.class)
                    .putExtra(FarmHubActivity.EXTRA_OPEN_EMPLOYEE_ID, notification.employeeId));
        });
        return card;
    }

    private View makeAlertCard(Alert alert) {
        FrameLayout revealRow = new FrameLayout(this);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(8);
        revealRow.setLayoutParams(rowParams);
        boolean read = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(NotificationBell.readKey(alert.key), false);
        int actionColor = read ? GREEN : 0xFFF3EAD8;
        int actionTextColor = read ? Color.WHITE : 0xFF7A5F22;

        FrameLayout unreadAction = new FrameLayout(this);
        GradientDrawable spine = new GradientDrawable();
        spine.setColor(actionColor);
        spine.setCornerRadii(new float[]{dp(20), dp(20), 0, 0, 0, 0, dp(20), dp(20)});
        unreadAction.setBackground(spine);
        unreadAction.setContentDescription(read ? "Mark unread" : "Mark read");
        FrameLayout.LayoutParams actionParams = new FrameLayout.LayoutParams(dp(32), 0, Gravity.START | Gravity.TOP);
        revealRow.addView(unreadAction, actionParams);

        FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(-1, -1);
        unreadAction.addView(new VerticalUnreadLabel(read ? "UNREAD" : "READ", actionTextColor), labelParams);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE); bg.setCornerRadius(dp(20)); bg.setStroke(dp(1), 0xFFE9E1CF);
        card.setBackground(bg);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        revealRow.addView(card, cp);
        card.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int cardHeight = bottom - top;
            if (actionParams.height != cardHeight) {
                actionParams.height = cardHeight;
                unreadAction.setLayoutParams(actionParams);
            }
        });
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(alert.title, 14.5f, INK, true);
        title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView state = text(read ? "Read" : "New", 11.5f, read ? MUTED : GREEN, true);
        state.setPadding(dp(9), dp(4), dp(9), dp(4));
        state.setBackground(shape(read ? 0xFFF3EAD8 : 0xFFE3F0E7));
        header.addView(state);
        card.addView(header);
        TextView body = text(alert.body, 12.5f, MUTED, false);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2); bp.topMargin = dp(5);
        card.addView(body, bp);
        card.setOnClickListener(v -> openAlert(alert));
        unreadAction.setOnClickListener(v -> {
            android.content.SharedPreferences.Editor edit = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
            if (read) edit.remove(NotificationBell.readKey(alert.key));
            else edit.putBoolean(NotificationBell.readKey(alert.key), true);
            edit.commit();
            card.animate().translationX(0).setDuration(140).withEndAction(this::render).start();
        });

        int revealWidth = dp(32);
        int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        float[] down = new float[2];
        float[] startTranslation = new float[1];
        boolean[] swiping = new boolean[1];
        card.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    startTranslation[0] = view.getTranslationX();
                    swiping[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];
                    if (!swiping[0] && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                        swiping[0] = true;
                        if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (swiping[0]) {
                        float translation = Math.max(0, Math.min(revealWidth, startTranslation[0] + dx));
                        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
                        params.width = Math.max(0, revealRow.getWidth() - Math.round(translation));
                        view.setLayoutParams(params);
                        view.setTranslationX(translation);
                        return true;
                    }
                    return Math.abs(dy) <= touchSlop || Math.abs(dy) <= Math.abs(dx);
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (swiping[0]) {
                        int target = view.getTranslationX() >= revealWidth / 2f ? revealWidth : 0;
                        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
                        ValueAnimator widthAnimator = ValueAnimator.ofInt(params.width,
                                Math.max(0, revealRow.getWidth() - target));
                        widthAnimator.setDuration(140);
                        widthAnimator.addUpdateListener(animator -> {
                            params.width = (int) animator.getAnimatedValue();
                            view.setLayoutParams(params);
                        });
                        widthAnimator.start();
                        view.animate().translationX(target).setDuration(140).start();
                        if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(false);
                        swiping[0] = false;
                        return true;
                    }
                    if (event.getActionMasked() == MotionEvent.ACTION_UP) view.performClick();
                    return true;
                default:
                    return swiping[0];
            }
        });
        return revealRow;
    }

    private void openAlert(Alert alert) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(NotificationBell.readKey(alert.key), true).commit();
        render();
        Intent intent;
        if (alert.integrity != null) {
            intent = new Intent(this, IntegrityFindingDetailActivity.class)
                    .putExtra(IntegrityFindingDetailActivity.EXTRA_FINDING_ID, alert.integrity.getId());
        } else if (alert.sync == null && getResources().getConfiguration().screenWidthDp >= 600) {
            intent = new Intent(this, ComplianceHubActivity.class);
            intent.putExtra(ComplianceHubActivity.EXTRA_OPEN_RECORD_TYPE, alert.due.recordType);
            intent.putExtra(ComplianceHubActivity.EXTRA_OPEN_RECORD_ID, alert.due.recordId);
        } else if (alert.sync != null) {
            intent = new Intent(this, SyncCenterActivity.class);
            if (alert.groupCount == 1) intent.putExtra(SyncCenterActivity.EXTRA_SYNC_QUEUE_ID, alert.sync.getId());
        } else {
            switch (alert.due.recordType) {
                case "document": intent = new Intent(this, DocumentDetailActivity.class); intent.putExtra(DocumentDetailActivity.EXTRA_DOCUMENT_ID, alert.due.recordId); break;
                case "audit": intent = new Intent(this, AuditDetailActivity.class); intent.putExtra(AuditDetailActivity.EXTRA_AUDIT_ID, alert.due.recordId); break;
                case "inspection": intent = new Intent(this, InspectionDetailActivity.class); intent.putExtra(InspectionDetailActivity.EXTRA_INSPECTION_ID, alert.due.recordId); break;
                default: intent = new Intent(this, CertificationDetailActivity.class); intent.putExtra(CertificationDetailActivity.EXTRA_CERTIFICATION_ID, alert.due.recordId); break;
            }
        }
        startActivity(intent);
    }

    private void markVisibleRead() {
        android.content.SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean allRead = !visibleAlerts.isEmpty();
        for (Alert alert : visibleAlerts) {
            if (!preferences.getBoolean(NotificationBell.readKey(alert.key), false)) {
                allRead = false;
                break;
            }
        }
        if (allRead) for (LeaveNotifications.LeaveNotification notification : leaveNotifications) {
            if (!notification.read) { allRead = false; break; }
        }
        if (allRead) {
            android.content.SharedPreferences.Editor unread = preferences.edit();
            for (Alert alert : visibleAlerts) unread.remove(NotificationBell.readKey(alert.key));
            unread.commit();
            render();
            return;
        }
        Set<String> newlyReadKeys = new HashSet<>();
        for (Alert alert : visibleAlerts) {
            if (!preferences.getBoolean(NotificationBell.readKey(alert.key), false)) {
                newlyReadKeys.add(alert.key);
            }
        }
        android.content.SharedPreferences.Editor edit = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        for (Alert alert : visibleAlerts) edit.putBoolean(NotificationBell.readKey(alert.key), true);
        edit.commit();
        LeaveNotifications.markAllRead(this, leaveNotifications, this::loadLeaveNotifications);
        render();
        Snackbar snackbar = Snackbar.make(findViewById(android.R.id.content),
                "All marked as read", Snackbar.LENGTH_LONG);
        snackbar.setAction("Undo", view -> {
            android.content.SharedPreferences.Editor undo = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
            for (String key : newlyReadKeys) undo.remove(NotificationBell.readKey(key));
            undo.commit();
            render();
        });
        TextView undoAction = snackbar.getView().findViewById(com.google.android.material.R.id.snackbar_action);
        if (undoAction != null) undoAction.setAllCaps(false);
        snackbar.show();
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setTypeface(getResources().getFont(bold ? R.font.manrope_extrabold : R.font.manrope_semibold));
        return view;
    }

    private final class VerticalUnreadLabel extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;

        VerticalUnreadLabel(String label, int textColor) {
            super(NotificationsActivity.this);
            this.label = label;
            paint.setColor(textColor);
            paint.setTextSize(12f * getResources().getDisplayMetrics().scaledDensity);
            paint.setTypeface(getResources().getFont(R.font.manrope_extrabold));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float letterSpacing = paint.getTextSize() * 0.12f;
            float textWidth = paint.measureText(label) + letterSpacing * (label.length() - 1);
            Paint.FontMetrics metrics = paint.getFontMetrics();
            // After rotation, the view's height is the label's horizontal axis.
            // Center the word on that axis and center its glyphs across the 32dp spine.
            float baseline = (getHeight() - metrics.ascent - metrics.descent) / 2f;
            float x = (getWidth() - textWidth) / 2f;
            canvas.save();
            canvas.rotate(-90f, getWidth() / 2f, getHeight() / 2f);
            float cursor = x;
            for (int i = 0; i < label.length(); i++) {
                String character = String.valueOf(label.charAt(i));
                canvas.drawText(character, cursor, baseline, paint);
                cursor += paint.measureText(character) + letterSpacing;
            }
            canvas.restore();
        }
    }

    private GradientDrawable cardShape(int color){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(20));return d;
    }
    private GradientDrawable shape(int color) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(999)); return d; }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onDestroy() { if(warehouseListener!=null)warehouseListener.remove(); io.shutdown(); super.onDestroy(); }

    private static final class Alert {
        final String key, title, body; final DueExpiringAdapter.Row due; final SyncEntity sync; final int groupCount; final IntegrityFindingEntity integrity;
        private Alert(String key, String title, String body, DueExpiringAdapter.Row due, SyncEntity sync, int groupCount, IntegrityFindingEntity integrity) {
            this.key = key; this.title = title; this.body = body; this.due = due; this.sync = sync; this.groupCount = groupCount; this.integrity = integrity;
        }
        static Alert forDue(DueExpiringAdapter.Row row) {
            return new Alert(row.alertKey, row.title, row.subtitle + " · " + row.dateText + " · " + row.daysText, row, null, 1, null);
        }
        static Alert forSync(SyncEntity item, String resolvedLabel) {
            String key = NotificationBell.syncKey(item);
            String title = resolvedLabel;
            String reason = TextUtils.isEmpty(item.getErrorMessage()) ? "Upload failed" : item.getErrorMessage();
            String attention = item.getAttemptCount() >= 7 ? "Needs attention" : "Failed";
            return new Alert(key, title, attention + " · Attempt " + item.getAttemptCount() + " · " + reason, null, item, 1, null);
        }
        static Alert forSyncGroup(SyncEntity item, String title, String body, String key, int groupCount) {
            return new Alert(key, title, body, null, item, groupCount, null);
        }
        static Alert forIntegrity(IntegrityFindingEntity finding) {
            long assignedAt = finding.getAssignedAt() == null ? 0L : finding.getAssignedAt();
            String key = "integrity_assigned_" + finding.getId() + "_" + assignedAt;
            String title = finding.getRuleCode() == null ? "Integrity finding" : finding.getRuleCode();
            String body = (finding.getDescription() == null ? "Finding assigned to you" : finding.getDescription())
                    + " · " + finding.getSeverity() + " · " + finding.getStatus();
            return new Alert(key, title, body, null, null, 1, finding);
        }
    }
}
