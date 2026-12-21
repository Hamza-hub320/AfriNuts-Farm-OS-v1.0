package com.afrinuts.farmos.utils;

import android.view.View;
import android.view.ViewGroup;
import com.google.android.material.textfield.TextInputLayout;

/** Shared tablet search appearance for the Farm master panes. */
public final class TabletSearch {
    private TabletSearch() {}

    public static void style(View root, int layoutId) {
        TextInputLayout search = root.findViewById(layoutId);
        if (search == null) return;
        int height = Math.round(52 * root.getResources().getDisplayMetrics().density);
        search.setBoxBackgroundColor(0xFFF2EDE4);
        search.setBoxStrokeColor(0xFFE1D6C3);
        search.setMinimumHeight(height);
        ViewGroup.LayoutParams params = search.getLayoutParams();
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        search.setLayoutParams(params);
        if (search.getEditText() != null) {
            search.getEditText().setMinHeight(height);
            search.getEditText().setGravity(android.view.Gravity.CENTER_VERTICAL);
        }
        if (search.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) search.getParent();
            parent.setClipChildren(false);
            parent.setClipToPadding(false);
        }
    }
}
