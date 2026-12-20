package com.afrinuts.farmos.ui.plant;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.farm.FarmDialogStyle;

/** The shared Warehouse action sheet: modal, dimmed, and positioned like Farm dialogs. */
final class WarehouseSheet {
    interface Confirm { boolean onConfirm(Dialog dialog); }
    interface Ready { void onReady(Button confirmButton); }
    private WarehouseSheet() { }

    static Dialog show(Activity activity, String title, String subtitle, View content,
                       String cancelText, String confirmText, Confirm confirm) {
        return show(activity,title,subtitle,content,cancelText,confirmText,confirm,null);
    }

    static Dialog show(Activity activity, String title, String subtitle, View content,
                       String cancelText, String confirmText, Confirm confirm, Ready ready) {
        return showInternal(activity,title,subtitle,content,cancelText,confirmText,confirm,ready,false);
    }

    static Dialog showScrollableActions(Activity activity,String title,String subtitle,View content,
                                        String cancelText,String confirmText,Confirm confirm) {
        return showInternal(activity,title,subtitle,content,cancelText,confirmText,confirm,null,true);
    }

    static Dialog showScrollableActions(Activity activity,String title,String subtitle,View content,
                                        String cancelText,String confirmText,Confirm confirm,Ready ready) {
        return showInternal(activity,title,subtitle,content,cancelText,confirmText,confirm,ready,true);
    }

    private static Dialog showInternal(Activity activity,String title,String subtitle,View content,
                                       String cancelText,String confirmText,Confirm confirm,Ready ready,
                                       boolean scrollActions) {
        Context c = activity;
        float d = c.getResources().getDisplayMetrics().density;
        Dialog dialog = new Dialog(c);
        AdaptiveSheet sheet = new AdaptiveSheet(activity,d);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(d,24),dp(d,24),dp(d,24),dp(d,24));
        sheet.setBackground(FarmDialogStyle.sheetBackground(c));
        sheet.setElevation(dp(d,28));

        FrameLayout header = new FrameLayout(c);
        LinearLayout heading = new LinearLayout(c);
        heading.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = text(c,title,20,0xFF1C1B1A,true);
        titleView.setTypeface(FarmDialogStyle.bold(c));
        if("Print format".equals(title))titleView.setTextColor(0xFF0A5530);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(titleView,new LinearLayout.LayoutParams(-1,dp(d,36)));
        TextView subtitleView = text(c,subtitle,14,0xFF625D55,true);
        LinearLayout.LayoutParams subtitleParams=new LinearLayout.LayoutParams(-1,-2);
        subtitleParams.topMargin=dp(d,8);
        heading.addView(subtitleView,subtitleParams);
        FrameLayout.LayoutParams headingParams=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP|Gravity.START);
        headingParams.rightMargin=dp(d,48);
        header.addView(heading,headingParams);

        ImageButton close = new ImageButton(c);
        close.setImageResource(R.drawable.ic_farm_dialog_close);
        close.setContentDescription("Close dialog");
        close.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        close.setPadding(0,0,0,0);
        close.setBackgroundTintList(null);
        close.clearColorFilter();
        close.setBackground(FarmDialogStyle.closeBackground(c));
        FrameLayout.LayoutParams closeParams=new FrameLayout.LayoutParams(dp(d,36),dp(d,36),Gravity.TOP|Gravity.END);
        header.addView(close,closeParams);
        sheet.addView(header,new LinearLayout.LayoutParams(-1,-2));
        sheet.header=header;

        BoundedScrollView scroll = new BoundedScrollView(c);
        sheet.scroll=scroll;
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0,dp(d,24),0,0);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
        LinearLayout scrollContent=new LinearLayout(c);
        scrollContent.setOrientation(LinearLayout.VERTICAL);
        if(scrollActions) {
            scrollContent.addView(content,new LinearLayout.LayoutParams(-1,-2));
            scroll.addView(scrollContent,new ScrollView.LayoutParams(-1,-2));
        } else scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        sheet.addView(scroll,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout actions=new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setBaselineAligned(false);
        Button cancel=action(c,cancelText,false,d);
        Button save=action(c,confirmText,true,d);
        int actionHeight=dp(d,"Add bay / bin".equals(title)?52:60);
        actions.addView(cancel,new LinearLayout.LayoutParams(0,actionHeight,1));
        LinearLayout.LayoutParams saveParams=new LinearLayout.LayoutParams(0,actionHeight,1);
        saveParams.leftMargin=dp(d,12);
        actions.addView(save,saveParams);
        LinearLayout.LayoutParams actionParams=new LinearLayout.LayoutParams(-1,actionHeight);
        actionParams.topMargin=dp(d,24);
        if(scrollActions) scrollContent.addView(actions,actionParams);
        else { sheet.addView(actions,actionParams); sheet.actions=actions; }

        Window window;
        FrameLayout container=new FrameLayout(c);
        container.setPadding(dp(d,4),dp(d,4),dp(d,4),dp(d,4));
        container.addView(sheet,new FrameLayout.LayoutParams(-1,-2));
        dialog.setContentView(container);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnShowListener(v->{
            Window w=dialog.getWindow();
            if(w==null)return;
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams p=w.getAttributes();
            p.dimAmount=.48f;
            boolean tablet=c.getResources().getConfiguration().smallestScreenWidthDp>=600;
            p.gravity=tablet?Gravity.CENTER:Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;
            p.y=tablet?0:dp(d,16);
            w.setAttributes(p);
            int width=tablet?Math.min(dp(d,620),c.getResources().getDisplayMetrics().widthPixels-dp(d,48))
                    :c.getResources().getDisplayMetrics().widthPixels-dp(d,32);
            w.setLayout(width,WindowManager.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        });
        close.setOnClickListener(v->dialog.dismiss());
        cancel.setOnClickListener(v->dialog.dismiss());
        save.setOnClickListener(v->{if(confirm==null||confirm.onConfirm(dialog))dialog.dismiss();});
        dialog.show();
        if(ready!=null)ready.onReady(save);
        return dialog;
    }

    private static Button action(Context c,String label,boolean primary,float d){
        Button b=new Button(c);
        b.setText(label);
        FarmDialogStyle.styleAction(c,b,primary,false);
        b.setPadding(dp(d,6),0,dp(d,6),0);
        return b;
    }
    private static TextView text(Context c,String value,int size,int color,boolean bold){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));return t;}
    private static GradientDrawable round(int color,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(radius);if(stroke!=0)g.setStroke(1,stroke);return g;}
    private static int dp(float density,float value){return (int)(density*value+.5f);}
    /** Reserve the measured fixed controls before bounding the scrollable content. */
    private static final class AdaptiveSheet extends LinearLayout {
        final Activity activity;
        final float density;
        View header,actions;
        BoundedScrollView scroll;
        AdaptiveSheet(Activity activity,float density){super(activity);this.activity=activity;this.density=density;}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            if(scroll!=null){
                android.graphics.Rect visible=new android.graphics.Rect();
                activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
                int available=visible.height()>0?visible.height():getResources().getDisplayMetrics().heightPixels;
                if(View.MeasureSpec.getMode(heightSpec)!=View.MeasureSpec.UNSPECIFIED)
                    available=Math.min(available,View.MeasureSpec.getSize(heightSpec));
                int width=Math.max(0,View.MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight());
                int exactWidth=View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY);
                int unspecified=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED);
                // Leave room for the window offset, container inset and system resizing.
                int reserved=getPaddingTop()+getPaddingBottom()+dp(density,40);
                if(header!=null){header.measure(exactWidth,unspecified);reserved+=header.getMeasuredHeight();}
                if(actions!=null){actions.measure(exactWidth,unspecified);reserved+=actions.getMeasuredHeight()+dp(density,24);}
                // The window has a 16dp bottom offset and a 4dp container inset.
                scroll.maxHeight=Math.max(0,available-reserved);
            }
            super.onMeasure(widthSpec,heightSpec);
        }
    }
    private static final class BoundedScrollView extends ScrollView {
        int maxHeight=Integer.MAX_VALUE;
        BoundedScrollView(Context c){super(c);}
        @Override protected void onMeasure(int widthMeasureSpec,int heightMeasureSpec){
            int bound=maxHeight;
            if(View.MeasureSpec.getMode(heightMeasureSpec)!=View.MeasureSpec.UNSPECIFIED)
                bound=Math.min(bound,View.MeasureSpec.getSize(heightMeasureSpec));
            super.onMeasure(widthMeasureSpec,View.MeasureSpec.makeMeasureSpec(bound,View.MeasureSpec.AT_MOST));
        }
    }
}
