package com.afrinuts.farmos.ui.plant;

import static org.junit.Assert.assertTrue;

import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.material.textfield.TextInputLayout;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class CorrectiveFieldLayoutTest {
    @Test
    public void correctiveInputUsesLinearLayoutParamsAndCanMeasure() {
        android.content.Context context = new android.view.ContextThemeWrapper(
                InstrumentationRegistry.getInstrumentation().getTargetContext(),
                com.afrinuts.farmos.R.style.Theme_AfriNutsFarmOS);
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        TextInputLayout box = new TextInputLayout(context);
        EditText field = new EditText(context);

        FinishedKernelsDetailFragment.addCorrectiveInput(form, box, field, 10);

        assertTrue(box.getLayoutParams() instanceof LinearLayout.LayoutParams);
        int width = android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.AT_MOST);
        int height = android.view.View.MeasureSpec.makeMeasureSpec(200, android.view.View.MeasureSpec.AT_MOST);
        form.measure(width, height);
    }
}
