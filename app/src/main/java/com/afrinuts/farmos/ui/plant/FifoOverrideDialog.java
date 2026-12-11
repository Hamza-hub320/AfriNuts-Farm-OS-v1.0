package com.afrinuts.farmos.ui.plant;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Button;
import androidx.appcompat.app.AlertDialog;
import com.afrinuts.farmos.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Requires a reason before a newer RCN lot can jump an older one in the processing queue. */
final class FifoOverrideDialog {
    interface Listener { void onConfirm(String reason); }
    static void show(Context context, String pickedLot, String oldestLot, Listener listener) {
        android.view.View content = LayoutInflater.from(context).inflate(R.layout.dialog_fifo_override, null, false);
        TextView message = content.findViewById(R.id.fifoOverrideMessage);
        message.setText("You are sending " + pickedLot + " ahead of the oldest available lot, " + oldestLot + ". Add a reason to record this FIFO override.");
        EditText reason = content.findViewById(R.id.fifoOverrideReason);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("FIFO override")
                .setView(content)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Confirm", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirm.setEnabled(false);
            reason.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { confirm.setEnabled(!TextUtils.isEmpty(s.toString().trim())); }
                @Override public void afterTextChanged(android.text.Editable s) { }
            });
            confirm.setOnClickListener(v -> {
                String value = reason.getText().toString().trim();
                if (value.isEmpty()) return;
                dialog.dismiss();
                listener.onConfirm(value);
            });
        });
        dialog.show();
    }
}
