package com.afrinuts.farmos.ui.plant;

import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Stage 2 override requires an explicit reason. Cancelling leaves all bins untouched. */
public final class StagingReleaseGateDialog extends FarmDialogFragment {
    static final String RESULT="staging_release_override";
    static StagingReleaseGateDialog newInstance(String batch,String bins){
        StagingReleaseGateDialog dialog=new StagingReleaseGateDialog();
        Bundle args=new Bundle();args.putString("batch",batch);args.putString("bins",bins);
        dialog.setArguments(args);return dialog;
    }
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        LinearLayout content=new LinearLayout(requireContext());content.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(requireContext());title.setText("Release staging pallets first");
        content.addView(title);
        TextView warning=new TextView(requireContext());warning.setText("Still occupied: "+requireArguments().getString("bins")+"\nRelease them first or enter an override reason.");
        warning.setTextColor(0xFF59544C);warning.setTextSize(15);warning.setPadding(dp(14),dp(12),dp(14),dp(12));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xFFF6F1E7);bg.setCornerRadius(dp(16));warning.setBackground(bg);
        LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,-2);wp.topMargin=dp(16);content.addView(warning,wp);
        TextView label=new TextView(requireContext());label.setText("Reason (required for override)");label.setTextSize(14);label.setTextColor(0xFF3D3A35);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(16);content.addView(label,lp);
        EditText reason=new EditText(requireContext());reason.setSingleLine(false);reason.setMinLines(3);
        reason.setGravity(Gravity.TOP|Gravity.START);reason.setHint("Why are you overriding?");
        content.addView(reason,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(requireContext());actions.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel=new Button(requireContext());cancel.setText("Cancel · release first");
        Button confirm=new Button(requireContext());confirm.setText("Confirm override");
        actions.addView(cancel,new LinearLayout.LayoutParams(0,dp(60),1));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(60),1);cp.leftMargin=dp(12);actions.addView(confirm,cp);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(16);content.addView(actions,ap);
        cancel.setOnClickListener(v->dismiss());
        confirm.setOnClickListener(v->{
            String value=reason.getText().toString().trim();
            if(value.isEmpty()){reason.setError("A reason is required");return;}
            Bundle result=new Bundle();result.putString("batch",requireArguments().getString("batch"));result.putString("reason",value);
            getParentFragmentManager().setFragmentResult(RESULT,result);dismiss();
        });
        return new MaterialAlertDialogBuilder(requireContext()).setView(content).create();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
