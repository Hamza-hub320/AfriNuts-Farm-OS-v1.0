package com.afrinuts.farmos.ui.plant;

import android.app.Dialog;
import android.os.Bundle;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import static com.afrinuts.farmos.ui.plant.MachineUi.*;

public final class DowntimeDeleteDialog extends FarmDialogFragment {
    DowntimeDeleteDialog withRecord(String id,long farm,int revision){
        Bundle b=new Bundle();b.putString("id",id);b.putLong("farm",farm);b.putInt("revision",revision);setArguments(b);return this;
    }
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        LinearLayout body=column(requireContext());
        TextView title=text(requireContext(),"Delete downtime?",20,INK,true);
        title.setPadding(0,0,dp(requireContext(),44),0);add(body,title,-1,-2,0);
        add(body,text(requireContext(),"This record will be removed from downtime totals. Its audit history will be retained.",15,MUTED,false),-1,-2,12);
        LinearLayout actions=row(requireContext());Button cancel=button(requireContext(),"Cancel",false),delete=button(requireContext(),"Delete",true);
        delete.setBackground(bg(requireContext(),RED,99,0));weight(actions,cancel);gap(actions,12);weight(actions,delete);
        cancel.setOnClickListener(v->dismiss());delete.setOnClickListener(v->{
            if(getParentFragment() instanceof MachineDialog){
                ((MachineDialog)getParentFragment()).deleteRecord(requireArguments().getString("id"),requireArguments().getLong("farm"),requireArguments().getInt("revision"));
                dismiss();
            }
        });
        add(body,actions,-1,52,24);
        return new MaterialAlertDialogBuilder(requireContext()).setView(body).create();
    }
}
