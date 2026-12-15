package com.afrinuts.farmos.ui.plant;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;

import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.afrinuts.farmos.utils.SessionManager;

import java.text.NumberFormat;
import java.util.Locale;

/** FIFO override sheet using the shared Farm dialog layout and scroll behavior. */
public final class FifoOverrideDialog extends FarmDialogFragment {
    interface Listener { void onConfirm(String reason); }

    @Override protected boolean shouldSeparateSheetActions() { return false; }
    @Override protected int maxSheetBodyHeightDp() { return 560; }

    private static final String ARG_DISPATCH = "dispatch";
    private static final String ARG_PICKED = "picked";
    private static final String ARG_GRADE = "grade";
    private static final String ARG_WEIGHT = "weight";
    private static final String ARG_OLDEST = "oldest";
    private static final String ARG_OLDEST_WEIGHT = "oldest_weight";
    private static final String ARG_OLDEST_DATE = "oldest_date";
    private Listener listener;

    static void show(android.app.Activity host, QualityBatchEntity picked, QualityBatchEntity oldest, Listener listener) {
        if (!(host instanceof FragmentActivity)) return;
        show(host,picked,oldest,false,listener);
    }
    static void show(android.app.Activity host, QualityBatchEntity picked, QualityBatchEntity oldest, boolean dispatch, Listener listener) {
        if (!(host instanceof FragmentActivity)) return;
        FragmentActivity activity = (FragmentActivity) host;
        FifoOverrideDialog dialog = new FifoOverrideDialog();
        Bundle args = new Bundle();
        args.putBoolean(ARG_DISPATCH, dispatch);
        args.putString(ARG_PICKED, picked.getBatchNumber());
        args.putString(ARG_GRADE, BatchGradeDisplay.quality(picked));
        args.putDouble(ARG_WEIGHT, picked.getWeightKg());
        args.putString(ARG_OLDEST, oldest.getBatchNumber());
        args.putDouble(ARG_OLDEST_WEIGHT, oldest.getWeightKg());
        args.putLong(ARG_OLDEST_DATE, oldest.getProcessingDate());
        dialog.setArguments(args);
        dialog.listener = listener;
        dialog.setRetainInstance(true);
        dialog.show(activity.getSupportFragmentManager(), "fifo_override");
    }

    @NonNull @Override public android.app.Dialog onCreateDialog(@Nullable Bundle state) {
        Bundle args = requireArguments();
        String picked = args.getString(ARG_PICKED, "—");
        String grade = args.getString(ARG_GRADE, "—");
        String oldest = args.getString(ARG_OLDEST, "—");
        double weight = args.getDouble(ARG_WEIGHT);
        double oldestWeight = args.getDouble(ARG_OLDEST_WEIGHT);
        long oldestDate = args.getLong(ARG_OLDEST_DATE);
        SessionManager session = new SessionManager(requireContext());

        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(0), dp(0), dp(0), dp(0));
        TextView title = text("FIFO override", 20, 0xFF1C1B1A, true);
        content.addView(title);
        TextView supervisor = text("Supervisor: " + session.getUserName(), 14, 0xFF59544C, true);
        LinearLayout.LayoutParams supervisorParams = new LinearLayout.LayoutParams(-1, -2);
        supervisorParams.topMargin = dp(8);
        content.addView(supervisor, supervisorParams);

        LinearLayout fields = new LinearLayout(requireContext());
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(2), dp(2), dp(2), dp(8));
        TextView warning = text("Not the oldest lot. " + picked + (args.getBoolean(ARG_DISPATCH) ? " goes to dispatch before " : " goes to processing before ") + oldest + ", the oldest lot in store.", 15, 0xFF604711, true);
        warning.setPadding(dp(14), dp(12), dp(14), dp(12));
        warning.setBackground(round(0xFFF7ECCE, 20));
        fields.addView(warning, margins(-1, -2, 0, 0, 0, 18));

        fieldLabel(fields, args.getBoolean(ARG_DISPATCH) ? "Lot to dispatch" : "Lot to process");
        displayField(fields, picked + " · " + grade + " · " + kg(weight));
        fieldLabel(fields, "Oldest lot it jumps");
        displayField(fields, oldest + " · " + kg(oldestWeight) + " · " + age(oldestDate));
        SpannableString reasonLabelText = new SpannableString("Reason (required)");
        reasonLabelText.setSpan(new ForegroundColorSpan(0xFFB3402A), 7, reasonLabelText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView reasonLabel = text(reasonLabelText, 14, 0xFF3D3A35, true);
        fields.addView(reasonLabel, margins(-1, -2, 0, 16, 0, 6));
        EditText reason = new EditText(requireContext());
        reason.setSingleLine(false);
        reason.setMinLines(3);
        reason.setGravity(Gravity.TOP | Gravity.START);
        reason.setTextSize(15);
        reason.setHint("Why is this lot going first?");
        reason.setPadding(dp(14), dp(12), dp(14), dp(12));
        reason.setBackground(round(0xFFF6F1E7, 16));
        reason.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        fields.addView(reason, new LinearLayout.LayoutParams(-1, dp(96)));
        TextView audit = text("The reason and the pick are written to the audit trail.", 14, 0xFF8C877D, false);
        fields.addView(audit, margins(-1, -2, 0, 10, 0, 0));

        LinearLayout actions = new LinearLayout(requireContext());
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel = action("Cancel", false);
        Button confirm = action("Confirm override", true);
        confirm.setEnabled(false);
        confirm.setAlpha(0.45f);
        reason.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                boolean enabled = !TextUtils.isEmpty(text == null ? "" : text.toString().trim());
                confirm.setEnabled(enabled);
                confirm.setAlpha(enabled ? 1f : 0.45f);
            }
            @Override public void afterTextChanged(android.text.Editable editable) { }
        });
        actions.addView(cancel, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(0, -1, 1);
        confirmParams.leftMargin = dp(12);
        actions.addView(confirm, confirmParams);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, dp(60));
        actionsParams.topMargin = dp(12);
        fields.addView(actions, actionsParams);
        cancel.setOnClickListener(v -> dismiss());
        confirm.setOnClickListener(v -> {
            String value = reason.getText().toString().trim();
            if (TextUtils.isEmpty(value)) {
                reason.setError("A reason is required");
                reason.requestFocus();
                return;
            }
            if (listener != null) listener.onConfirm(value);
            dismiss();
        });
        content.addView(fields, new LinearLayout.LayoutParams(-1, -2));
        reason.clearFocus();
        content.setFocusableInTouchMode(true);
        content.requestFocus();
        return new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext()).setView(content).create();
    }

    private void fieldLabel(LinearLayout parent, String label) {
        parent.addView(text(label, 14, 0xFF3D3A35, true), margins(-1, -2, 0, 14, 0, 6));
    }

    private void displayField(LinearLayout parent, String value) {
        TextView field = text(value, 15, 0xFF1C1B1A, false);
        field.setPadding(dp(14), dp(12), dp(14), dp(12));
        field.setBackground(round(0xFFF6F1E7, 16));
        parent.addView(field, new LinearLayout.LayoutParams(-1, -2));
    }

    private Button action(String label, boolean primary) {
        Button button = new Button(requireContext());
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(primary ? 0xFFFFFFFF : 0xFF1C1B1A);
        button.setBackground(round(primary ? 0xFF0E6B3C : 0xFFF3EAD8, 999));
        button.setStateListAnimator(null);
        button.setElevation(0);
        return button;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView text = new TextView(requireContext());
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        text.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return text;
    }

    private TextView text(CharSequence value, int size, int color, boolean bold) {
        TextView text = text("", size, color, bold);
        text.setText(value);
        return text;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private LinearLayout.LayoutParams margins(int width, int height, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private String kg(double value) {
        return NumberFormat.getIntegerInstance(Locale.US).format(Math.round(value)) + " kg";
    }

    private String age(long date) {
        long days = Math.max(0, (System.currentTimeMillis() - date) / 86400000L);
        return days + (days == 1 ? " day" : " days");
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
