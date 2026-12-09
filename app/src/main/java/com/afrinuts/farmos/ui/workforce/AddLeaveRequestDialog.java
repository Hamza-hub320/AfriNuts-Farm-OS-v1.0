package com.afrinuts.farmos.ui.workforce;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.DialogFragment;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.ui.farm.FarmHubActivity;
import com.afrinuts.farmos.utils.NetworkUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Adds a leave request through the portal's authenticated workforce endpoint. */
public class AddLeaveRequestDialog extends DialogFragment {
    private static final int INK = 0xFF1C1B1A;
    private static final int MUTED = 0xFF59544C;
    private static final int CREAM = 0xFFF6F1E7;
    private static final int SAND = 0xFFF3EAD8;
    private static final int BORDER = 0xFFE9E1CF;
    private static final int GREEN = 0xFF0E6B3C;
    private static final ExecutorService DB_EXECUTOR = Executors.newSingleThreadExecutor();

    private final List<EmployeeEntity> employees = new ArrayList<>();
    private AppDatabase database;
    private TextInputLayout employeeLayout;
    private TextInputLayout typeLayout;
    private TextInputLayout startLayout;
    private TextInputLayout endLayout;
    private TextInputLayout reasonLayout;
    private MaterialAutoCompleteTextView employeeInput;
    private MaterialAutoCompleteTextView typeInput;
    private TextInputEditText startInput;
    private TextInputEditText endInput;
    private TextInputEditText reasonInput;
    private TextView saveButton;
    private View dialogRoot;
    private ScrollView fieldsScroll;
    private EmployeeEntity selectedEmployee;
    private String leaveType = "ANNUAL";
    private String startDate = "";
    private String endDate = "";

    public static AddLeaveRequestDialog newInstance() {
        return new AddLeaveRequestDialog();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        database = AppDatabase.getInstance(requireContext());
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_leave_request, null, false);
        dialogRoot = view;
        fieldsScroll = view.findViewById(R.id.leaveFieldsScroll);
        bindViews(view);
        setupDropdowns();
        setupDates();
        setupButtons(view);
        loadEmployees();

        Dialog dialog = new Dialog(requireContext());
        dialog.setContentView(view);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setCancelable(true);
        styleSheet(view);
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog == null || dialog.getWindow() == null) return;
        float density = requireContext().getResources().getDisplayMetrics().density;
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams params = window.getAttributes();
        params.dimAmount = .48f;
        int widthDp = requireContext().getResources().getConfiguration().screenWidthDp;
        boolean tablet = widthDp >= 600;
        int screenWidth = requireContext().getResources().getDisplayMetrics().widthPixels;
        int width = tablet ? Math.min(dp(620, density), screenWidth - dp(48, density))
                : screenWidth - dp(32, density);
        if (tablet) {
            params.gravity = Gravity.CENTER;
            params.y = 0;
            if (dialogRoot != null) dialogRoot.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (fieldsScroll != null) fieldsScroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            window.setAttributes(params);
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        } else {
            params.gravity = Gravity.BOTTOM;
            params.y = dp(16, density);
            window.setAttributes(params);
            int availableHeight = requireContext().getResources().getDisplayMetrics().heightPixels - dp(32, density);
            window.setLayout(width, Math.min(availableHeight, dp(900, density)));
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.setCanceledOnTouchOutside(true);
    }

    private void bindViews(View view) {
        employeeLayout = view.findViewById(R.id.tilLeaveEmployee);
        typeLayout = view.findViewById(R.id.tilLeaveType);
        startLayout = view.findViewById(R.id.tilLeaveStartDate);
        endLayout = view.findViewById(R.id.tilLeaveEndDate);
        reasonLayout = view.findViewById(R.id.tilLeaveReason);
        employeeInput = view.findViewById(R.id.etLeaveEmployee);
        typeInput = view.findViewById(R.id.etLeaveType);
        startInput = view.findViewById(R.id.etLeaveStartDate);
        endInput = view.findViewById(R.id.etLeaveEndDate);
        reasonInput = view.findViewById(R.id.etLeaveReason);
        saveButton = view.findViewById(R.id.btnSubmitLeave);
    }

    private void setupDropdowns() {
        employeeInput.setThreshold(0);
        employeeInput.setOnClickListener(v -> employeeInput.showDropDown());
        employeeLayout.setEndIconOnClickListener(v -> employeeInput.showDropDown());
        employeeInput.setOnItemClickListener((parent, row, position, id) -> {
            EmployeeOption option = (EmployeeOption) parent.getItemAtPosition(position);
            selectedEmployee = option.employee;
            employeeInput.setText(option.employee.getName(), false);
            employeeLayout.setError(null);
            updateSaveEnabled();
        });

        typeInput.setThreshold(0);
        typeInput.setAdapter(new DarkTextAdapter(new String[]{"Annual", "Medical"}));
        typeInput.setText("Annual", false);
        typeInput.setOnClickListener(v -> typeInput.showDropDown());
        typeLayout.setEndIconOnClickListener(v -> typeInput.showDropDown());
        typeInput.setOnItemClickListener((parent, row, position, id) -> {
            leaveType = position == 0 ? "ANNUAL" : "MEDICAL";
            typeLayout.setError(null);
        });
    }

    private void setupDates() {
        startInput.setOnClickListener(v -> showDatePicker(true));
        endInput.setOnClickListener(v -> showDatePicker(false));
        startLayout.setEndIconOnClickListener(v -> showDatePicker(true));
        endLayout.setEndIconOnClickListener(v -> showDatePicker(false));
    }

    private void setupButtons(View view) {
        ImageButton close = view.findViewById(R.id.btnCloseLeaveDialog);
        TextView cancel = view.findViewById(R.id.btnCancelLeave);
        close.setBackground(rounded(CREAM, 999));
        close.setOnClickListener(v -> dismiss());
        cancel.setBackground(rounded(SAND, 999));
        cancel.setOnClickListener(v -> dismiss());
        saveButton.setBackground(rounded(GREEN, 999));
        saveButton.setEnabled(false);
        saveButton.setAlpha(.55f);
        saveButton.setOnClickListener(v -> submit());
    }

    private void styleSheet(View view) {
        view.setBackground(rounded(Color.WHITE, 28));
        view.setClipToOutline(true);
    }

    private void loadEmployees() {
        DB_EXECUTOR.execute(() -> {
            List<EmployeeEntity> loaded = new ArrayList<>();
            try {
                FarmEntity farm = database.farmDao().getFirstFarm();
                if (farm != null) {
                    List<EmployeeEntity> active = database.employeeDao().getActive(farm.getId());
                    if (active != null) loaded.addAll(active);
                }
            } catch (Exception ignored) { }
            List<EmployeeEntity> result = loaded;
            android.app.Activity host = getActivity();
            if (host == null || host.isFinishing()) return;
            host.runOnUiThread(() -> {
                if (!isAdded()) return;
                employees.clear();
                employees.addAll(result);
                List<EmployeeOption> options = new ArrayList<>();
                for (EmployeeEntity employee : employees) options.add(new EmployeeOption(employee));
                employeeInput.setAdapter(new EmployeeDropdownAdapter(options));
                if (employees.isEmpty()) employeeLayout.setError("No active employee records are available.");
            });
        });
    }

    private void showDatePicker(boolean choosingStart) {
        Calendar initial = Calendar.getInstance(farmTimeZone(), Locale.US);
        String existing = choosingStart ? startDate : endDate;
        if (!existing.isEmpty()) {
            Calendar parsed = parseDate(existing);
            if (parsed != null) initial = parsed;
        }
        DatePickerDialog picker = new DatePickerDialog(requireContext(), (datePicker, year, month, day) -> {
            Calendar selected = Calendar.getInstance(farmTimeZone(), Locale.US);
            selected.clear();
            selected.set(year, month, day);
            String value = isoDate(selected.getTime());
            if (choosingStart) {
                startDate = value;
                startInput.setText(value);
                startLayout.setError(null);
            } else {
                endDate = value;
                endInput.setText(value);
                endLayout.setError(null);
            }
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH));
        picker.show();
    }

    private void submit() {
        clearErrors();
        boolean valid = true;
        if (selectedEmployee == null) {
            employeeLayout.setError("Choose an active employee.");
            valid = false;
        }
        if (leaveType == null || (!"ANNUAL".equals(leaveType) && !"MEDICAL".equals(leaveType))) {
            typeLayout.setError("Choose Annual or Medical leave.");
            valid = false;
        }
        if (startDate.isEmpty()) {
            startLayout.setError("Choose a start date.");
            valid = false;
        }
        if (endDate.isEmpty()) {
            endLayout.setError("Choose an end date.");
            valid = false;
        }
        if (!valid) return;
        if (endDate.compareTo(startDate) < 0) {
            endLayout.setError("The end date must be on or after the start date.");
            return;
        }
        if ("ANNUAL".equals(leaveType) && daysFromFarmToday(startDate) < 3) {
            startLayout.setError("Annual leave needs at least 3 days' notice.");
            return;
        }
        if (!NetworkUtils.isConnected(requireContext())) {
            Toast.makeText(requireContext(), "You need to be online to add a leave request.", Toast.LENGTH_LONG).show();
            return;
        }

        saveButton.setEnabled(false);
        saveButton.setAlpha(.7f);
        saveButton.setText("Adding…");
        String employeeId = selectedEmployee.getEmployeeId();
        String employeeName = selectedEmployee.getName();
        String start = startDate;
        String end = endDate;
        String reason = reasonInput.getText() == null ? "" : reasonInput.getText().toString().trim();
        new PortalApiClient().addLeaveRequest(employeeId, leaveType, start, end, reason,
                new PortalApiClient.AddLeaveRequestCallback() {
                    @Override public void onSuccess(String leaveId, int workingDays) {
                        if (!isAdded()) return;
                        String displayStart = displayDate(start);
                        String displayEnd = displayDate(end);
                        Toast.makeText(requireContext(), "Leave added for " + employeeName + ", "
                                + displayStart + "–" + displayEnd + ", " + workingDays + " working days.",
                                Toast.LENGTH_LONG).show();
                        dismiss();
                        Intent intent = new Intent(requireContext(), FarmHubActivity.class);
                        intent.putExtra(FarmHubActivity.EXTRA_OPEN_EMPLOYEE_ID, employeeId);
                        startActivity(intent);
                    }

                    @Override public void onError(String message) {
                        if (!isAdded()) return;
                        saveButton.setEnabled(true);
                        saveButton.setAlpha(1f);
                        saveButton.setText("Add leave request");
                        handleServerError(message);
                    }
                });
    }

    private void handleServerError(String code) {
        String message = readableError(code);
        if ("annual_leave_requires_3_days_notice".equals(code)) startLayout.setError(message);
        else if ("annual_balance_exceeded".equals(code)) employeeLayout.setError(message);
        else if ("employee_not_found".equals(code) || "employee_not_active".equals(code)) employeeLayout.setError(message);
        else if ("leave_type_invalid".equals(code)) typeLayout.setError(message);
        else if ("leave_date_invalid".equals(code) || "leave_date_order_invalid".equals(code)) {
            startLayout.setError(message);
            endLayout.setError(message);
        } else if ("leave_reason_invalid".equals(code)) reasonLayout.setError(message);
        else Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
    }

    private String readableError(String code) {
        if (code == null) return "Could not add the leave request. Please retry.";
        switch (code) {
            case "annual_leave_requires_3_days_notice": return "Annual leave needs at least 3 days' notice.";
            case "annual_balance_exceeded": return "This leave exceeds the employee's remaining annual balance.";
            case "leave_add_requires_hr_ceo_owner": return "Only HR, the CEO, or the Owner can add a leave request.";
            case "employee_not_found": return "That employee could not be found.";
            case "employee_not_active": return "That employee is not active.";
            case "leave_date_invalid":
            case "leave_date_order_invalid": return "Check the start and end dates.";
            case "medical_approval_requires_ceo_owner": return "Medical leave over 3 working days needs the CEO or Owner.";
            case "annual_approval_requires_ceo_owner":
            case "director_annual_approval_requires_ceo_owner": return "This leave needs the CEO or Owner.";
            case "manager_approval_required": return "This leave needs the area manager.";
            case "leave_type_invalid": return "Choose Annual or Medical leave.";
            case "leave_reason_invalid": return "Check the reason.";
            default: return code;
        }
    }

    private void clearErrors() {
        employeeLayout.setError(null);
        typeLayout.setError(null);
        startLayout.setError(null);
        endLayout.setError(null);
        reasonLayout.setError(null);
    }

    private void updateSaveEnabled() {
        boolean enabled = selectedEmployee != null;
        saveButton.setEnabled(enabled);
        saveButton.setAlpha(enabled ? 1f : .55f);
    }

    private int daysFromFarmToday(String value) {
        Calendar target = parseDate(value);
        if (target == null) return -1;
        Calendar today = Calendar.getInstance(farmTimeZone(), Locale.US);
        clearTime(today);
        return (int) ((target.getTimeInMillis() - today.getTimeInMillis()) / 86400000L);
    }

    @Nullable
    private Calendar parseDate(String value) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            format.setLenient(false);
            format.setTimeZone(farmTimeZone());
            Date date = format.parse(value);
            Calendar result = Calendar.getInstance(farmTimeZone(), Locale.US);
            result.setTime(date);
            clearTime(result);
            return result;
        } catch (ParseException | NullPointerException ignored) {
            return null;
        }
    }

    private String isoDate(Date date) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        format.setTimeZone(farmTimeZone());
        return format.format(date);
    }

    private String displayDate(String value) {
        Calendar parsed = parseDate(value);
        if (parsed == null) return value;
        SimpleDateFormat format = new SimpleDateFormat("d MMM yyyy", Locale.US);
        format.setTimeZone(farmTimeZone());
        return format.format(parsed.getTime());
    }

    private TimeZone farmTimeZone() { return TimeZone.getTimeZone("Africa/Abidjan"); }

    private void clearTime(Calendar calendar) {
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        float density = requireContext().getResources().getDisplayMetrics().density;
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp, density));
        return drawable;
    }

    private static int dp(int value, float density) { return Math.round(value * density); }

    private static final class EmployeeOption {
        final EmployeeEntity employee;
        EmployeeOption(EmployeeEntity employee) { this.employee = employee; }
        String displayName() { return employee.getName(); }
        String firstLine() {
            String role = employee.getRole() == null || employee.getRole().trim().isEmpty()
                    ? "No role" : employee.getRole().trim();
            return employee.getName() + " — " + role;
        }
        String secondLine() {
            String area = employee.getWorkArea() == null ? "" : employee.getWorkArea().trim();
            return employee.getEmployeeId() + " — " + area;
        }
        @Override public String toString() { return displayName(); }
    }

    private final class EmployeeDropdownAdapter extends ArrayAdapter<EmployeeOption> {
        EmployeeDropdownAdapter(List<EmployeeOption> options) {
            super(requireContext(), R.layout.item_employee_dropdown, options);
        }
        @NonNull @Override public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            TextView value = new TextView(requireContext());
            value.setText(getItem(position).displayName());
            value.setTextColor(INK);
            value.setTextSize(15);
            value.setTypeface(ResourcesCompat.getFont(requireContext(), R.font.manrope_semibold));
            value.setGravity(Gravity.CENTER_VERTICAL);
            value.setSingleLine(true);
            return value;
        }
        @NonNull @Override public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            View row = convertView;
            if (row == null) row = LayoutInflater.from(requireContext()).inflate(R.layout.item_employee_dropdown, parent, false);
            EmployeeOption option = getItem(position);
            TextView line1 = row.findViewById(R.id.employeeLine1);
            TextView line2 = row.findViewById(R.id.employeeLine2);
            line1.setText(option.firstLine());
            line1.setTextColor(INK);
            line1.setTypeface(ResourcesCompat.getFont(requireContext(), R.font.manrope_bold));
            line2.setText(option.secondLine());
            line2.setTextColor(MUTED);
            line2.setTypeface(ResourcesCompat.getFont(requireContext(), R.font.manrope_medium));
            return row;
        }
    }

    private final class DarkTextAdapter extends ArrayAdapter<String> {
        DarkTextAdapter(String[] values) { super(requireContext(), android.R.layout.simple_list_item_1, values); }
        @NonNull @Override public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            return textRow(position, parent);
        }
        @NonNull @Override public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            return textRow(position, parent);
        }
        private View textRow(int position, ViewGroup parent) {
            TextView row = new TextView(requireContext());
            row.setText(getItem(position));
            row.setTextColor(INK);
            row.setTextSize(15);
            row.setTypeface(ResourcesCompat.getFont(requireContext(), R.font.manrope_semibold));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16, getResources().getDisplayMetrics().density),
                    dp(12, getResources().getDisplayMetrics().density),
                    dp(16, getResources().getDisplayMetrics().density),
                    dp(12, getResources().getDisplayMetrics().density));
            return row;
        }
    }
}
