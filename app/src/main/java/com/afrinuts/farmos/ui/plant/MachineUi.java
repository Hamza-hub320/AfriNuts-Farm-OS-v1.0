package com.afrinuts.farmos.ui.plant;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.repository.MachineStore;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class MachineUi {
    static final int INK=0xff1c1b1a,MUTED=0xff59544c,GREEN=0xff0e6b3c,SAND=0xfff6f1e7,LINE=0xffe9e1cf,WHITE=0xffffffff,PALE=0xffdcece2,RED=0xffb3402a;
    static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable bg(Context c,int color,int radius,int border){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));if(border!=0)d.setStroke(dp(c,1),border);return d;}
    static TextView text(Context c,String s,float size,int color,boolean bold){
        TextView t=new TextView(c);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(ResourcesCompat.getFont(c,bold?R.font.manrope_extrabold:R.font.manrope_medium));return t;
    }
    static LinearLayout column(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(1);return l;}
    static LinearLayout row(Context c){LinearLayout l=new LinearLayout(c);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    static void pad(View v,int n){Context c=v.getContext();int p=dp(c,n);v.setPadding(p,p,p,p);}
    static void add(LinearLayout l,View v,int w,int h,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w<0?w:dp(l.getContext(),w),h<0?h:dp(l.getContext(),h));p.topMargin=dp(l.getContext(),top);l.addView(v,p);}
    static void weight(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    static void gap(LinearLayout l,int n){l.addView(new View(l.getContext()),new LinearLayout.LayoutParams(dp(l.getContext(),n),1));}
    static LinearLayout card(Context c){LinearLayout l=column(c);l.setBackground(bg(c,WHITE,24,LINE));pad(l,20);return l;}
    static void line(LinearLayout l){View v=new View(l.getContext());v.setBackgroundColor(LINE);add(l,v,-1,1,12);}
    static TextView pill(Context c,String s,int color,int ink){TextView t=text(c,s,12,ink,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(c,12),dp(c,6),dp(c,12),dp(c,6));t.setBackground(bg(c,color,99,0));return t;}
    static Button button(Context c,String s,boolean primary){Button b=new Button(c);b.setText(s);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(primary?WHITE:INK);b.setStateListAnimator(null);b.setElevation(0);b.setTranslationZ(0);b.setBackgroundTintList(null);b.setBackground(bg(c,primary?GREEN:0xffeee5d5,99,0));b.setMinWidth(0);b.setPadding(dp(c,8),0,dp(c,8),0);return b;}
    static String date(long v){return v<=0?"Not recorded":new SimpleDateFormat("dd MMM yyyy",Locale.getDefault()).format(new Date(v));}
    static String time(long v){return new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(v));}
    static String num(double n){return new java.text.DecimalFormat("#,##0.#").format(n);}
    static int machineIcon(int stage){
        switch(stage){
            case 3:return R.drawable.ic_machine_3;
            case 4:return R.drawable.ic_machine_4;
            case 5:return R.drawable.ic_machine_5;
            case 6:return R.drawable.ic_machine_6;
            case 7:return R.drawable.ic_machine_7;
            case 8:return R.drawable.ic_machine_8;
            case 9:return R.drawable.ic_machine_9;
            default:return R.drawable.ic_factory;
        }
    }
    static String status(String s){return s==null||s.isEmpty()||s.equals("UNKNOWN")?"Not recorded":s;}
    static TextView statusPill(Context c,String s){String x=status(s);return pill(c,x,"RUNNING".equals(s)?PALE:"DOWN".equals(s)?0xfff6ded8:SAND,"RUNNING".equals(s)?GREEN:"DOWN".equals(s)?RED:MUTED);}
    static LinearLayout stat(Context c,String label,String value,boolean primary){
        LinearLayout l=column(c);pad(l,12);l.setMinimumHeight(dp(c,86));l.setBackground(bg(c,primary?GREEN:WHITE,20,primary?0:LINE));
        add(l,text(c,label,12,primary?WHITE:MUTED,true),-1,-2,0);add(l,text(c,value,18,primary?WHITE:INK,true),-1,-2,6);return l;
    }
    static int total(int[] minutes){int t=0;for(int n:minutes)t+=n;return t;}
    static String duration(int m){return String.format(Locale.ROOT,"%d h %02d",m/60,m%60);}
    static void causeRows(LinearLayout card,int[] mins,boolean shares){
        Context c=card.getContext();int total=total(mins),max=0;for(int n:mins)max=Math.max(max,n);
        for(int i=0;i<4;i++){
            LinearLayout r=row(c);TextView label=text(c,MachineStore.CAUSES[i]+(shares?" · "+String.format(Locale.US,"%.1f%%",total>0?100.0*mins[i]/total:0):""),13,MUTED,true);
            r.addView(label,new LinearLayout.LayoutParams(0,-2,1.5f));gap(r,8);
            FrameLayout track=new FrameLayout(c);track.setBackground(bg(c,0xffeee5d5,99,0));
            if(max>0&&mins[i]>0){View fill=new View(c);fill.setBackground(bg(c,GREEN,99,0));track.addView(fill,new FrameLayout.LayoutParams(dp(c,70.0f*mins[i]/max),dp(c,7)));}
            r.addView(track,new LinearLayout.LayoutParams(dp(c,70),dp(c,7)));gap(r,8);
            TextView value=text(c,shares?duration(mins[i]):mins[i]+" min",13,INK,true);value.setGravity(Gravity.END);r.addView(value,new LinearLayout.LayoutParams(dp(c,56),-2));
            add(card,r,-1,-2,12);
            if(i<3){View divider=new View(c);divider.setBackgroundColor(LINE);add(card,divider,-1,1,8);}
        }
    }
    static void fact(LinearLayout card,String label,String value){Context c=card.getContext();LinearLayout r=row(c);weight(r,text(c,label,14,MUTED,false));TextView v=text(c,value,14,INK,true);v.setGravity(Gravity.END);weight(r,v);add(card,r,-1,-2,12);line(card);}
    private MachineUi(){}
}
