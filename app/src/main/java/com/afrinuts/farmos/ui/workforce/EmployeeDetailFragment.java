package com.afrinuts.farmos.ui.workforce;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.AttendanceEntity;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

/** Attendance and portal-owned employment details for an employee. */
public class EmployeeDetailFragment extends Fragment {
    private static final String ARG = "employee_id";
    private String id;
    private LinearLayout content;
    private AppDatabase db;
    private boolean tablet;

    public static EmployeeDetailFragment newInstance(String id) {
        EmployeeDetailFragment fragment = new EmployeeDetailFragment();
        Bundle args = new Bundle();
        args.putString(ARG, id);
        fragment.setArguments(args);
        return fragment;
    }

    public EmployeeDetailFragment() { }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
                                                  @Nullable ViewGroup container,
                                                  @Nullable Bundle savedInstanceState) {
        tablet = requireActivity().findViewById(R.id.detailContainer) != null;
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setFillViewport(true);
        if (tablet) {
            scroll.setBackground(round(0xFFFFFFFF, 0xFFEFE8DA, 28));
            scroll.setClipToOutline(true);
        }
        content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        int horizontalPadding = dp(tablet ? 18 : 16);
        int topPadding = dp(tablet ? 18 : 12);
        content.setPadding(horizontalPadding, topPadding, horizontalPadding, dp(tablet ? 24 : 24));
        scroll.addView(content);
        id = getArguments() == null ? null : getArguments().getString(ARG);
        db = AppDatabase.getInstance(requireContext());
        load();
        return scroll;
    }

    private void load() {
        if (id == null) return;
        Executors.newSingleThreadExecutor().execute(() -> {
            EmployeeEntity employee = db.employeeDao().getById(id);
            List<AttendanceEntity> rows = employee == null
                    ? Collections.emptyList() : db.attendanceDao().getForEmployee(id);
            if (getActivity() != null) getActivity().runOnUiThread(() -> render(employee, rows));
        });
    }

    private void render(EmployeeEntity employee, List<AttendanceEntity> records) {
        content.removeAllViews();
        if (employee == null) {
            content.addView(text("Employee record unavailable", 16, 0xFF59544C, true));
            return;
        }
        Calendar now = Calendar.getInstance();
        long monthStart = midnight(now.get(Calendar.YEAR), now.get(Calendar.MONTH), 1);
        long monthEnd = midnight(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, 1);
        Map<String, AttendanceEntity> byDay = new HashMap<>();
        int present = 0, absent = 0, trackedDays = 0;
        long today = WorkforceFragment.today();
        for (AttendanceEntity row : records) {
            if (row.getDate() >= monthStart && row.getDate() < monthEnd) {
                if ("PRESENT".equals(row.getStatus())) { present++; trackedDays++; }
                else if ("ABSENT_UNAUTHORISED".equals(row.getStatus())) { absent++; trackedDays++; }
            }
            byDay.put(dayKey(row.getDate()), row);
        }

        AttendanceEntity todayRecord = byDay.get(dayKey(today));
        addHero(employee, todayRecord);

        int attendancePercent = trackedDays == 0 ? 0 : Math.round(present * 100f / trackedDays);
        LinearLayout stats = new LinearLayout(requireContext());
        stats.setOrientation(LinearLayout.HORIZONTAL);
        addStat(stats, "Days Present", String.valueOf(present), true);
        addStat(stats, "Attendance", attendancePercent + "%", false);
        addStat(stats, "Days Absent", String.valueOf(absent), false);
        LinearLayout.LayoutParams statsParams = new LinearLayout.LayoutParams(-1, -2);
        statsParams.topMargin = dp(tablet ? 20 : 12);
        content.addView(stats, statsParams);

        LinearLayout todayCard = section("Today", null);
        addKV(todayCard, "Status", todayStatus(employee, todayRecord), false);
        addKV(todayCard, "Checked in", checkedInTime(todayRecord), false);
        addKV(todayCard, "Site", safe(employee.getSite()), true);
        addContentCard(todayCard);

        int entitlement = employee.getLeaveEntitlementDays();
        LinearLayout annual = section("Annual Leave", entitlement + " days a year");
        addKV(annual, "Entitlement", entitlement + " working days", false);
        addKV(annual, "Today", annualLeaveToday(employee, todayRecord), true);
        addContentCard(annual);

        LinearLayout week = section("This Week", null);
        Calendar weekDate = Calendar.getInstance();
        weekDate.setFirstDayOfWeek(Calendar.MONDAY);
        weekDate.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
        for (int day = 0; day < 5; day++) {
            long date = midnight(weekDate.get(Calendar.YEAR), weekDate.get(Calendar.MONTH),
                    weekDate.get(Calendar.DAY_OF_MONTH));
            AttendanceEntity row = byDay.get(dayKey(date));
            String label = new SimpleDateFormat("EEE d MMM", Locale.getDefault())
                    .format(new Date(date)) + (date == today ? " · Today" : "");
            String value = row == null
                    ? (date == today && !isScheduledToday(employee) ? "Off today" : "Not recorded")
                    : display(row.getStatus()) + ("PRESENT".equals(row.getStatus())
                    ? " · " + time(row.getRecordedAt()) : "");
            addWeekRow(week, label, value, row == null ? null : row.getStatus(), day == 4);
            weekDate.add(Calendar.DATE, 1);
        }
        addContentCard(week);

        LinearLayout employment = section("Employment", "Set in the portal");
        addKV(employment, "Role", safe(employee.getRole()), false);
        addKV(employment, "Started", date(employee.getStartDate()), false);
        addKV(employment, "Site", safe(employee.getSite()), true);
        addNote(employment, "Employee records are owned by the portal and are read-only here — the app only records attendance.");
        addContentCard(employment);
    }

    private void addHero(EmployeeEntity employee, AttendanceEntity todayRecord) {
        LinearLayout hero = card();
        LinearLayout identity = new LinearLayout(requireContext());
        identity.setGravity(Gravity.CENTER_VERTICAL);
        identity.setOrientation(LinearLayout.HORIZONTAL);
        TextView avatar = text(initials(employee.getName()), 18, 0xFF0A5530, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(circle(0xFFE3F0E7));
        identity.addView(avatar, new LinearLayout.LayoutParams(dp(54), dp(54)));

        LinearLayout labels = new LinearLayout(requireContext());
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(12), 0, 0, 0);
        labels.addView(text(employee.getName(), tablet ? 25 : 21, 0xFF1C1B1A, true));
        TextView meta = text(safe(employee.getRole()) + " · Started " + date(employee.getStartDate()),
                tablet ? 17 : 13.5f, 0xFF59544C, true);
        meta.setSingleLine(tablet);
        if (!tablet) meta.setMaxLines(2);
        labels.addView(meta);
        identity.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        hero.addView(identity);

        LinearLayout pills = new LinearLayout(requireContext());
        pills.setGravity(Gravity.CENTER_VERTICAL);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pillsParams = new LinearLayout.LayoutParams(-1, -2);
        pillsParams.topMargin = dp(14);
        hero.addView(pills, pillsParams);
        String status = todayRecord == null ? "OFF" : todayRecord.getStatus();
        String statusText = "PRESENT".equals(status) ? "✓  On site today"
                : "ABSENT_LEAVE".equals(status) ? "On leave"
                : "ABSENT_UNAUTHORISED".equals(status) ? "Absent today"
                : tablet || !isScheduledToday(employee) ? "Off today" : "No check-in today";
        int statusBg = "PRESENT".equals(status) ? 0xFFE3F0E7
                : "ABSENT_UNAUTHORISED".equals(status) ? 0xFFF8E4DD : 0xFFF3EAD8;
        int statusInk = "PRESENT".equals(status) ? 0xFF0A5530
                : "ABSENT_UNAUTHORISED".equals(status) ? 0xFFB3402A : 0xFF5C4712;
        pills.addView(badge(statusText, statusBg, statusInk, false));
        TextView site = badge(safe(employee.getSite()), Color.WHITE, 0xFF3F3B35, true);
        LinearLayout.LayoutParams siteParams = new LinearLayout.LayoutParams(-2, -2);
        siteParams.leftMargin = dp(8);
        pills.addView(site, siteParams);
        content.addView(hero);
    }

    private LinearLayout section(String title, String meta) {
        LinearLayout section = card();
        LinearLayout head = new LinearLayout(requireContext());
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text(title, tablet ? 20 : 16, 0xFF1C1B1A, true);
        head.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        if (meta != null) head.addView(text(meta, tablet ? 15 : 13, 0xFF59544C, true));
        section.addView(head);
        return section;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        if (tablet) {
            card.setPadding(0, 0, 0, 0);
            card.setBackgroundColor(Color.TRANSPARENT);
        } else {
            card.setPadding(dp(20), dp(18), dp(20), dp(18));
            card.setBackground(round(Color.WHITE, 0xFFE9E1CF, 24));
        }
        return card;
    }

    private void addContentCard(View card) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(tablet ? 20 : 12);
        content.addView(card, params);
    }

    private void addKV(LinearLayout parent, String key, String value, boolean last) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView keyView = text(key, tablet ? 16 : 13, 0xFF59544C, true);
        TextView valueView = text(value, tablet ? 17 : 14.5f, 0xFF1C1B1A, true);
        valueView.setGravity(Gravity.END);
        row.addView(keyView, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(valueView);
        parent.addView(row, new LinearLayout.LayoutParams(-1, dp(tablet ? 48 : 42)));
        if (!last) {
            View divider = new View(requireContext());
            divider.setBackgroundColor(0xFFE9E1CF);
            parent.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        }
    }

    private void addWeekRow(LinearLayout card, String day, String value, String status, boolean last) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout key = new LinearLayout(requireContext());
        key.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(requireContext());
        int dotColor = "PRESENT".equals(status) ? 0xFF0E6B3C
                : "ABSENT_UNAUTHORISED".equals(status) ? 0xFFB3402A
                : "ABSENT_LEAVE".equals(status) ? 0xFFC9A227 : 0xFFC9C2B4;
        dot.setBackground(circle(dotColor));
        key.addView(dot, new LinearLayout.LayoutParams(dp(7), dp(7)));
        TextView dayText = text(day, tablet ? 15.5f : 13, 0xFF59544C, true);
        LinearLayout.LayoutParams dayParams = new LinearLayout.LayoutParams(-2, -2);
        dayParams.leftMargin = dp(7);
        key.addView(dayText, dayParams);
        row.addView(key, new LinearLayout.LayoutParams(0, -2, 1));
        int valueColor = "ABSENT_UNAUTHORISED".equals(status) ? 0xFFB3402A
                : "ABSENT_LEAVE".equals(status) ? 0xFF5C4712 : 0xFF1C1B1A;
        TextView valueText = text(value, tablet ? 17 : 14.5f, valueColor, true);
        valueText.setGravity(Gravity.END);
        row.addView(valueText);
        card.addView(row, new LinearLayout.LayoutParams(-1, dp(tablet ? 48 : 42)));
        if (!last) {
            View divider = new View(requireContext());
            divider.setBackgroundColor(0xFFE9E1CF);
            card.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        }
    }

    private void addNote(LinearLayout card, String message) {
        TextView note = text(message, tablet ? 15 : 13.5f, 0xFF3F3B35, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        card.addView(note, params);
    }

    private TextView badge(String label, int background, int foreground, boolean outline) {
        TextView badge = text(label, tablet ? 15 : 13.5f, foreground, true);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setPadding(dp(14), dp(8), dp(14), dp(8));
        badge.setBackground(round(background, outline ? 0xFFE9E1CF : 0, 999));
        return badge;
    }

    private void addStat(LinearLayout row, String label, String value, boolean primary) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(tablet ? 18 : 14), dp(12), dp(tablet ? 14 : 10), dp(12));
        if (tablet) card.setBackgroundResource(primary ? R.drawable.bg_task_stat_primary : R.drawable.bg_supplier_stat_sand);
        else card.setBackground(round(primary ? 0xFF0E6B3C : Color.WHITE, 0xFFE9E1CF, 20));
        TextView title = text(label, tablet ? 15 : primary ? 14 : 12,
                primary ? 0xD2FFFFFF : 0xFF59544C, true);
        if ("Days Present".equals(label) && !tablet) title.setText("Days\nPresent");
        card.addView(title);
        card.addView(text(value, tablet ? 30 : 22, primary ? Color.WHITE : 0xFF1C1B1A, true));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(tablet ? 100 : 112), 1);
        params.setMargins(dp(tablet ? 6 : 5), 0, dp(tablet ? 6 : 5), 0);
        row.addView(card, params);
    }

    private String todayStatus(EmployeeEntity employee, AttendanceEntity row) {
        if (row != null) return display(row.getStatus());
        return isScheduledToday(employee) ? "Not recorded" : "Off today";
    }

    private String checkedInTime(AttendanceEntity row) {
        if (row != null && "PRESENT".equals(row.getStatus())) return time(row.getRecordedAt());
        return tablet ? "Not recorded yet" : "—";
    }

    private String annualLeaveToday(EmployeeEntity employee, AttendanceEntity row) {
        if (row != null && "ABSENT_LEAVE".equals(row.getStatus())) return "On leave";
        if (row != null && "PRESENT".equals(row.getStatus())) return "On site · not on leave";
        if (row != null && "ABSENT_UNAUTHORISED".equals(row.getStatus())) return "Absent · not on leave";
        return isScheduledToday(employee) ? "Not recorded · not on leave" : "Off today · not on leave";
    }

    private boolean isScheduledToday(EmployeeEntity employee) {
        String days = employee.getFixedDays();
        String today = new SimpleDateFormat("EEE", Locale.US).format(new Date());
        return days != null && !days.trim().isEmpty()
                && days.toLowerCase(Locale.ROOT).contains(today.toLowerCase(Locale.ROOT));
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(requireContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
    private GradientDrawable round(int color, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }
    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setShape(GradientDrawable.OVAL);
        return drawable;
    }
    private String initials(String value) {
        if (value == null || value.isEmpty()) return "?";
        String[] parts = value.trim().split("\\s+");
        return (parts[0].substring(0, 1) + (parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : ""))
                .toUpperCase(Locale.ROOT);
    }
    private String safe(String value) { return value == null || value.trim().isEmpty() ? "—" : value; }
    private String date(long timestamp) { return timestamp <= 0 ? "—" : new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new Date(timestamp)); }
    private String time(long timestamp) { return timestamp <= 0 ? "—" : new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(timestamp)); }
    private String display(String status) {
        if ("PRESENT".equals(status)) return "On site";
        if ("ABSENT_LEAVE".equals(status)) return "On leave";
        if ("ABSENT_UNAUTHORISED".equals(status)) return "Absent";
        return status;
    }
    private long midnight(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(year, month, day, 0, 0, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }
    private String dayKey(long timestamp) { return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(timestamp)); }
}
