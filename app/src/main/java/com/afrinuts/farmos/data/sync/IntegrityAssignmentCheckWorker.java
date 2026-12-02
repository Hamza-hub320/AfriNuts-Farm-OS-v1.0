package com.afrinuts.farmos.data.sync;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity;
import com.afrinuts.farmos.ui.integrity.IntegrityFindingDetailActivity;
import com.afrinuts.farmos.utils.SessionManager;

import java.util.List;

public class IntegrityAssignmentCheckWorker extends Worker {
    private static final String TAG = "IntegrityAssignmentCheck";
    public static final String PERIODIC_WORK_NAME = "integrity_assignment_check_work";
    public static final String KEY_FARM_ID = "farmId";
    private static final String CHANNEL_ID = "farm_notifications";
    private static final String CHANNEL_NAME = "Farm Notifications";
    private static final String PREFS_NAME = "integrity_assignment_notifications";

    private final AppDatabase database;
    private final long farmId;

    public IntegrityAssignmentCheckWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
        database = AppDatabase.getInstance(context);
        farmId = getInputData().getLong(KEY_FARM_ID, -1);
    }

    @NonNull
    @Override
    public Result doWork() {
        if (farmId <= 0) {
            Log.w(TAG, "Missing farm ID; skipping assigned-finding check");
            return Result.failure();
        }
        String ownerUid = new SessionManager(getApplicationContext()).getUserUid();
        if (ownerUid == null || ownerUid.trim().isEmpty()) return Result.success();

        try {
            List<IntegrityFindingEntity> findings = database.integrityFindingDao().listByFarmSync(farmId);
            for (IntegrityFindingEntity finding : findings) {
                if (!ownerUid.equals(finding.getOwnerId())) continue;
                if (!"OPEN".equals(finding.getStatus()) && !"UNDER_REVIEW".equals(finding.getStatus())) continue;
                if (finding.getAssignedAt() == null || finding.getAssignedAt() <= 0) continue;
                String key = "integrity_assigned_" + finding.getId() + "_" + finding.getAssignedAt();
                String message = (finding.getDescription() == null ? "A finding was assigned to you" : finding.getDescription())
                        + " · " + finding.getStatus().replace('_', ' ');
                notifyOnce(key, finding.getRuleCode() == null ? "Integrity finding assigned to you" : finding.getRuleCode(), message, finding.getId());
            }
            return Result.success();
        } catch (Exception error) {
            Log.e(TAG, "Assigned-finding check failed", error);
            return Result.retry();
        }
    }

    private void notifyOnce(String dedupeKey, String title, String message, long findingId) {
        SharedPreferences preferences = getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (preferences.getBoolean(dedupeKey, false) || !hasNotificationPermission()) return;
        createNotificationChannel();
        Intent intent = new Intent(getApplicationContext(), IntegrityFindingDetailActivity.class)
                .putExtra(IntegrityFindingDetailActivity.EXTRA_FINDING_ID, findingId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                getApplicationContext(), dedupeKey.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(getApplicationContext(), CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        NotificationManager manager = (NotificationManager) getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        manager.notify(dedupeKey.hashCode(), notification.build());
        preferences.edit().putBoolean(dedupeKey, true).commit();
    }

    private boolean hasNotificationPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(getApplicationContext(), Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Farm operation notifications");
        NotificationManager manager = getApplicationContext().getSystemService(NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(channel);
    }
}
