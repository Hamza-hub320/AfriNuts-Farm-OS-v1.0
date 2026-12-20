package com.afrinuts.farmos.ui.farm;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import com.google.android.material.button.MaterialButton;

/** Shared appearance for Farm dialogs and Warehouse sheets. */
public final class FarmDialogStyle {
    private FarmDialogStyle() {}
    public static Typeface bold(Context context) {
        return Typeface.create(ResourcesCompat.getFont(context, R.font.manrope), Typeface.BOLD);
    }
    public static GradientDrawable sheetBackground(Context context) {
        float density=context.getResources().getDisplayMetrics().density;
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(28*density);
        return bg;
    }
    public static GradientDrawable closeBackground(Context context) {
        float density=context.getResources().getDisplayMetrics().density;
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(0xFFF6F1E7);
        bg.setCornerRadius(999*density);
        bg.setStroke(Math.max(1,Math.round(density)),0xFFE9E1CF);
        return bg;
    }
    public static void styleAction(Context context, Button button, boolean primary, boolean destructive) {
        // Chips inherit Button but reject Button's multiline and background styling.
        if(button==null || button instanceof com.google.android.material.chip.Chip)return;
        float density=context.getResources().getDisplayMetrics().density;
        int fill=destructive?0xFFF8E4DD:primary?0xFF0E6B3C:0xFFF3EAD8;
        if(button instanceof MaterialButton) {
            MaterialButton material=(MaterialButton)button;
            material.setBackgroundTintList(ColorStateList.valueOf(fill));
            material.setCornerRadius(Math.round(999*density));
            material.setInsetTop(0);
            material.setInsetBottom(0);
            material.setStrokeWidth(0);
            material.setIcon(null);
        } else {
            button.setBackgroundTintList(null);
            GradientDrawable bg=new GradientDrawable();
            bg.setColor(fill);
            bg.setCornerRadius(999*density);
            button.setBackground(bg);
        }
        button.setTextColor(destructive?0xFFB3402A:primary?Color.WHITE:0xFF1C1B1A);
        button.setTextSize(15);
        button.setTypeface(bold(context));
        button.setMinHeight(Math.round(60*density));
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setMaxLines(2);
        button.setEllipsize(null);
        button.setGravity(Gravity.CENTER);
        button.setElevation(0);
        button.setTranslationZ(0);
        button.setStateListAnimator(null);
        button.setCompoundDrawables(null,null,null,null);
    }
}
