package com.afrinuts.farmos.ui.plant;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Button;
import com.afrinuts.farmos.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import android.widget.LinearLayout;

/** Requires a reason before a newer RCN lot can jump an older one in the processing queue. */
final class FifoOverrideDialog {
    interface Listener { void onConfirm(String reason); }
    static void show(Context context, String pickedLot, String oldestLot, Listener listener) {
        android.view.View content = LayoutInflater.from(context).inflate(R.layout.dialog_fifo_override, null, false);
        TextView message = content.findViewById(R.id.fifoOverrideMessage);
        message.setText("You are sending " + pickedLot + " ahead of the oldest available lot, " + oldestLot + ". Add a reason to record this FIFO override.");
        EditText reason = content.findViewById(R.id.fifoOverrideReason);
        TextView title = new TextView(context);
        title.setText("FIFO override"); title.setTextSize(20); title.setTextColor(0xFF1C1B1A); title.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout root = new LinearLayout(context); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(context,24),dp(context,12),dp(context,24),dp(context,24)); root.setBackgroundColor(0xFFFFFCF5); root.addView(title);
        root.addView(content);
        LinearLayout actions = new LinearLayout(context); actions.setOrientation(LinearLayout.HORIZONTAL); LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1,dp(context,52)); actionParams.topMargin=dp(context,20); root.addView(actions,actionParams);
        Button cancel = new Button(context); cancel.setText("Cancel"); cancel.setAllCaps(false); cancel.setTextColor(0xFF1C1B1A); cancel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFF3EAD8)); actions.addView(cancel,new LinearLayout.LayoutParams(0,-1,1));
        Button confirm = new Button(context); confirm.setText("Confirm"); confirm.setAllCaps(false); confirm.setTextColor(0xFFFFFFFF); confirm.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF0E6B3C)); LinearLayout.LayoutParams confirmParams=new LinearLayout.LayoutParams(0,-1,1);confirmParams.leftMargin=dp(context,12);actions.addView(confirm,confirmParams);
        BottomSheetDialog dialog = new BottomSheetDialog(context); dialog.setContentView(root);
        dialog.setOnShowListener(ignored -> {
            confirm.setEnabled(false);
            reason.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { confirm.setEnabled(!TextUtils.isEmpty(s.toString().trim())); }
                @Override public void afterTextChanged(android.text.Editable s) { }
            });
            confirm.setOnClickListener(v -> {
                String value = reason.getText().toString().trim();
                if (value.isEmpty()) return;
                listener.onConfirm(value);
                dialog.dismiss();
            });
        });
        cancel.setOnClickListener(v -> dialog.dismiss()); dialog.show();
    }
    private static int dp(Context c,int value){return (int)(value*c.getResources().getDisplayMetrics().density+.5f);}
}
