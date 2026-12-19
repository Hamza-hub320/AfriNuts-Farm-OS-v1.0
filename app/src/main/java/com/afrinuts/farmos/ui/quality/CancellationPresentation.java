package com.afrinuts.farmos.ui.quality;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateFormat;
import android.widget.TextView;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.google.android.material.chip.Chip;
import com.google.android.material.button.MaterialButton;
import java.util.Date;

/** Shared presentation for retained, withdrawn batch records. */
public final class CancellationPresentation {
    private CancellationPresentation() {}
    public static final int INK = 0xFF635E56;
    public static final int FILL = 0xFFE8E4DE;
    public static final int DANGER_INK = 0xFFB3402A;
    public static final int DANGER_FILL = 0xFFF8E4DD;

    public static void grade(TextView view, QualityBatchEntity batch) {
        if (!batch.isCancelled()) return;
        view.setText("CANCELLED".equals(batch.getBatchStatus()) ? "Cancelled" : "Cancel pending");
        view.setTextColor(INK);
        if (view instanceof Chip) {
            ((Chip) view).setChipBackgroundColor(ColorStateList.valueOf(FILL));
        } else {
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(FILL);
            pill.setCornerRadius(999 * view.getResources().getDisplayMetrics().density);
            view.setBackground(pill);
        }
    }

    public static String audit(Context context, QualityBatchEntity batch) {
        long time = batch.getCancelledAt() > 0 ? batch.getCancelledAt() : batch.getCancelRequestedAt();
        String date = time > 0 ? DateFormat.getMediumDateFormat(context).format(new Date(time))
                + " · " + DateFormat.getTimeFormat(context).format(new Date(time)) : "Date unavailable";
        String reason = batch.getCancelReason() == null ? "Reason unavailable" : batch.getCancelReason();
        String actor = batch.getCancelledBy() == null ? "" : "\nBy " + batch.getCancelledBy();
        return ("CANCELLED".equals(batch.getBatchStatus()) ? "Cancelled" : "Cancellation pending")
                + " · " + date + "\nReason: " + reason + actor;
    }

    public static void danger(MaterialButton button) {
        button.setBackgroundTintList(ColorStateList.valueOf(DANGER_FILL));
        button.setTextColor(DANGER_INK);
        button.setCornerRadius(Math.round(26 * button.getResources().getDisplayMetrics().density));
    }
}
