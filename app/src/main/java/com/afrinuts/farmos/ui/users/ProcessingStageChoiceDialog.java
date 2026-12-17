package com.afrinuts.farmos.ui.users;

import android.app.Dialog;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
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

    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        LinearLayout body = new LinearLayout(requireContext());
        body.setOrientation(LinearLayout.VERTICAL);
        android.widget.TextView title = new android.widget.TextView(requireContext());
        title.setText("Assign processing stage");
        body.addView(title, new LinearLayout.LayoutParams(-1, -2));
        RadioGroup choices = new RadioGroup(requireContext());
        choices.setOrientation(RadioGroup.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = Math.round(12 * getResources().getDisplayMetrics().density);
        body.addView(choices, cp);
        int selected = requireArguments().getInt("selected");
        for (int i=0; i<STAGES.length; i++) {
            RadioButton choice = new RadioButton(requireContext());
            choice.setId(android.view.View.generateViewId()); choice.setText(STAGES[i]);
            choice.setTag(i); choices.addView(choice, new RadioGroup.LayoutParams(-1, -2));
            choice.setChecked(i == selected);
        }
        choices.setOnCheckedChangeListener((group, id) -> {
            RadioButton choice = group.findViewById(id);
            if (choice != null && listener != null) listener.accept((Integer)choice.getTag());
            dismiss();
        });
        return new MaterialAlertDialogBuilder(requireContext()).setView(body).create();
    }
}
