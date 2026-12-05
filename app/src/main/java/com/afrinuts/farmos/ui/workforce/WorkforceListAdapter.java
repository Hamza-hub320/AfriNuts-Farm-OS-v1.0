package com.afrinuts.farmos.ui.workforce;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.entity.AttendanceEntity;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class WorkforceListAdapter extends RecyclerView.Adapter<WorkforceListAdapter.Holder> {
    public interface Listener { void onEmployeeSelected(EmployeeEntity employee); }
    public static class Row {
        public final EmployeeEntity employee;
        public final AttendanceEntity attendance;
        public final String state;
        public final boolean hasApprovedLeave;
        public Row(EmployeeEntity employee, AttendanceEntity attendance, String state, boolean hasApprovedLeave) {
            this.employee = employee; this.attendance = attendance; this.state = state;
            this.hasApprovedLeave = hasApprovedLeave;
        }
    }
    private final Listener listener;
    private final List<Row> rows = new ArrayList<>();
    private final boolean tablet;
    private String selectedEmployeeId;
    public WorkforceListAdapter(Listener listener) { this(listener, false); }
    public WorkforceListAdapter(Listener listener, boolean tablet) { this.listener = listener; this.tablet = tablet; }
    public void setSelectedEmployeeId(String id) { selectedEmployeeId = id; if (tablet) notifyDataSetChanged(); }
    public void submit(List<Row> items) { rows.clear(); rows.addAll(items); notifyDataSetChanged(); }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_workforce_employee, parent, false));
    }
    @Override public void onBindViewHolder(@NonNull Holder h, int position) {
        Row row = rows.get(position); EmployeeEntity e = row.employee;
        h.name.setText(e.getName());
        h.avatar.setText(initials(e.getName()));
        int[] tints = {0xFFE3F0E7, 0xFFF3EAD8, 0xFFEFEAE0};
        int[] inks = {0xFF0A5530, 0xFF7A5F22, 0xFF59544C};
        int tint = tints[position % tints.length];
        GradientDrawable avatarBg = new GradientDrawable(); avatarBg.setColor(tint); avatarBg.setShape(GradientDrawable.OVAL);
        h.avatar.setBackground(avatarBg); h.avatar.setTextColor(inks[position % inks.length]);
        String statusText;
        int dotColor;
        if ("PRESENT".equals(row.state)) { statusText = "on site"; dotColor = 0xFF0E6B3C; }
        else if ("ABSENT_LEAVE".equals(row.state)) { statusText = "on leave"; dotColor = 0xFFC9A227; }
        else if ("OFF".equals(row.state) || "ABSENT_UNAUTHORISED".equals(row.state)) { statusText = "off today"; dotColor = 0xFFC9C2B4; }
        else { statusText = "scheduled"; dotColor = 0xFFC9C2B4; }
        String role = e.getRole() == null || e.getRole().trim().isEmpty() ? "Employee" : e.getRole();
        h.subline.setText(tablet ? role : role + " · " + statusText);
        if (h.dot != null) {
            GradientDrawable dot = new GradientDrawable(); dot.setColor(dotColor); dot.setShape(GradientDrawable.OVAL); h.dot.setBackground(dot);
            h.dot.setVisibility(tablet ? View.GONE : View.VISIBLE);
        }
        if (tablet) {
            boolean onSite = "PRESENT".equals(row.state);
            boolean onLeave = "ABSENT_LEAVE".equals(row.state);
            h.value.setText(onSite ? "ON SITE" : onLeave ? "ON LEAVE" : "OFF TODAY");
            h.value.setTextColor(onSite ? 0xFF0A5530 : 0xFF6B675F);
            GradientDrawable tag = new GradientDrawable();
            tag.setColor(onSite ? 0xFFE3F0E7 : onLeave ? 0xFFF3EAD8 : 0xFFEFEAE0);
            tag.setCornerRadius(h.itemView.getResources().getDisplayMetrics().density * 999);
            h.value.setBackground(tag);
            h.caption.setText(onSite
                    ? row.attendance != null && row.attendance.getRecordedAt() > 0
                    ? "Checked in at " + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(row.attendance.getRecordedAt()))
                    : "Checked in"
                    : onLeave ? row.hasApprovedLeave ? "Approved leave" : "On leave"
                    : "No check-in yet today");
            GradientDrawable selection = new GradientDrawable();
            selection.setColor(e.getEmployeeId().equals(selectedEmployeeId) ? 0xFFE3F0E7 : Color.TRANSPARENT);
            selection.setCornerRadius(h.itemView.getResources().getDisplayMetrics().density * 16);
            h.itemView.setBackground(selection);
        } else if ("PRESENT".equals(row.state) && row.attendance != null && row.attendance.getRecordedAt() > 0) {
            h.value.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(row.attendance.getRecordedAt())));
            h.caption.setText("Checked in");
        } else if ("ABSENT_LEAVE".equals(row.state)) {
            h.value.setText("Leave"); h.caption.setText(row.hasApprovedLeave ? "Approved leave" : "On leave");
        } else if ("OFF".equals(row.state) || "ABSENT_UNAUTHORISED".equals(row.state)) {
            h.value.setText("Off"); h.caption.setText("ABSENT_UNAUTHORISED".equals(row.state) ? "Absent" : "Rest day");
        } else {
            h.value.setText("—"); h.caption.setText("Not recorded");
        }
        h.itemView.setOnClickListener(v -> { if (tablet) setSelectedEmployeeId(e.getEmployeeId()); if (listener != null) listener.onEmployeeSelected(e); });
    }
    @Override public int getItemCount() { return rows.size(); }
    private static String initials(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String[] parts = name.trim().split("\\s+");
        return parts.length == 1 ? parts[0].substring(0, 1).toUpperCase(Locale.ROOT)
                : (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase(Locale.ROOT);
    }
    static class Holder extends RecyclerView.ViewHolder {
        TextView avatar, name, subline, value, caption; View dot;
        Holder(View v) { super(v); avatar=v.findViewById(R.id.employeeAvatar); name=v.findViewById(R.id.employeeName); subline=v.findViewById(R.id.employeeSubline); value=v.findViewById(R.id.employeeTodayValue); caption=v.findViewById(R.id.employeeTodayCaption); dot=v.findViewById(R.id.employeeStatusDot); }
    }
}
