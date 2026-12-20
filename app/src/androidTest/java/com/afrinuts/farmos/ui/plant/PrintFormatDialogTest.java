package com.afrinuts.farmos.ui.plant;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.afrinuts.farmos.ui.users.AssignmentTestActivity;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.FileOutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PrintFormatDialogTest {
    private static void capture(String filename) throws Exception {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        SystemClock.sleep(1200);
        Bitmap image=InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        if(image!=null)try(FileOutputStream out=InstrumentationRegistry.getInstrumentation()
                .getTargetContext().openFileOutput(filename,0)){
            image.compress(Bitmap.CompressFormat.PNG,100,out);
        }
    }
    @Test public void opensAndCancelsWithoutPrinting() throws Exception {
        AtomicBoolean printed=new AtomicBoolean(false);
        AtomicReference<Dialog> ref=new AtomicReference<>();
        try(ActivityScenario<AssignmentTestActivity> scenario=ActivityScenario.launch(AssignmentTestActivity.class)){
            // Reproduce the previous chooser for the comparison screenshot.
            scenario.onActivity(activity->ref.set(new AlertDialog.Builder(activity).setTitle("Print format")
                    .setItems(new String[]{"A4 · 4 labels per page","Thermal · 100 × 150 mm"},(d,i)->{})
                    .setNegativeButton("Cancel",null).show()));
            capture("print-format-before.png");
            scenario.onActivity(activity->{
                ref.get().dismiss();
                Dialog dialog=WarehouseLabelPrints.chooseFormat(activity,thermal->printed.set(true));
                ref.set(dialog);assertTrue(dialog.isShowing());
            });
            capture("print-format-after.png");
            scenario.onActivity(activity->{
                Dialog dialog=ref.get();dialog.cancel();
                assertFalse(dialog.isShowing());assertFalse(printed.get());
            });
        }
    }
}
