package com.afrinuts.farmos.ui.users;

import android.app.Dialog;
import android.os.Bundle;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.FragmentManager;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.function.IntConsumer;

public final class ProcessingStageChoiceDialog extends FarmDialogFragment {
    private static final String[] STAGES = {"No stage assigned", "1 · Intake / storage", "2 · Calibration",
            "3 · Steaming / roasting", "4 · Shelling / cutting", "5 · Borma drying",
            "6 · Humidification", "7 · Peeling", "8 · Grading / colour sorting", "9 · Packing / metal detection"};
    private IntConsumer listener;
    static void show(FragmentManager manager, Integer selected, IntConsumer listener) {
        ProcessingStageChoiceDialog dialog = new ProcessingStageChoiceDialog();
        Bundle args = new Bundle(); args.putInt("selected", selected == null ? 0 : selected);
        dialog.setArguments(args); dialog.listener = listener; dialog.show(manager, "processing-stage-choice");
    }
    @Override protected int pinnedHeaderChildCount() { return 1; }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));
        if(stroke!=0)d.setStroke(dp(1),stroke); return d;
    }
    private android.graphics.drawable.Drawable radio(boolean selected) {
        GradientDrawable ring=shape(0x00000000,99,selected?0xffffffff:0xff59544c);
        if(!selected)return ring;
        GradientDrawable dot=shape(0xffffffff,99,0);
        LayerDrawable layers=new LayerDrawable(new android.graphics.drawable.Drawable[]{ring,dot});
        layers.setLayerInset(1,dp(6),dp(6),dp(6),dp(6));return layers;
    }
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        Context c=requireContext(); LinearLayout body=new LinearLayout(c);body.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(c);title.setText("Assign processing stage");title.setPadding(0,0,dp(44),dp(22));
        body.addView(title,new LinearLayout.LayoutParams(-1,-2));
        int selected=requireArguments().getInt("selected");
        for(int i=0;i<STAGES.length;i++){
            final int index=i;boolean active=i==selected;
            TextView choice=new TextView(c);choice.setText(STAGES[i]);choice.setTextSize(15);
            choice.setTypeface(ResourcesCompat.getFont(c,R.font.manrope_medium));
            choice.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);choice.setMinHeight(dp(50));
            choice.setPadding(dp(14),dp(8),dp(12),dp(8));choice.setCompoundDrawablePadding(dp(12));
            android.graphics.drawable.Drawable icon=radio(active);icon.setBounds(0,0,dp(20),dp(20));
            choice.setCompoundDrawables(icon,null,null,null);
            choice.setTextColor(active?0xffffffff:0xff1c1b1a);
            choice.setBackground(shape(active?0xff0e6b3c:0xfff6f1e7,12,active?0:0xffe9e1cf));
            choice.setAccessibilityDelegate(new View.AccessibilityDelegate(){
                @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                    super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName("android.widget.RadioButton");info.setCheckable(true);info.setChecked(active);
                }
            });
            choice.setOnClickListener(v->{if(listener!=null)listener.accept(index);dismiss();});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(4);body.addView(choice,lp);
        }
        return new MaterialAlertDialogBuilder(c).setView(body).create();
    }
}
