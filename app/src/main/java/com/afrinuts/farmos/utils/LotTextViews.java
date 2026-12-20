package com.afrinuts.farmos.utils;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.widget.TextView;

public final class LotTextViews {
    private LotTextViews() {}

    public static void wrap(TextView view) {
        view.setSingleLine(false);
        view.setMaxLines(Integer.MAX_VALUE);
        view.setEllipsize(null);
    }

    public static void headline(TextView view,String full,String programme) {
        String shortId=LotDisplay.shortId(full,programme);
        String text=shortId;
        if(full!=null && !full.trim().isEmpty() && !shortId.equals(full)) text+="\n"+full;
        SpannableString styled=new SpannableString(text);
        if(text.length()>shortId.length()){
            int start=shortId.length()+1;
            styled.setSpan(new RelativeSizeSpan(.65f),start,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(new StyleSpan(Typeface.NORMAL),start,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        wrap(view);
        view.setText(styled);
    }
}
