package com.afrinuts.farmos.ui.finance;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.TextView;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.utils.FinanceDisplay;

/** Shared plain-language status treatment for expense cards and detail. */
final class ExpenseStatePill {
    final String label;
    final int foreground;
    final int background;
    private ExpenseStatePill(String label,int foreground,int background){this.label=label;this.foreground=foreground;this.background=background;}
    static ExpenseStatePill forRecord(ExpenseRecordEntity e,long paid){
        String state=e.state==null?"":e.state;
        if("RETURNED".equals(state))return new ExpenseStatePill("Returned",0xff80601d,0xfff5ebd0);
        if("REJECTED".equals(state))return new ExpenseStatePill("Rejected",0xff9b3b2b,0xfff7e2dc);
        if("APPROVED".equals(state)||"PAID".equals(state)){if(paid>=e.amountTtc)return new ExpenseStatePill("Paid",FinanceHubState.GREEN,0xffe2f0e8);if(paid>0)return new ExpenseStatePill("Partially paid",FinanceHubState.GREEN,0xffe2f0e8);return new ExpenseStatePill("Approved · unpaid",FinanceHubState.GREEN,0xffe2f0e8);}
        if("SUBMITTED".equals(state))return new ExpenseStatePill("Waiting for approval",0xff5e594f,0xffefebe2);
        if("DRAFT".equals(state))return new ExpenseStatePill("Draft",0xff5e594f,0xffefebe2);
        if("DISCARDED".equals(state))return new ExpenseStatePill("Discarded",0xff5e594f,0xffefebe2);
        if("REVERSED".equals(state))return new ExpenseStatePill("Reversed",0xff5e594f,0xffefebe2);
        return new ExpenseStatePill("Expense",0xff5e594f,0xffefebe2);
    }
    static void apply(TextView pill,ExpenseStatePill value,int radiusDp){pill.setText(value.label);pill.setTextColor(value.foreground);GradientDrawable bg=new GradientDrawable();bg.setColor(value.background);bg.setCornerRadius(pill.getResources().getDisplayMetrics().density*radiusDp);pill.setBackground(bg);}
}
