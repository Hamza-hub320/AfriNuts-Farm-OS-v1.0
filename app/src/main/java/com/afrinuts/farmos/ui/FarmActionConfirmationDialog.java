package com.afrinuts.farmos.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

import com.afrinuts.farmos.R;

/** Farm-styled confirmation sheet for destructive record actions. */
public final class FarmActionConfirmationDialog {
    private static final int INK = 0xFF1C1B1A;
    private static final int MUTED = 0xFF59544C;
    private static final int SAND = 0xFFF3EAD8;
    private static final int RED_TINT = 0xFFF8E4DD;
    private static final int RED = 0xFFB3402A;

    private FarmActionConfirmationDialog() {}

    public static void show(Context context, String titleText, String messageText,
                            String confirmText, Runnable onConfirm) {
        float density = context.getResources().getDisplayMetrics().density;
        Dialog dialog = new Dialog(context);

        FrameLayout sheet = new FrameLayout(context);
        sheet.setBackground(rounded(Color.WHITE, 28 * density));
        sheet.setClipToOutline(true);
        int padding = dp(density, 24);
        sheet.setPadding(padding, padding, padding, padding);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(content, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText(titleText);
        title.setTextColor(INK);
        title.setTextSize(20);
        title.setTypeface(font(context, R.font.manrope_extrabold));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        ImageButton close = new ImageButton(context);
        close.setImageResource(R.drawable.ic_farm_dialog_close);
        close.setContentDescription("Close dialog");
        close.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        close.setPadding(0, 0, 0, 0);
        close.setBackground(rounded(SAND, 999 * density));
        header.addView(close, new LinearLayout.LayoutParams(dp(density, 40), dp(density, 40)));
        content.addView(header, new LinearLayout.LayoutParams(-1, -2));
        close.setOnClickListener(v -> dialog.dismiss());

        TextView message = new TextView(context);
        message.setText(messageText);
        message.setTextColor(MUTED);
        message.setTextSize(15);
        message.setTypeface(font(context, R.font.manrope_medium));
        message.setLineSpacing(dp(density, 3), 1f);
        LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(-1, -2);
        messageParams.topMargin = dp(density, 18);
        content.addView(message, messageParams);

        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, dp(density, 52));
        actionsParams.topMargin = dp(density, 26);
        content.addView(actions, actionsParams);

        TextView cancel = actionButton(context, "Cancel", INK, SAND, density);
        TextView confirm = actionButton(context, confirmText, RED, RED_TINT, density);
        actions.addView(cancel, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(0, -1, 1);
        confirmParams.setMarginStart(dp(density, 12));
        actions.addView(confirm, confirmParams);
        cancel.setOnClickListener(v -> dialog.dismiss());
        confirm.setOnClickListener(v -> {
            dialog.dismiss();
            if (onConfirm != null) onConfirm.run();
        });

        dialog.setContentView(sheet);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = .48f;
            params.gravity = Gravity.CENTER;
            window.setAttributes(params);
            window.setLayout(dialogWidth(context, density), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (window != null) window.setLayout(dialogWidth(context, density), WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private static int dialogWidth(Context context, float density) {
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        boolean tablet = context.getResources().getConfiguration().screenWidthDp >= 600;
        return tablet ? Math.min(dp(density, 620), metrics.widthPixels - dp(density, 48))
                : Math.max(dp(density, 280), metrics.widthPixels - dp(density, 40));
    }

    private static TextView actionButton(Context context, String label, int textColor, int fill, float density) {
        TextView button = new TextView(context);
        button.setText(label);
        button.setTextColor(textColor);
        button.setTextSize(15);
        button.setGravity(Gravity.CENTER);
        button.setTypeface(font(context, R.font.manrope_extrabold));
        button.setBackground(rounded(fill, 999 * density));
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }

    private static GradientDrawable rounded(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private static Typeface font(Context context, int resource) {
        Typeface typeface = ResourcesCompat.getFont(context, resource);
        return typeface == null ? Typeface.DEFAULT : typeface;
    }

    private static int dp(float density, int value) { return Math.round(value * density); }
}
