package com.afrinuts.farmos.ui.plant;

import android.app.Dialog;
import android.os.Bundle;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.Calendar;

public final class StageDateDialog extends FarmDialogFragment {
    static final String RESULT="stage_date_selected";
    static StageDateDialog newInstance(long date){
        StageDateDialog dialog=new StageDateDialog();
        Bundle args=new Bundle();args.putLong("date",date);dialog.setArguments(args);return dialog;
    }
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        Calendar date=Calendar.getInstance();date.setTimeInMillis(requireArguments().getLong("date"));
        LinearLayout body=new LinearLayout(requireContext());body.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(requireContext());title.setText("Stage date");body.addView(title);
        DatePicker picker=new DatePicker(requireContext());
        picker.init(date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH),null);
        body.addView(picker,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(requireContext());actions.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel=new Button(requireContext());cancel.setText("Cancel");
        Button confirm=new Button(requireContext());confirm.setText("Set date");
        int gap=Math.round(12*getResources().getDisplayMetrics().density);
        actions.addView(cancel,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-1,1);right.leftMargin=gap;actions.addView(confirm,right);
        LinearLayout.LayoutParams row=new LinearLayout.LayoutParams(-1,Math.round(60*getResources().getDisplayMetrics().density));row.topMargin=gap;body.addView(actions,row);
        cancel.setOnClickListener(v->dismiss());
        confirm.setOnClickListener(v->{
            Calendar selected=Calendar.getInstance();selected.set(picker.getYear(),picker.getMonth(),picker.getDayOfMonth(),12,0,0);
            Bundle result=new Bundle();result.putLong("date",selected.getTimeInMillis());
            getParentFragmentManager().setFragmentResult(RESULT,result);dismiss();
        });
        return new MaterialAlertDialogBuilder(requireContext()).setView(body).create();
    }
}
