package com.afrinuts.farmos.ui.notifications;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.TextView;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.ui.compliance.DueAlertRules;
import com.afrinuts.farmos.ui.compliance.DueExpiringAdapter;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shared bell navigation and unread count badge for the five hubs. */
public final class NotificationBell {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final String PREFS = "notifications_inbox_v1";

    private NotificationBell() { }

    public static TextView wire(Activity activity, ImageButton bell) {
        if (bell == null) return null;
        bell.setClickable(true);
        bell.setFocusable(true);
        bell.setOnClickListener(v -> activity.startActivity(new android.content.Intent(activity, NotificationsActivity.class)));
        ViewGroup parent = (ViewGroup) bell.getParent();
        if (parent instanceof FrameLayout && parent.getChildCount() > 1) {
            View badge = parent.getChildAt(parent.getChildCount() - 1);
            if (badge instanceof TextView) return (TextView) badge;
        }
        if (parent == null) return null;
        int index = parent.indexOfChild(bell);
        ViewGroup.LayoutParams original = bell.getLayoutParams();
        parent.removeView(bell);
        FrameLayout wrapper = new FrameLayout(activity);
        wrapper.setClipChildren(false);
        wrapper.setClipToPadding(false);
        wrapper.setLayoutParams(original);
        FrameLayout.LayoutParams buttonParams = new FrameLayout.LayoutParams(-1, -1);
        bell.setLayoutParams(buttonParams);
        wrapper.addView(bell);
        TextView badge = new TextView(activity);
        badge.setId(R.id.warehouseNotificationBadge);
        badge.setGravity(Gravity.CENTER);
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(9);
        badge.setTypeface(activity.getResources().getFont(R.font.manrope_extrabold));
        badge.setMinWidth(dp(activity, 16));
        badge.setMinimumHeight(dp(activity, 16));
        badge.setPadding(dp(activity, 3), 0, dp(activity, 3), 0);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(0xFFB3402A);
        badgeBg.setCornerRadius(dp(activity, 999));
        badge.setBackground(badgeBg);
        badge.setVisibility(View.GONE);
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(-2, dp(activity, 16), Gravity.TOP | Gravity.END);
        badgeParams.topMargin = dp(activity, -2);
        badgeParams.rightMargin = dp(activity, -2);
        wrapper.addView(badge, badgeParams);
        parent.addView(wrapper, index);
        parent.setClipChildren(false);
        parent.setClipToPadding(false);
        return badge;
    }

    public static void refresh(Activity activity, TextView badge) {
        if (badge == null || activity.isFinishing()) return;
        IO.execute(() -> {
            int count = unreadCount(activity) + com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.openCount();
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || badge.getWindowToken() == null) return;
                badge.setText(count > 99 ? "99+" : String.valueOf(count));
                badge.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
            });
        });
    }

    private static int unreadCount(Activity activity) {
        com.afrinuts.farmos.utils.SessionManager session = new com.afrinuts.farmos.utils.SessionManager(activity);
        com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role = session.getUserRole();
        if(role==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.FORKLIFT_OPERATOR
                ||role==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OPERATOR
                ||role==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER)return 0;
        boolean canReadLocal = role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OWNER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.CEO
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.MANAGER
                || role == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.COMPLIANCE_OFFICER;
        int localCount = 0;
        if (canReadLocal) try {
            AppDatabase db = AppDatabase.getInstance(activity.getApplicationContext());
            com.afrinuts.farmos.data.local.entity.FarmEntity farm = db.farmDao().getFirstFarm();
            if (farm != null) {
                android.content.SharedPreferences prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
                Set<String> activeKeys = new HashSet<>();
                for (DueExpiringAdapter.Row row : DueAlertRules.buildRows(
                        db.certificationDao().getCertificationsByFarmId(farm.getId()),
                        db.documentDao().getDocumentsByFarmId(farm.getId()),
                        db.auditDao().getAuditsByFarmId(farm.getId()),
                        db.inspectionDao().getInspectionsByFarmId(farm.getId()), System.currentTimeMillis())) {
                    if (row.alertKey != null) activeKeys.add(row.alertKey);
                }
                List<SyncEntity> queue = db.syncDao().getPendingSyncItems();
                if (queue != null) {
                    Map<String, List<SyncEntity>> failedGroups = new LinkedHashMap<>();
                    for (SyncEntity item : queue) {
                        if (item.getStatus() != SyncEntity.SyncStatus.FAILED) continue;
                        String group = groupIdentity(item.getEntityType(), shortError(item.getErrorMessage()));
                        failedGroups.computeIfAbsent(group, ignored -> new ArrayList<>()).add(item);
                    }
                    for (List<SyncEntity> group : failedGroups.values()) {
                        SyncEntity first = group.get(0);
                        activeKeys.add(group.size() == 1 ? syncKey(first)
                                : syncGroupKey(first.getEntityType(), shortError(first.getErrorMessage())));
                    }
                }
                String currentUid = session.getUserUid();
                if (currentUid != null) {
                    for (IntegrityFindingEntity finding : db.integrityFindingDao().listByFarmSync(farm.getId())) {
                        if (!currentUid.equals(finding.getOwnerId())) continue;
                        if (!"OPEN".equals(finding.getStatus()) && !"UNDER_REVIEW".equals(finding.getStatus())) continue;
                        long assignedAt = finding.getAssignedAt() == null ? 0L : finding.getAssignedAt();
                        activeKeys.add("integrity_assigned_" + finding.getId() + "_" + assignedAt);
                    }
                }
                for (String key : activeKeys) if (!prefs.getBoolean(readKey(key), false)) localCount++;
                android.content.SharedPreferences.Editor cleanup = prefs.edit();
                boolean changed = false;
                for (String stored : prefs.getAll().keySet()) if (stored.startsWith("read_") && !activeKeys.contains(stored.substring(5))) {
                    cleanup.remove(stored); changed = true;
                }
                if (changed) cleanup.commit();
            }
        } catch (Exception ignored) { localCount = 0; }

        int leaveCount = 0;
        for (LeaveNotifications.LeaveNotification notification : LeaveNotifications.fetchOwnBlocking(activity.getApplicationContext())) {
            if (!notification.read) leaveCount++;
        }
        return localCount + leaveCount;
    }

    public static String syncKey(SyncEntity item) {
        String id = item.getEntityStringId() == null || item.getEntityStringId().trim().isEmpty()
                ? String.valueOf(item.getEntityId()) : item.getEntityStringId();
        return "sync_" + item.getEntityType() + "_" + id;
    }

    /** Returns a stable, concise cause shared by the inbox and its badge. */
    public static String shortError(String message) {
        if (message == null || message.trim().isEmpty()) return "Upload failed";
        String value = message.trim();
        int prefix = value.indexOf(": ");
        if (prefix >= 0) {
            String afterPrefix = value.substring(prefix + 2).trim();
            int nextColon = afterPrefix.indexOf(':');
            String possibleCode = (nextColon >= 0 ? afterPrefix.substring(0, nextColon) : afterPrefix).trim();
            if (possibleCode.matches("[A-Z][A-Z0-9_]{2,}")) return possibleCode;
        }
        return value.length() > 40 ? value.substring(0, 40) : value;
    }

    public static String syncGroupKey(String entityType, String shortError) {
        String type = entityType == null || entityType.trim().isEmpty() ? "record" : entityType.trim();
        String cause = shortError == null ? "Upload_failed" : shortError.replaceAll("[^A-Za-z0-9_]", "_");
        if (cause.isEmpty()) cause = "Upload_failed";
        return "sync_group_" + type + "_" + cause;
    }

    public static String groupIdentity(String entityType, String shortError) {
        String type = entityType == null ? "record" : entityType;
        return type + "\u0000" + shortError;
    }

    public static String readKey(String alertKey) { return "read_" + alertKey; }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

}
