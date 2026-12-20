package com.afrinuts.farmos.ui.users;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import java.util.*;

public final class PlantAssignmentDialog extends FarmDialogFragment {
    static final String RESULT="plant_assignment_result";
    private Spinner lines;
    private TextView titleView;
    private final Map<Integer,Chip> choices=new LinkedHashMap<>();
    static void show(FragmentManager manager,int line,Set<Integer> stages) {
        PlantAssignmentDialog dialog=new PlantAssignmentDialog();
        Bundle args=new Bundle(); args.putInt("line",line);
        int[] selected=new int[stages.size()]; int i=0; for(int stage:stages) selected[i++]=stage;
        args.putIntArray("stages",selected); dialog.setArguments(args); dialog.show(manager,"plant-assignment");
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override protected int pinnedHeaderChildCount(){return 1;}
    @Override protected boolean shouldSeparateSheetActions(){return true;}
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        android.content.Context c=requireContext();
        LinearLayout body=new LinearLayout(c); body.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(c); titleView=title; title.setText("Operator assignment"); title.setTextColor(0xff0e6b3c);
        title.setPadding(0,0,dp(44),dp(20)); body.addView(title);
        TextView lineLabel=new TextView(c); lineLabel.setText("Line (required)"); body.addView(lineLabel);
        lines=new Spinner(c); int line=requireArguments().getInt("line",1);
        List<String> names=new ArrayList<>(); for(int i=1;i<=Math.max(1,line);i++) names.add("Line "+i);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(c,android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); lines.setAdapter(adapter);
        lines.setSelection(Math.max(0,line-1)); lines.setMinimumHeight(dp(48)); body.addView(lines);
        TextView label=new TextView(c); label.setText("Stages (optional)"); label.setPadding(0,dp(16),0,0); body.addView(label);
        TextView hint=new TextView(c); hint.setText("No selection gives access to all stages on the line."); body.addView(hint);
        Set<Integer> selected=new HashSet<>(); int[] initial=requireArguments().getIntArray("stages");
        if(initial!=null) for(int n:initial) selected.add(n);
        ChipGroup chips=new ChipGroup(c); chips.setSingleSelection(false); chips.setSelectionRequired(false); body.addView(chips);
        Chip all=chip("All stages",selected.isEmpty()); chips.addView(all); choices.clear();
        for(int i=2;i<=9;i++){Chip chip=chip("Stage "+i,selected.contains(i)); choices.put(i,chip); chips.addView(chip);}
        all.setOnClickListener(v->{for(Chip chip:choices.values())chip.setChecked(false);all.setChecked(true);});
        for(Chip chip:choices.values())chip.setOnClickListener(v->{
            boolean any=false;for(Chip choice:choices.values())any|=choice.isChecked();all.setChecked(!any);
        });
        LinearLayout actions=new LinearLayout(c); actions.setGravity(Gravity.CENTER);
        Button cancel=new Button(c),save=new Button(c);cancel.setText("Cancel");save.setText("Save");
        actions.addView(cancel);actions.addView(save);body.addView(actions);
        cancel.setOnClickListener(v->dismiss());
        save.setOnClickListener(v->{
            ArrayList<Integer> stages=new ArrayList<>();
            for(Map.Entry<Integer,Chip> entry:choices.entrySet())if(entry.getValue().isChecked())stages.add(entry.getKey());
            Bundle result=new Bundle();result.putInt("line",lines.getSelectedItemPosition()+1);
            result.putIntegerArrayList("stages",stages);
            getParentFragmentManager().setFragmentResult(RESULT,result);dismiss();
        });
        return new MaterialAlertDialogBuilder(c).setView(body).create();
    }
    private Chip chip(String label,boolean selected){
        Chip chip=new Chip(requireContext());chip.setText(label);chip.setCheckable(true);
        chip.setChipBackgroundColor(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},
            new int[]{0xff0e6b3c,0xfff3ead8}));
        chip.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},
            new int[]{0xffffffff,0xff1c1b1a}));
        chip.setCheckedIconVisible(false);chip.setChecked(selected);return chip;
    }
    @Override public void onStart(){
        super.onStart();
        if(titleView!=null)titleView.setTextColor(0xff0e6b3c);
        if(getDialog()==null)return;
        android.view.ViewGroup slot=getDialog().findViewById(androidx.appcompat.R.id.custom);
        if(slot!=null&&slot.getChildCount()>0){
            android.view.View sheet=slot.getChildAt(0);
            sheet.setBackgroundTintList(ColorStateList.valueOf(0xfffaf6ed));
        }
    }
}
