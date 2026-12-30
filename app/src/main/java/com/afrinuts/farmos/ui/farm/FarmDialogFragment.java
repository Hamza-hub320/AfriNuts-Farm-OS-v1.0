package com.afrinuts.farmos.ui.farm;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import androidx.fragment.app.DialogFragment;
import com.google.android.material.textfield.TextInputLayout;

/** Shared white sheet styling for dialogs launched from Farm workflows. */
public abstract class FarmDialogFragment extends DialogFragment {
    private Dialog wrappedDialog;
    private ViewGroup wrappedSlot;
    private View wrappedSheet;

    @Override public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        float density = requireContext().getResources().getDisplayMetrics().density;
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams params = window.getAttributes();
        params.dimAmount = .48f;
        params.gravity = Gravity.BOTTOM;
        params.y = Math.round(16 * density);
        int screenWidth = requireContext().getResources().getDisplayMetrics().widthPixels;
        ViewGroup customSlot = dialog.findViewById(androidx.appcompat.R.id.custom);
        View content = customSlot != null && customSlot.getChildCount() > 0
                ? customSlot.getChildAt(0) : null;
        boolean tablet = requireActivity().findViewById(R.id.detailContainer) != null;
        if (tablet) {
            int width = Math.min(Math.round(620 * density), screenWidth - Math.round(48 * density));
            boolean hasTextInput = containsTextInput(content);
            params.gravity = hasTextInput ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL : Gravity.CENTER;
            params.y = hasTextInput ? Math.round(16 * density) : 0;
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            window.setAttributes(params);
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        } else {
            window.setAttributes(params);
            window.setLayout(screenWidth - Math.round(32 * density), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (dialog == wrappedDialog && customSlot == wrappedSlot && customSlot != null
                && customSlot.getChildCount() == 1 && customSlot.getChildAt(0) == wrappedSheet) {
            dialog.setCancelable(true);
            dialog.setCanceledOnTouchOutside(true);
            Button cancel = dialog.findViewById(android.R.id.button2);
            Button primary = dialog.findViewById(android.R.id.button1);
            styleAction(cancel, false, density, false);
            styleAction(primary, true, density, false);
            return;
        }
        wrappedDialog = null;
        wrappedSlot = null;
        wrappedSheet = null;
        View titlePanel = dialog.findViewById(androidx.appcompat.R.id.topPanel);
        if (titlePanel != null) titlePanel.setVisibility(View.GONE);
        if (customSlot != null && customSlot.getChildCount() > 0) {
            customSlot.setPadding(0, 0, 0, 0);
            content = customSlot.getChildAt(0);
            removeGlassDecor(content, density);
            styleCardSurfaces(content, density);
            styleInputs(content, density);
            styleText(content);
            if (content instanceof ViewGroup) content.setBackgroundColor(Color.TRANSPARENT);
            removeLeadingHeaderIcon(content);
            styleDialogTitle(content, true);
            styleButtons(content, density);
            for (int i = customSlot.getChildCount() - 1; i >= 0; i--) {
                View child = customSlot.getChildAt(i);
                if (child != content) customSlot.removeViewAt(i);
            }
            wrapAsSheet(dialog, customSlot, content, density);
            wrappedDialog = dialog;
            wrappedSlot = customSlot;
            wrappedSheet = customSlot.getChildCount() == 0 ? null : customSlot.getChildAt(0);
            customSlot.bringToFront();
            customSlot.requestLayout();
            window.getDecorView().requestLayout();
        }
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        Button cancel = dialog.findViewById(android.R.id.button2);
        Button primary = dialog.findViewById(android.R.id.button1);
        styleAction(cancel, false, density, false);
        styleAction(primary, true, density, false);
    }

    /** Allows dialogs with their own bounded scroller to keep the sheet body outside the sheet scroller. */
    protected boolean shouldScrollSheetBody() { return true; }

    /** Allows a dialog to keep its action row inside its own list scroller. */
    protected boolean shouldSeparateSheetActions() { return false; }

    /** Number of leading content children kept above the scrolling body. */
    protected int pinnedHeaderChildCount() { return 0; }

    /** Maximum scrollable body height in dp. */
    protected int maxSheetBodyHeightDp() { return 440; }

    /** Bottom inset inside the rounded sheet, in dp. */
    protected int sheetBottomInsetDp() { return 24; }

    /** Top inset for the standard sheet close control, in dp. */
    protected int sheetCloseTopInsetDp() { return 8; }

    private boolean containsTextInput(View view) {
        if (view instanceof EditText) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (containsTextInput(group.getChildAt(i))) return true;
        }
        return false;
    }

    private void wrapAsSheet(Dialog dialog, ViewGroup slot, View content, float density) {
        ViewGroup actionRow = shouldSeparateSheetActions() ? findActionRow(content) : null;
        if (actionRow != null && actionRow.getParent() instanceof ViewGroup) {
            ((ViewGroup) actionRow.getParent()).removeView(actionRow);
        } else {
            actionRow = null;
        }
        slot.removeView(content);
        FrameLayout sheet = new FrameLayout(requireContext());
        sheet.setBackground(FarmDialogStyle.sheetBackground(requireContext()));
        sheet.setClipToOutline(true);
        sheet.setElevation(28 * density);
        int pad = Math.round(24 * density);
        sheet.setPadding(pad, pad, pad, Math.round(sheetBottomInsetDp() * density));
        slot.addView(sheet, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        android.widget.LinearLayout body = new android.widget.LinearLayout(requireContext());
        body.setOrientation(android.widget.LinearLayout.VERTICAL);
        body.setGravity(Gravity.TOP);
        FrameLayout.LayoutParams bodyParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sheet.addView(body, bodyParams);
        int screenHeight = requireContext().getResources().getDisplayMetrics().heightPixels;
        int maxScrollHeight = Math.max(Math.round(300 * density),
                Math.min(Math.round(maxSheetBodyHeightDp() * density), screenHeight - Math.round(280 * density)));
        // One scrolling container, capped at maxScrollHeight, flexible (weight 1) so it
        // shrinks when the window shrinks for the keyboard — no listener, no inset reading.
        if (pinnedHeaderChildCount() > 0 && content instanceof android.widget.LinearLayout) {
            android.widget.LinearLayout source = (android.widget.LinearLayout) content;
            android.widget.LinearLayout header = new android.widget.LinearLayout(requireContext());
            header.setOrientation(android.widget.LinearLayout.VERTICAL);
            for (int i = 0; i < pinnedHeaderChildCount() && source.getChildCount() > 0; i++) {
                View child = source.getChildAt(0);
                source.removeViewAt(0);
                header.addView(child, new android.widget.LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            body.addView(header, new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        MaxHeightScrollView scrollContent = new MaxHeightScrollView(requireContext(), maxScrollHeight);
        if (shouldScrollSheetBody()) {
            if (content instanceof android.widget.ScrollView) {
                android.widget.ScrollView old = (android.widget.ScrollView) content;
                View inner = old.getChildCount() == 0 ? null : old.getChildAt(0);
                if (inner != null) {
                    old.removeView(inner);
                    scrollContent.addView(inner, new android.widget.ScrollView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
            } else {
                scrollContent.addView(content, new android.widget.ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            scrollContent.setFillViewport(false);
            scrollContent.setVerticalScrollBarEnabled(false);
            scrollContent.setScrollY(0);
            scrollContent.setPadding(0,Math.round(8*density),0,Math.round(16*density));
            scrollContent.setClipToPadding(false);
            body.addView(scrollContent, new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        } else {
            body.addView(content, new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (actionRow != null) {
            android.widget.LinearLayout.LayoutParams actions = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.round(60 * density));
            actions.topMargin = Math.round(24 * density);
            body.addView(actionRow, actions);
        }

        ImageButton close = new ImageButton(requireContext());
        close.setImageResource(com.afrinuts.farmos.R.drawable.ic_farm_dialog_close);
        close.setContentDescription("Close dialog");
        close.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        close.setPadding(0, 0, 0, 0);
        close.setBackground(circleBackground(density));
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(
                Math.round(36 * density), Math.round(36 * density), Gravity.TOP | Gravity.END);
        closeParams.topMargin = Math.round(sheetCloseTopInsetDp() * density);
        sheet.addView(close, closeParams);
        sheet.bringChildToFront(close);
        close.setOnClickListener(v -> dialog.dismiss());
    }

    /** A ScrollView that never measures taller than its cap, but shrinks freely when
        the window shrinks (for example when the keyboard opens). Lets the layout
        system resize the dialog for the keyboard instead of a layout listener. */
    private static class MaxHeightScrollView extends android.widget.ScrollView {
        private final int maxHeightPx;

        MaxHeightScrollView(android.content.Context context, int maxHeightPx) {
            super(context);
            this.maxHeightPx = maxHeightPx;
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int cappedHeightSpec = View.MeasureSpec.makeMeasureSpec(
                    Math.min(View.MeasureSpec.getSize(heightMeasureSpec), maxHeightPx),
                    View.MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, cappedHeightSpec);
        }
    }

    private ViewGroup findActionRow(View view) {
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        if (group instanceof android.widget.LinearLayout) {
            java.util.ArrayList<Button> buttons = new java.util.ArrayList<>();
            for (int i = 0; i < group.getChildCount(); i++) {
                if (group.getChildAt(i) instanceof Button) buttons.add((Button) group.getChildAt(i));
            }
            if (buttons.size() == 2) {
                Button first = buttons.get(0);
                Button second = buttons.get(1);
                String firstText = first.getText() == null ? "" : first.getText().toString();
                String secondText = second.getText() == null ? "" : second.getText().toString();
                if (firstText.equalsIgnoreCase("Save draft") || secondText.equalsIgnoreCase("Save draft")) {
                    return group;
                }
                if (firstText.matches("(?i).*cancel.*") || secondText.matches("(?i).*cancel.*")) {
                    Button cancel = firstText.matches("(?i).*cancel.*") ? first : second;
                    Button primary = cancel == first ? second : first;
                    if (group.indexOfChild(cancel) > group.indexOfChild(primary)) {
                        group.removeView(cancel);
                        group.addView(cancel, 0);
                    }
                    return group;
                }
            }
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            ViewGroup found = findActionRow(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private void removeLeadingHeaderIcon(View view) {
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        if (group instanceof android.widget.LinearLayout
                && ((android.widget.LinearLayout) group).getOrientation() == android.widget.LinearLayout.HORIZONTAL
                && group.getChildCount() >= 2 && group.getChildAt(0) instanceof FrameLayout) {
            View candidate = group.getChildAt(1);
            if (candidate instanceof TextView) {
                group.removeViewAt(0);
                ViewGroup.LayoutParams raw = candidate.getLayoutParams();
                if (raw instanceof android.widget.LinearLayout.LayoutParams) {
                    android.widget.LinearLayout.LayoutParams lp = (android.widget.LinearLayout.LayoutParams) raw;
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    lp.weight = 0;
                    candidate.setLayoutParams(lp);
                }
                return;
            }
        }
        for (int i = 0; i < group.getChildCount(); i++) removeLeadingHeaderIcon(group.getChildAt(i));
    }

    private GradientDrawable circleBackground(float density) {
        return FarmDialogStyle.closeBackground(requireContext());
    }

    private void styleCardSurfaces(View view, float density) {
        if (view instanceof androidx.cardview.widget.CardView) {
            androidx.cardview.widget.CardView card = (androidx.cardview.widget.CardView) view;
            card.setCardBackgroundColor(Color.TRANSPARENT);
            card.setCardElevation(0);
            card.setRadius(0);
            card.setUseCompatPadding(false);
            for (int i = 0; i < card.getChildCount(); i++) {
                View inner = card.getChildAt(i);
                if (inner instanceof ViewGroup) inner.setPadding(0, 0, 0, 0);
            }
            TextView heading = firstTextView(card);
            if (heading != null) {
                heading.setTextSize(16);
                heading.setTextColor(0xFF1C1B1A);
                heading.setTypeface(android.graphics.Typeface.create(ResourcesCompat.getFont(requireContext(), R.font.manrope), android.graphics.Typeface.BOLD));
            }
        }
        boolean preserveFarmSurface = "manual_line_card".equals(view.getTag())
                || "manual_balance_panel".equals(view.getTag())
                || "preserve_dialog_surface".equals(view.getTag());
        if ((view instanceof android.widget.LinearLayout || view instanceof android.widget.ScrollView)
                && !preserveFarmSurface) {
            view.setBackgroundColor(Color.TRANSPARENT);
        }
        if (view instanceof android.widget.ScrollView) {
            android.widget.ScrollView scroll = (android.widget.ScrollView) view;
            scroll.setVerticalScrollBarEnabled(false);
            if (scroll.getChildCount() > 0 && scroll.getChildAt(0) instanceof ViewGroup) {
                scroll.getChildAt(0).setPadding(0, 0, 0, 0);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleCardSurfaces(group.getChildAt(i), density);
        }
    }

    private TextView firstTextView(View view) {
        if (view instanceof TextView && !(view instanceof Button) && !(view instanceof EditText)) {
            CharSequence text = ((TextView) view).getText();
            if (text != null && text.length() > 0) return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = firstTextView(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void removeGlassDecor(View view, float density) {
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        if (group instanceof FrameLayout) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                ViewGroup.LayoutParams params = child.getLayoutParams();
                if (child.getClass() == View.class && params != null
                        && params.width == ViewGroup.LayoutParams.MATCH_PARENT
                        && params.height == ViewGroup.LayoutParams.MATCH_PARENT) {
                    group.removeViewAt(i);
                }
            }
        }
        for (int i = 0; i < group.getChildCount(); i++) removeGlassDecor(group.getChildAt(i), density);
    }

    private void styleText(View view) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            if (text.getTextSize() > 0 && text.getTextSize() / getResources().getDisplayMetrics().scaledDensity < 12) {
                text.setTextSize(13);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleText(group.getChildAt(i));
        }
    }

    private boolean styleDialogTitle(View view, boolean first) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            if (text.getVisibility() == View.VISIBLE && text.getText() != null && !text.getText().toString().trim().isEmpty()) {
                text.setTypeface(android.graphics.Typeface.create(ResourcesCompat.getFont(requireContext(), R.font.manrope), android.graphics.Typeface.BOLD));
                text.setTextColor(0xFF1C1B1A);
                text.setTextSize(20);
                text.setIncludeFontPadding(false);
                text.setTag("farm_dialog_title");
                return false;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                first = styleDialogTitle(group.getChildAt(i), first);
                if (!first) break;
            }
        }
        return first;
    }

    private void styleButtons(View view, float density) {
        if (view instanceof Button && !(view instanceof com.google.android.material.chip.Chip) && !(view instanceof android.widget.CompoundButton) && !(view.getParent() instanceof com.google.android.material.button.MaterialButtonToggleGroup)) {
            Button button = (Button) view;
            String label = button.getText() == null ? "" : button.getText().toString().trim();
            boolean destructive = label.matches("(?i).*(delete|remove|discard|deactivate).*" );
            boolean primary = destructive || (!"Save draft".equalsIgnoreCase(label)
                    && label.matches("(?i).*(save|add|create|record|confirm|update|assign|submit|intake|generate|link|revise|close commitment).*" ));
            styleAction(button, primary, density, destructive);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleButtons(group.getChildAt(i), density);
            if (group instanceof android.widget.LinearLayout) {
                java.util.ArrayList<Button> actions = new java.util.ArrayList<>();
                for (int i = 0; i < group.getChildCount(); i++) {
                    if (group.getChildAt(i) instanceof Button && !(group.getChildAt(i) instanceof com.google.android.material.chip.Chip) && !(group.getChildAt(i) instanceof android.widget.CompoundButton)) actions.add((Button) group.getChildAt(i));
                }
                if (actions.size() == 2) {
                    android.widget.LinearLayout row = (android.widget.LinearLayout) group;
                    Button first = actions.get(0);
                    Button second = actions.get(1);
                    String firstLabel = first.getText() == null ? "" : first.getText().toString();
                    String secondLabel = second.getText() == null ? "" : second.getText().toString();
                    if (firstLabel.matches("(?i).*cancel.*") || secondLabel.matches("(?i).*cancel.*")) {
                        Button cancel = firstLabel.matches("(?i).*cancel.*") ? first : second;
                        Button primary = cancel == first ? second : first;
                        if (row.indexOfChild(cancel) > row.indexOfChild(primary)) {
                            row.removeView(cancel);
                            row.addView(cancel, 0);
                        }
                        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        for (int i = 0; i < actions.size(); i++) {
                            Button action = actions.get(i);
                            ViewGroup.LayoutParams raw = action.getLayoutParams();
                            android.widget.LinearLayout.LayoutParams lp = raw instanceof android.widget.LinearLayout.LayoutParams
                                    ? (android.widget.LinearLayout.LayoutParams) raw
                                    : new android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT);
                            lp.width = 0;
                            lp.weight = 1f;
                            lp.height = Math.round(60 * density);
                            lp.setMargins(i == 0 ? 0 : Math.round(12 * density), 0, 0, 0);
                            action.setLayoutParams(lp);
                        }
                    }
                }
            }
        }
    }

    private void styleInputs(View view, float density) {
        if (view instanceof TextInputLayout) {
            TextInputLayout inputLayout = (TextInputLayout) view;
            inputLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
            inputLayout.setBoxBackgroundColor(0xFFF6F1E7);
            inputLayout.setBoxCornerRadii(16 * density, 16 * density, 16 * density, 16 * density);
            android.content.res.ColorStateList stroke = new android.content.res.ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_focused}, new int[]{}},
                    new int[]{0xFF0E6B3C, 0xFFE9E1CF});
            inputLayout.setBoxStrokeColorStateList(stroke);
            inputLayout.setBoxStrokeWidth(Math.max(1, Math.round(density)));
            inputLayout.setBoxStrokeWidthFocused(Math.max(2, Math.round(2 * density)));
        }
        if (view instanceof EditText) {
            EditText input = (EditText) view;
            boolean preserveBackground = "manual_white_input".equals(input.getTag());
            if (!(input.getParent() instanceof TextInputLayout) && !preserveBackground) {
                GradientDrawable inputBackground = new GradientDrawable();
                inputBackground.setColor(0xFFF6F1E7);
                inputBackground.setCornerRadius(16 * density);
                inputBackground.setStroke(Math.max(1, Math.round(density)), 0xFFE9E1CF);
                input.setBackground(inputBackground);
            }
            input.setMinHeight(Math.round(52 * density));
            input.setPadding(Math.round(16 * density), input.getPaddingTop(), Math.round(48 * density), input.getPaddingBottom());
            input.setTextSize(15);
            input.setTypeface(android.graphics.Typeface.create(ResourcesCompat.getFont(requireContext(), R.font.manrope_medium), android.graphics.Typeface.NORMAL));
            input.setTextColor(0xFF1C1B1A);
            input.setHintTextColor(0xFF8A857B);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleInputs(group.getChildAt(i), density);
        }
    }

    private void styleAction(Button button, boolean primary, float density, boolean destructive) {
        FarmDialogStyle.styleAction(requireContext(), button, primary, destructive);
    }
}
