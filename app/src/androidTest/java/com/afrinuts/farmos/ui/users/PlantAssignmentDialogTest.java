package com.afrinuts.farmos.ui.users;

import android.os.Bundle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PlantAssignmentDialogTest {
    @Test public void opensAndSavesOptionalStages() {
        AtomicReference<Bundle> result = new AtomicReference<>();
        try (ActivityScenario<AssignmentTestActivity> scenario = ActivityScenario.launch(AssignmentTestActivity.class)) {
            scenario.onActivity(activity -> {
                activity.getSupportFragmentManager().setFragmentResultListener(
                        PlantAssignmentDialog.RESULT, activity, (key, data) -> result.set(data));
                PlantAssignmentDialog.show(activity.getSupportFragmentManager(), 1, Collections.emptySet());
                activity.getSupportFragmentManager().executePendingTransactions();
                PlantAssignmentDialog dialog = (PlantAssignmentDialog) activity.getSupportFragmentManager()
                        .findFragmentByTag("plant-assignment");
                assertNotNull(dialog);
                assertNotNull(dialog.getDialog());
                ChipGroup group = findChips(dialog.requireDialog().getWindow().getDecorView());
                assertNotNull(group);
                assertTrue(((Chip) group.getChildAt(0)).isChecked());
                ((Chip) group.getChildAt(1)).performClick();
                assertFalse(((Chip) group.getChildAt(0)).isChecked());
                clickSave(dialog.requireDialog().getWindow().getDecorView());
            });
            assertNotNull(result.get());
            assertEquals(1, result.get().getInt("line"));
            assertEquals(Collections.singletonList(2), result.get().getIntegerArrayList("stages"));
        }
    }
    private static ChipGroup findChips(android.view.View view) {
        if (view instanceof ChipGroup) return (ChipGroup) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i=0; i<group.getChildCount(); i++) {
                ChipGroup found = findChips(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
    private static boolean clickSave(android.view.View view) {
        if (view instanceof android.widget.Button && "Save".contentEquals(((android.widget.Button)view).getText())) {
            view.performClick(); return true;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i=0; i<group.getChildCount(); i++) if (clickSave(group.getChildAt(i))) return true;
        }
        return false;
    }
}
