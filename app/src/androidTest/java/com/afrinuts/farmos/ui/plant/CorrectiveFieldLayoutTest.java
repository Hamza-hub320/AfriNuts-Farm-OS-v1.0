package com.afrinuts.farmos.ui.plant;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.afrinuts.farmos.ui.farm.FarmDialogFragment;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class CorrectiveFieldLayoutTest {
    @Test
    public void correctiveActionUsesFarmSheetLayoutAndMeasuresWithBothActions() {
        android.content.Context context = new android.view.ContextThemeWrapper(
                InstrumentationRegistry.getInstrumentation().getTargetContext(),
                com.afrinuts.farmos.R.style.Theme_AfriNutsFarmOS);
        View form = LayoutInflater.from(context).inflate(
                com.afrinuts.farmos.R.layout.dialog_corrective_action, null, false);
        assertEquals(FarmDialogFragment.class, CorrectiveActionDialog.class.getSuperclass());
        assertTrue(form.findViewById(com.afrinuts.farmos.R.id.btnCancelCorrectiveAction) instanceof Button);
        assertTrue(form.findViewById(com.afrinuts.farmos.R.id.btnSaveCorrectiveAction) instanceof Button);
        int width = android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.AT_MOST);
        int height = android.view.View.MeasureSpec.makeMeasureSpec(200, android.view.View.MeasureSpec.AT_MOST);
        form.measure(width, height);
    }
}
