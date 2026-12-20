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
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.SessionManager;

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

    /** Call on a background thread while loading the detail. Never display an unresolved UID. */
    public static String resolveActor(AppDatabase db, SessionManager session, QualityBatchEntity batch) {
        String uid=batch.getCancelledBy();
        UserEntity user=uid==null?null:db.userDao().getUserByUid(uid);
        String name=clean(batch.getCancelledByName());
        String role=clean(batch.getCancelledByRole());
        if(name.isEmpty() && user!=null) name=clean(user.getName());
        if(role.isEmpty() && user!=null && user.getRole()!=null) role=user.getRole().name();
        if(name.isEmpty() && user!=null) name=clean(user.getEmail());
        if(name.isEmpty() && uid!=null && uid.equals(session.getUserUid())) {
            name=clean(session.getUserName());
            if(role.isEmpty() && session.getUserRole()!=null) role=session.getUserRole().name();
        }
        return actorLabel(name,role);
    }
    private static String clean(String value){return value==null?"":value.trim();}
    public static String actorLabel(String name,String role) {
        name=clean(name); role=clean(role);
        String displayRole=role;
        try {displayRole=UserEntity.UserRole.valueOf(role).getDisplayName();}
        catch(IllegalArgumentException ignored) {}
        if(name.isEmpty()) return displayRole.isEmpty()?"Unknown user":displayRole;
        return displayRole.isEmpty()?name:name+" ("+displayRole+")";
    }

    public static String audit(Context context, QualityBatchEntity batch, String resolvedActor) {
        long time = batch.getCancelledAt() > 0 ? batch.getCancelledAt() : batch.getCancelRequestedAt();
        String date = time > 0 ? DateFormat.getMediumDateFormat(context).format(new Date(time))
                + " · " + DateFormat.getTimeFormat(context).format(new Date(time)) : "Date unavailable";
        String reason = batch.getCancelReason() == null ? "Reason unavailable" : batch.getCancelReason();
        String actor = "\nBy " + (resolvedActor==null?"Unknown user":resolvedActor);
        return ("CANCELLED".equals(batch.getBatchStatus()) ? "Cancelled" : "Cancellation pending")
                + " · " + date + "\nReason: " + reason + actor;
    }

    public static void danger(MaterialButton button) {
        button.setBackgroundTintList(ColorStateList.valueOf(DANGER_FILL));
        button.setTextColor(DANGER_INK);
        button.setCornerRadius(Math.round(26 * button.getResources().getDisplayMetrics().density));
    }
}
