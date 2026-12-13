package com.afrinuts.farmos.ui.plant;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/** Farm-sheet corrective-action form for held finished kernel lots. */
public final class CorrectiveActionDialog extends FarmDialogFragment {
    private static final String ARG_BATCH = "batch_number";
    private static final String ARG_ACTION_INDEX = "action_index";
    private static final String ARG_DATE = "date";
    private static final String ARG_OPERATOR = "operator";

    public interface OnSaveActionListener {
        void onSaveAction(String action, String date, String operator, String note, Runnable onSaved);
    }

    private OnSaveActionListener listener;

    public static CorrectiveActionDialog newInstance(String batchNumber, int actionIndex,
                                                      String date, String operator) {
        CorrectiveActionDialog dialog = new CorrectiveActionDialog();
        Bundle args = new Bundle();
        args.putString(ARG_BATCH, batchNumber);
        args.putInt(ARG_ACTION_INDEX, actionIndex);
        args.putString(ARG_DATE, date);
        args.putString(ARG_OPERATOR, operator);
        dialog.setArguments(args);
        return dialog;
    }

    public void setOnSaveActionListener(OnSaveActionListener listener) {
        this.listener = listener;
    }

    @Override protected boolean shouldScrollSheetBody() {
        return false;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        View content = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_corrective_action, null, false);
        Bundle args = getArguments() == null ? Bundle.EMPTY : getArguments();

        TextView context = content.findViewById(R.id.tvCorrectiveActionContext);
        context.setText(args.getString(ARG_BATCH, "") + " · Kernel QC");

        Spinner action = content.findViewById(R.id.spCorrectiveActionType);
        String[] choices = {"Re-dry", "Re-sort", "Re-run detection", "Other"};
        action.setAdapter(new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, choices));
        action.setSelection(Math.max(0, Math.min(args.getInt(ARG_ACTION_INDEX), choices.length - 1)));

        TextInputEditText date = content.findViewById(R.id.etCorrectiveActionDate);
        TextInputEditText operator = content.findViewById(R.id.etCorrectiveActionOperator);
        TextInputEditText note = content.findViewById(R.id.etCorrectiveActionNote);
        TextInputLayout noteLayout = content.findViewById(R.id.tilCorrectiveActionNote);
        date.setText(args.getString(ARG_DATE, ""));
        operator.setText(args.getString(ARG_OPERATOR, ""));
        note.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s.length() > 0) noteLayout.setError(null);
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });

        Button cancel = content.findViewById(R.id.btnCancelCorrectiveAction);
        Button save = content.findViewById(R.id.btnSaveCorrectiveAction);
        cancel.setOnClickListener(v -> dismiss());
        save.setOnClickListener(v -> {
            String noteValue = note.getText() == null ? "" : note.getText().toString().trim();
            if (noteValue.isEmpty()) {
                noteLayout.setError("Required");
                return;
            }
            if (listener == null) return;
            listener.onSaveAction(String.valueOf(action.getSelectedItem()),
                    text(date), text(operator), noteValue, this::dismiss);
        });

        return new MaterialAlertDialogBuilder(requireContext()).setView(content).create();
    }

    private String text(TextInputEditText field) {
        return field.getText() == null ? "" : field.getText().toString().trim();
    }
}
