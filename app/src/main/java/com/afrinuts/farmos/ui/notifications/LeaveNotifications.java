package com.afrinuts.farmos.ui.notifications;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Direct Firestore access for shared, cross-platform leave-notification read state. */
public final class LeaveNotifications {
    private static final String TAG = "LeaveNotifications";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private LeaveNotifications() { }

    public static final class LeaveNotification {
        public final String id;
        public final String type;
        public final String leaveId;
        public final String employeeId;
        public final String employeeName;
        public final String leaveType;
        public final long startDate;
        public final long endDate;
        public final int workingDays;
        public final String decision;
        public final String reason;
        public final boolean isRequester;
        public boolean read;
        public final long createdAt;

        private LeaveNotification(String id, String type, String leaveId, String employeeId,
                                  String employeeName, String leaveType, long startDate, long endDate,
                                  int workingDays, String decision, String reason, boolean isRequester,
                                  boolean read, long createdAt) {
            this.id = id;
            this.type = type;
            this.leaveId = leaveId;
            this.employeeId = employeeId;
            this.employeeName = employeeName;
            this.leaveType = leaveType;
            this.startDate = startDate;
            this.endDate = endDate;
            this.workingDays = workingDays;
            this.decision = decision;
            this.reason = reason;
            this.isRequester = isRequester;
            this.read = read;
            this.createdAt = createdAt;
        }
    }

    public interface Callback {
        void onLoaded(List<LeaveNotification> notifications);
    }

    public static void fetchOwn(Context context, Callback callback) {
        Context appContext = context.getApplicationContext();
        IO.execute(() -> {
            List<LeaveNotification> notifications = fetchOwnBlocking(appContext);
            if (callback != null) MAIN.post(() -> callback.onLoaded(notifications));
        });
    }

    static List<LeaveNotification> fetchOwnBlocking(Context context) {
        try {
            SessionManager session = new SessionManager(context);
            String uid = session.getUserUid();
            if (uid == null || uid.trim().isEmpty()) return new ArrayList<>();
            FarmEntity farm = AppDatabase.getInstance(context).farmDao().getFirstFarm();
            if (farm == null) return new ArrayList<>();
            QuerySnapshot snapshot = Tasks.await(FirebaseFirestore.getInstance()
                    .collection("farms").document(String.valueOf(farm.getId()))
                    .collection("notifications")
                    .whereEqualTo("recipientUid", uid)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(50)
                    .get());
            List<LeaveNotification> result = new ArrayList<>();
            for (QueryDocumentSnapshot document : snapshot) result.add(fromDocument(document));
            return result;
        } catch (Exception error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            Log.w(TAG, "Could not load leave notifications", error);
            return new ArrayList<>();
        }
    }

    private static LeaveNotification fromDocument(DocumentSnapshot document) {
        return new LeaveNotification(document.getId(), string(document, "type"), string(document, "leaveId"),
                string(document, "employeeId"), string(document, "employeeName"), string(document, "leaveType"),
                millis(document.get("startDate")), millis(document.get("endDate")), integer(document.get("workingDays")),
                stringOrNull(document, "decision"), stringOrNull(document, "reason"),
                Boolean.TRUE.equals(document.getBoolean("isRequester")), Boolean.TRUE.equals(document.getBoolean("read")),
                millis(document.get("createdAt")));
    }

    public static void markRead(Context context, LeaveNotification notification) {
        if (notification == null || notification.id == null) return;
        Context appContext = context.getApplicationContext();
        IO.execute(() -> {
            try {
                FarmEntity farm = AppDatabase.getInstance(appContext).farmDao().getFirstFarm();
                if (farm == null) return;
                FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm.getId()))
                        .collection("notifications").document(notification.id).update("read", true)
                        .addOnFailureListener(error -> Log.w(TAG, "Could not mark leave notification read", error));
            } catch (Exception error) {
                Log.w(TAG, "Could not mark leave notification read", error);
            }
        });
    }

    public static void markAllRead(Context context, List<LeaveNotification> notifications) {
        markAllRead(context, notifications, null);
    }

    public static void markAllRead(Context context, List<LeaveNotification> notifications, Runnable onComplete) {
        Context appContext = context.getApplicationContext();
        List<LeaveNotification> copy = notifications == null ? new ArrayList<>() : new ArrayList<>(notifications);
        IO.execute(() -> {
            try {
                FarmEntity farm = AppDatabase.getInstance(appContext).farmDao().getFirstFarm();
                if (farm == null || copy.isEmpty()) {
                    if (onComplete != null) MAIN.post(onComplete);
                    return;
                }
                WriteBatch batch = FirebaseFirestore.getInstance().batch();
                boolean hasUnread = false;
                for (LeaveNotification notification : copy) {
                    if (notification == null || notification.read || notification.id == null) continue;
                    hasUnread = true;
                    batch.update(FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm.getId()))
                            .collection("notifications").document(notification.id), "read", true);
                }
                if (!hasUnread) {
                    if (onComplete != null) MAIN.post(onComplete);
                    return;
                }
                batch.commit().addOnCompleteListener(task -> {
                    if (!task.isSuccessful()) Log.w(TAG, "Could not mark all leave notifications read", task.getException());
                    if (onComplete != null) MAIN.post(onComplete);
                });
            } catch (Exception error) {
                Log.w(TAG, "Could not mark all leave notifications read", error);
                if (onComplete != null) MAIN.post(onComplete);
            }
        });
    }

    public static String displayText(LeaveNotification notification) {
        String leaveType = "ANNUAL".equals(notification.leaveType) ? "Annual" : "Medical";
        String dates = dateLabel(notification.startDate) + "–" + dateLabel(notification.endDate);
        if ("LEAVE_REQUEST_CREATED".equals(notification.type)) {
            return notification.employeeName + " requested " + leaveType + " leave, " + dates
                    + " (" + notification.workingDays + " working days). Approve it in the portal.";
        }
        String decision = "APPROVED".equals(notification.decision) ? "approved" : "rejected";
        String subject = notification.isRequester ? "Your" : notification.employeeName + "'s";
        String reason = "REJECTED".equals(notification.decision) && notification.reason != null
                && !notification.reason.trim().isEmpty() ? ": " + notification.reason : "";
        return subject + " " + leaveType + " leave, " + dates + ", was " + decision + reason + ".";
    }

    public static String relativeDate(long value) {
        if (value <= 0) return "—";
        long seconds = Math.round((value - System.currentTimeMillis()) / 1000.0);
        long absoluteSeconds = Math.abs(seconds);
        if (absoluteSeconds < 60) return "just now";
        String unit = absoluteSeconds < 3600 ? "minute" : absoluteSeconds < 86400 ? "hour" : "day";
        long divisor = "minute".equals(unit) ? 60 : "hour".equals(unit) ? 3600 : 86400;
        long amount = Math.round((double) seconds / divisor);
        if (Math.abs(amount) > 30) return dateLabel(value);
        if ("day".equals(unit) && amount == -1) return "yesterday";
        if ("day".equals(unit) && amount == 1) return "tomorrow";
        String label = Math.abs(amount) == 1 ? unit : unit + "s";
        return amount < 0 ? Math.abs(amount) + " " + label + " ago" : "in " + amount + " " + label;
    }

    private static String dateLabel(long value) {
        SimpleDateFormat format = new SimpleDateFormat("d MMM yyyy", Locale.ENGLISH);
        format.setTimeZone(TimeZone.getTimeZone("Africa/Abidjan"));
        return format.format(new Date(value));
    }

    private static String string(DocumentSnapshot document, String field) {
        String value = document.getString(field);
        return value == null ? "" : value;
    }

    private static String stringOrNull(DocumentSnapshot document, String field) {
        return document.getString(field);
    }

    private static long millis(Object value) {
        if (value instanceof Timestamp) return ((Timestamp) value).toDate().getTime();
        if (value instanceof Date) return ((Date) value).getTime();
        if (value instanceof Number) return ((Number) value).longValue();
        return 0L;
    }

    private static int integer(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
