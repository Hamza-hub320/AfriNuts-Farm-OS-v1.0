package com.afrinuts.farmos.ui.compliance;

import android.app.Dialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import com.afrinuts.farmos.data.repository.OrganicInputRepository;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.afrinuts.farmos.utils.OrganicInputDeletionPolicy;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

public class ConfirmOrganicInputDeletionDialog extends FarmDialogFragment {
    private static final String ARG_ID = "input_id";
    private static final String ARG_FARM = "farm_id";
    private static final String ARG_SUMMARY = "summary";
    private EditText reason;
    private TextInputLayout reasonLayout;
    private MaterialButton deleteButton;
    private OnDeletedListener listener;

    public interface OnDeletedListener { void onDeleted(); }

    public static ConfirmOrganicInputDeletionDialog newInstance(String inputId, long farmId, String summary) {
        ConfirmOrganicInputDeletionDialog dialog = new ConfirmOrganicInputDeletionDialog();
        Bundle args = new Bundle();
        args.putString(ARG_ID, inputId);
        args.putLong(ARG_FARM, farmId);
        args.putString(ARG_SUMMARY, summary);
        dialog.setArguments(args);
        return dialog;
    }

    public void setOnDeletedListener(OnDeletedListener listener) { this.listener = listener; }

    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        Bundle args = requireArguments();
        LinearLayout body = new LinearLayout(requireContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(4), 0, dp(4), 0);

        TextView title = new TextView(requireContext());
        title.setText("Delete organic input?");
        title.setTextSize(22);
        title.setTextColor(0xff211f1d);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, 0, dp(48), dp(14));
        body.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView summary = new TextView(requireContext());
        summary.setText(args.getString(ARG_SUMMARY, "Organic input"));
        summary.setTextSize(15);
        summary.setTextColor(0xff302d28);
        summary.setPadding(dp(16), dp(14), dp(16), dp(14));
        android.graphics.drawable.GradientDrawable summaryBackground = new android.graphics.drawable.GradientDrawable();
        summaryBackground.setColor(0xfff5f0e5);
        summaryBackground.setCornerRadius(dp(16));
        summaryBackground.setStroke(dp(1), 0xffe8dec8);
        summary.setBackground(summaryBackground);
        body.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        TextView explanation = new TextView(requireContext());
        explanation.setText("This entry will be removed from the Organic record and totals. The deletion and reason remain in the audit trail.");
        explanation.setTextSize(14);
        explanation.setTextColor(0xff625d55);
        LinearLayout.LayoutParams explanationParams = new LinearLayout.LayoutParams(-1, -2);
        explanationParams.topMargin = dp(14);
        body.addView(explanation, explanationParams);

        TextView reasonLabel = new TextView(requireContext());
        reasonLabel.setText("Reason (required)");
        reasonLabel.setTextSize(14);
        reasonLabel.setTextColor(0xff48443e);
        reasonLabel.setTypeface(reasonLabel.getTypeface(), android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-1, -2);
        labelParams.topMargin = dp(18);
        labelParams.bottomMargin = dp(6);
        body.addView(reasonLabel, labelParams);

        reasonLayout = new TextInputLayout(requireContext());
        reasonLayout.setHint("Type why this input is being deleted");
        reason = new EditText(requireContext());
        reason.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        reason.setMinLines(2);
        reason.setMaxLines(4);
        reason.setGravity(Gravity.TOP | Gravity.START);
        reason.setPadding(dp(14), dp(12), dp(14), dp(12));
        android.graphics.drawable.GradientDrawable inputBackground = new android.graphics.drawable.GradientDrawable();
        inputBackground.setColor(0xfff5f0e5);
        inputBackground.setCornerRadius(dp(16));
        inputBackground.setStroke(dp(1), 0xffe8dec8);
        reason.setBackground(inputBackground);
        reasonLayout.addView(reason, new TextInputLayout.LayoutParams(-1, -2));
        body.addView(reasonLayout, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = new LinearLayout(requireContext());
        actions.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton cancel = new MaterialButton(requireContext());
        cancel.setText("Cancel");
        cancel.setAllCaps(false);
        cancel.setTextColor(0xff211f1d);
        cancel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xfff2ead8));
        cancel.setCornerRadius(dp(28));
        deleteButton = new MaterialButton(requireContext());
        deleteButton.setText("Delete input");
        deleteButton.setAllCaps(false);
        deleteButton.setTextColor(0xffb3402a);
        deleteButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xfff8e4dd));
        deleteButton.setCornerRadius(dp(28));
        actions.addView(cancel, new LinearLayout.LayoutParams(0, dp(56), 1));
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0, dp(56), 1);
        deleteParams.leftMargin = dp(10);
        actions.addView(deleteButton, deleteParams);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = dp(20);
        body.addView(actions, actionsParams);
        cancel.setOnClickListener(v -> dismiss());
        deleteButton.setOnClickListener(v -> delete(args.getString(ARG_ID), args.getLong(ARG_FARM)));

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext()).setView(body).create();
        dialog.setCanceledOnTouchOutside(true);
        return dialog;
    }

    @Override protected int pinnedHeaderChildCount() { return 1; }
    @Override protected boolean shouldSeparateSheetActions() { return true; }
    @Override protected int maxSheetBodyHeightDp() { return 520; }

    private void delete(String inputId, long farmId) {
        reasonLayout.setError(null);
        String typedReason = reason.getText() == null ? "" : reason.getText().toString().trim();
        String validationError = OrganicInputDeletionPolicy.reasonError(typedReason);
        if (validationError != null) {
            reasonLayout.setError(validationError);
            return;
        }
        deleteButton.setEnabled(false);
        deleteButton.setText("Deleting…");
        OrganicInputEntity reference = new OrganicInputEntity();
        reference.setInputId(inputId);
        reference.setFarmId(farmId);
        new OrganicInputRepository(requireContext(), farmId).deleteOrganicInput(reference, typedReason,
                new OrganicInputRepository.RepositoryCallback<Boolean>() {
                    @Override public void onSuccess(Boolean deleted) {
                        if (!isAdded()) return;
                        Toast.makeText(requireContext(), "Input deleted", Toast.LENGTH_SHORT).show();
                        if (listener != null) listener.onDeleted();
                        dismiss();
                    }
                    @Override public void onError(String error) {
                        if (!isAdded()) return;
                        reasonLayout.setError(error);
                        deleteButton.setEnabled(true);
                        deleteButton.setText("Delete input");
                    }
                });
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
