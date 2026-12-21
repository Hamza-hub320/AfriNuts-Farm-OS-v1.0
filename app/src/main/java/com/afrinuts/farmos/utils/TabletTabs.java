package com.afrinuts.farmos.utils;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import com.google.android.material.tabs.TabLayout;

/** Tablet presentation for the existing pager tabs. */
public final class TabletTabs {
    private TabletTabs() {}

    public static void fill(TabLayout tabs) {
        if (!(tabs.getParent() instanceof ViewGroup) || tabs.getTabCount() == 0) return;
        ViewGroup parent = (ViewGroup) tabs.getParent();
        int index = parent.indexOfChild(tabs);
        LinearLayout track = new LinearLayout(tabs.getContext());
        track.setBackgroundResource(R.drawable.bg_plant_tablet_tabs);
        track.setElevation(tabs.getElevation());
        track.setBaselineAligned(false);
        Typeface font = ResourcesCompat.getFont(tabs.getContext(), R.font.manrope_extrabold);
        for (int i = 0; i < tabs.getTabCount(); i++) {
            final int position = i;
            TextView label = new TextView(tabs.getContext());
            label.setText(tabs.getTabAt(i).getText());
            label.setGravity(Gravity.CENTER);
            label.setTextSize(15);
            label.setTypeface(font);
            label.setBackgroundResource(R.drawable.tab_selector_pill);
            label.setFocusable(true);
            label.setOnClickListener(v -> {
                TabLayout.Tab tab = tabs.getTabAt(position);
                if (tab != null) tab.select();
            });
            track.addView(label, new LinearLayout.LayoutParams(0, -1, 1));
        }
        Runnable update = () -> {
            for (int i = 0; i < track.getChildCount(); i++) {
                TextView label = (TextView) track.getChildAt(i);
                boolean selected = i == tabs.getSelectedTabPosition();
                label.setSelected(selected);
                label.setTextColor(selected ? 0xFFFFFFFF : 0xFF59544C);
            }
        };
        ViewGroup.LayoutParams params = tabs.getLayoutParams();
        tabs.setVisibility(View.GONE);
        parent.addView(track, index, params);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) { update.run(); }
            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { update.run(); }
        });
        update.run();
    }
}
