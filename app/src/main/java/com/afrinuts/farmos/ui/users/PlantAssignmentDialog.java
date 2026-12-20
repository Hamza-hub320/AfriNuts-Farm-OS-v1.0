package com.afrinuts.farmos.ui.users;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.widget.*;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import java.util.*;

final class PlantAssignmentDialog {
    interface Listener { void selected(int line, Set<Integer> stages); }
    static void show(Context c, int line, Set<Integer> stages, Listener listener) {
        int pad=Math.round(24*c.getResources().getDisplayMetrics().density);
        LinearLayout form=new LinearLayout(c);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad,pad,pad,0);
        TextView lineLabel=new TextView(c); lineLabel.setText("Line (required)"); form.addView(lineLabel);
        Spinner lines=new Spinner(c);
        List<String> names=new ArrayList<>();
        for(int i=1;i<=Math.max(1,line);i++) names.add("Line "+i);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(c,android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        lines.setAdapter(adapter); lines.setSelection(Math.max(0,line-1)); form.addView(lines);
        TextView label=new TextView(c); label.setText("Stages (optional)"); label.setPadding(0,pad,0,0); form.addView(label);
        TextView hint=new TextView(c); hint.setText("No selection gives access to all stages on the line."); form.addView(hint);
        ChipGroup chips=new ChipGroup(c); chips.setSingleSelection(false); chips.setSelectionRequired(false); form.addView(chips);
        Chip all=new Chip(c); all.setText("All stages"); all.setCheckable(true); all.setChecked(stages.isEmpty()); chips.addView(all);
        Map<Integer,Chip> choices=new LinkedHashMap<>();
        for(int i=2;i<=9;i++){
            Chip chip=new Chip(c); chip.setText("Stage "+i); chip.setCheckable(true); chip.setChecked(stages.contains(i));
            choices.put(i,chip); chips.addView(chip);
        }
        all.setOnClickListener(v->{ for(Chip chip:choices.values()) chip.setChecked(false); all.setChecked(true); });
        for(Chip chip:choices.values()) chip.setOnClickListener(v->{
            boolean any=false; for(Chip choice:choices.values()) any |= choice.isChecked();
            all.setChecked(!any);
        });
        ScrollView scroll=new ScrollView(c); scroll.addView(form);
        new AlertDialog.Builder(c).setTitle("Operator assignment").setView(scroll)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
                Set<Integer> selected=new TreeSet<>();
                for(Map.Entry<Integer,Chip> entry:choices.entrySet()) if(entry.getValue().isChecked()) selected.add(entry.getKey());
                listener.selected(lines.getSelectedItemPosition()+1,selected);
            }).show();
    }
}
