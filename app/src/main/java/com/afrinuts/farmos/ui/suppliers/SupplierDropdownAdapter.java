package com.afrinuts.farmos.ui.suppliers;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.util.List;

/** Shared readable supplier picker rows. ArrayAdapter keeps the existing name filtering and positions. */
public final class SupplierDropdownAdapter extends ArrayAdapter<String> {
    private static final int INK = Color.rgb(31, 30, 28);
    private static final int GREEN = Color.rgb(14, 107, 60);
    private static final int SELECTED = 0xffe2f0e8;
    private static final int POPUP_STROKE = 0xffe9e1cf;
    private final MaterialAutoCompleteTextView field;

    private SupplierDropdownAdapter(Context context, MaterialAutoCompleteTextView field,
                                    List<String> names) {
        super(context, android.R.layout.simple_dropdown_item_1line, names);
        this.field = field;
    }

    public static SupplierDropdownAdapter attach(MaterialAutoCompleteTextView field,
                                                  List<String> names) {
        SupplierDropdownAdapter adapter = new SupplierDropdownAdapter(
                field.getContext(), field, names);
        field.setAdapter(adapter);
        stylePopup(field);
        return adapter;
    }

    private static void stylePopup(MaterialAutoCompleteTextView field) {
        Context context = field.getContext();
        int inset = dp(context, 8);
        GradientDrawable popup = rounded(Color.WHITE, dp(context, 20));
        popup.setStroke(dp(context, 1), POPUP_STROKE);
        field.setDropDownBackgroundDrawable(popup);
        field.setDropDownHorizontalOffset(inset);
        field.setDropDownVerticalOffset(dp(context, 4));
        Runnable sizePopup = () -> field.setDropDownWidth(
                Math.max(dp(context, 180), field.getWidth() - dp(context, 16)));
        if (field.getWidth() > 0) sizePopup.run(); else field.post(sizePopup);
    }

    @Override
    public View getDropDownView(int position, View convertView, ViewGroup parent) {
        TextView row = convertView instanceof TextView
                ? (TextView) convertView : new TextView(getContext());
        row.setText(getItem(position));
        row.setTextSize(16);
        row.setTextColor(INK);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setSingleLine(false);
        row.setHorizontallyScrolling(false);
        row.setMaxLines(3);
        row.setEllipsize(null);
        row.setMinHeight(dp(getContext(), 64));
        row.setPadding(dp(getContext(), 16), dp(getContext(), 8),
                dp(getContext(), 16), dp(getContext(), 8));

        String selected = field.getText() == null ? "" : field.getText().toString();
        if (getItem(position) != null && getItem(position).contentEquals(selected)) {
            row.setTextColor(GREEN);
            row.setBackground(new InsetDrawable(rounded(SELECTED, dp(getContext(), 14)),
                    dp(getContext(), 8), dp(getContext(), 2), dp(getContext(), 8), dp(getContext(), 2)));
        } else {
            row.setBackgroundColor(Color.TRANSPARENT);
        }

        int popupWidth = Math.max(dp(getContext(), 180), field.getWidth() - dp(getContext(), 16));
        row.setLayoutParams(new AbsListView.LayoutParams(popupWidth, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private static GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
