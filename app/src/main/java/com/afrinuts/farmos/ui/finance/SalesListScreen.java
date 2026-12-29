package com.afrinuts.farmos.ui.finance;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.BaseHubActivity;
import com.afrinuts.farmos.ui.auth.LoginActivity;
import com.afrinuts.farmos.ui.settings.SettingsActivity;
import com.afrinuts.farmos.ui.users.UsersListActivity;
import com.afrinuts.farmos.ui.farm.FarmDialogStyle;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.utils.*;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.*;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;

public abstract class SalesListScreen extends SaleDetailScreen {
    protected void overview(){
        long outstanding=0, upfront=0, overdue=0, month=0, oldest=0; int invoices=0, pending=0, late=0;
        List<JsonObject> attention=new ArrayList<>();
        String current=LocalDate.now().toString().substring(0,7);
        for(JsonObject s:sales()){
            long due=FinanceDisplay.number(s,"outstanding"), expected=FinanceDisplay.number(s,"expectedUpfront"), paid=FinanceDisplay.number(s,"received");
            long shortfall=Math.max(0,expected-paid), days=FinanceDisplay.overdueDays(s);
            boolean blocked=attentionBlocked(s);
            if(blocked || days>0)attention.add(s);
            if(FinanceDisplay.flag(s,"isSimulation"))continue;
            if(!FinanceState.str(s,"invoiceNumber").isEmpty()){outstanding+=due;if(due>0)invoices++;}
            if(shortfall>0 && FinanceDisplay.flag(s,"approved") && FinanceDisplay.number(s,"dispatchedAt")==0){upfront+=shortfall;pending++;}
            if(days>0){overdue+=due;late++;oldest=Math.max(oldest,days);}
            Set<String> reversed=new HashSet<>();
            for(JsonElement e:FinanceDisplay.array(s,"events")) if("RECEIPT_REVERSAL".equals(FinanceState.str(e.getAsJsonObject(),"kind")))reversed.add(FinanceState.str(e.getAsJsonObject(),"reversesId"));
            for(JsonElement e:FinanceDisplay.array(s,"events")){
                JsonObject r=e.getAsJsonObject();
                if("RECEIPT".equals(FinanceState.str(r,"kind"))&&!reversed.contains(FinanceState.str(r,"id"))&&FinanceState.str(r,"valueDate").startsWith(current))
                    month+=FinanceDisplay.number(r,"amountFcfa");
            }
        }
        String monthName=LocalDate.now().getMonth().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH);
        metricPair("Receivables outstanding",outstanding,
            invoices==0?"no invoiced sales unpaid":invoices+" invoiced "+plural(invoices,"sale","sales")+" unpaid",GREEN,
            "Received this month",month,month==0?"no receipts yet in "+monthName:"by bank value date",WHITE);
        metricPair("Upfront pending",upfront,
            pending==0?"no dispatch held":pending+" "+plural(pending,"sale","sales")+" · dispatch held until recorded received",AMBER,
            "Overdue",overdue,late==0?"nothing overdue":late+" "+plural(late,"balance","balances")+" · oldest "+oldest+" "+plural(oldest,"day","days")+" past due",RED);
        LinearLayout headingRow=row();
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        headingRow.setPadding(0,dp(8),0,dp(4));
        headingRow.addView(label("Needs attention",20,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        headingRow.addView(label(String.valueOf(attention.size()),15,MUTED,true));
        content.addView(headingRow);
        attention.sort((a,b)->{
            boolean ap=attentionBlocked(a),bp=attentionBlocked(b);
            if(ap!=bp)return ap?-1:1;
            return Long.compare(FinanceDisplay.overdueDays(b),FinanceDisplay.overdueDays(a));
        });
        if(attention.isEmpty())content.addView(cardText("Nothing needs attention",WHITE));
        for(JsonObject s:attention) content.addView(attentionCard(s));
    }
    protected View attentionCard(JsonObject sale){
        boolean blocked=attentionBlocked(sale);
        int accent=blocked?0xff80601d:0xffb3402a;
        int tint=blocked?BUTTON_SAND:RED;
        long days=FinanceDisplay.overdueDays(sale);
        long amount=blocked?Math.max(0,FinanceDisplay.number(sale,"expectedUpfront")-FinanceDisplay.number(sale,"received")):FinanceDisplay.number(sale,"outstanding");
        LinearLayout surface=card(0xfffafafa);
        GradientDrawable border=bg(0xfffafafa,22);
        border.setStroke(dp(1),0xffe9e1cf);
        surface.setBackground(border);
        surface.setPadding(dp(14),dp(14),dp(14),dp(14));
        LinearLayout line=row();
        line.setGravity(Gravity.TOP);
        ImageView icon=new ImageView(this);
        icon.setImageResource(blocked?R.drawable.ic_attention_lock:R.drawable.ic_attention_clock);
        icon.setColorFilter(accent);
        icon.setBackground(bg(tint,14));
        icon.setPadding(dp(11),dp(11),dp(11),dp(11));
        line.addView(icon,dp(48),dp(48));
        LinearLayout description=column();
        description.setPadding(dp(10),0,dp(4),0);
        description.addView(label(blocked?"Dispatch blocked":"Balance overdue",16,INK,true));
        String buyer=FinanceState.str(sale,"buyerName");
        if(FinanceDisplay.flag(sale,"isSimulation"))buyer+=" · SIM";
        description.addView(label(buyer,14,MUTED,false));
        description.addView(label(shortLot(sale),14,MUTED,false));
        line.addView(description,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout figures=column();
        figures.setGravity(Gravity.RIGHT);
        TextView value=label(FinanceDisplay.money(amount),16,INK,true);
        value.setGravity(Gravity.RIGHT);
        figures.addView(value);
        TextView unit=label(blocked?"FCFA upfront":"FCFA · "+days+" "+plural(days,"day","days"),13,MUTED,false);
        unit.setGravity(Gravity.RIGHT);
        figures.addView(unit);
        TextView state=label(blocked?"UPFRONT PENDING":"OVERDUE",11,accent,true);
        state.setGravity(Gravity.CENTER);
        state.setPadding(dp(8),dp(3),dp(8),dp(3));
        state.setBackground(bg(tint,30));
        figures.addView(state);
        line.addView(figures,new LinearLayout.LayoutParams(-2,-2));
        surface.addView(line);
        surface.setOnClickListener(v->focusedDetail(sale,blocked));
        return surface;
    }
    protected boolean attentionBlocked(JsonObject s){
        return FinanceState.dispatchNeedsAttention(FinanceDisplay.flag(s,"approved"),
            FinanceDisplay.number(s,"expectedUpfront"),FinanceDisplay.number(s,"received"),
            FinanceDisplay.number(s,"dispatchedAt"),s.has("waiver") && s.get("waiver").isJsonObject());
    }
    protected String plural(long count,String one,String many){return count==1?one:many;}
    protected void metricPair(String a,long av,String sub,int color,String b,long bv,String sub2,int color2){
        LinearLayout row=new LinearLayout(this) {
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                super.onMeasure(widthSpec,heightSpec);
                if(getChildCount()!=3)return;
                View leftCard=getChildAt(0),rightCard=getChildAt(2);
                int height=Math.max(leftCard.getMeasuredHeight(),rightCard.getMeasuredHeight());
                for(View card:new View[]{leftCard,rightCard})
                    card.measure(View.MeasureSpec.makeMeasureSpec(card.getMeasuredWidth(),View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            }
        };
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);
        left.setMargins(0,dp(6),0,dp(6));
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);
        right.setMargins(0,dp(6),0,dp(6));
        row.addView(metric(a,av,sub,color),left);
        row.addView(new View(this),dp(8),1);
        row.addView(metric(b,bv,sub2,color2),right);
        content.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    protected LinearLayout metric(String title,long value,String sub,int color){
        LinearLayout box=card(color);int fg=color==GREEN?WHITE:INK;
        box.setMinimumHeight(dp(color==AMBER || color==RED ? 190 : 144));
        if(color==GREEN){
            GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff147747,GREEN});
            gradient.setCornerRadius(dp(22));box.setBackground(gradient);
        } else if(color==AMBER || color==RED) {
            GradientDrawable outline=bg(color,22);
            outline.setStroke(dp(1),color==AMBER?0xffe2d3a8:0xffe3b4a7);
            box.setBackground(outline);
        }
        box.addView(label(title,14,fg,true));
        TextView amount=label(FinanceDisplay.money(value),24,color==RED?0xffb3402a:fg,true);
        amount.setMaxLines(1);
        amount.setHorizontallyScrolling(false);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            amount,12,24,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        box.addView(amount);
        if(color==AMBER || color==RED){
            TextView currency=label("FCFA",13,fg,false);
            LinearLayout.LayoutParams currencyParams=new LinearLayout.LayoutParams(-1,-2);
            currencyParams.topMargin=dp(10);
            box.addView(currency,currencyParams);
            TextView status=label(sub,13,fg,false);
            LinearLayout.LayoutParams statusParams=new LinearLayout.LayoutParams(-1,-2);
            statusParams.topMargin=dp(12);
            box.addView(status,statusParams);
        } else {
            box.addView(label("FCFA · "+sub,13,fg,false));
        }
        return box;
    }
    protected LinearLayout textMetric(String title,String value,String sub,int color){
        LinearLayout box=card(color);int fg=color==GREEN?WHITE:INK;
        box.setMinimumHeight(dp(144));
        box.addView(label(title,14,fg,true));
        TextView amount=label(value,24,fg,true);
        amount.setMaxLines(1);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            amount,12,24,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        box.addView(amount);
        box.addView(label(sub,13,fg,false));
        return box;
    }
    protected void mySalesMetrics(List<JsonObject> sorted){
        long outstanding=0;int unpaid=0;List<JsonObject> awaiting=new ArrayList<>();
        for(JsonObject sale:sorted){
            long due=FinanceDisplay.number(sale,"outstanding");
            if(!FinanceState.str(sale,"invoiceNumber").isEmpty()&&due>0){outstanding+=due;unpaid++;}
            if(upfrontPending(sale))awaiting.add(sale);
        }
        String awaitingSub=awaiting.isEmpty()?"No dispatch held":"Dispatch held — "+
            FinanceState.str(awaiting.get(0),"buyerName")+(awaiting.size()>1?" +"+(awaiting.size()-1)+" more":"");
        LinearLayout row=new LinearLayout(this){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                super.onMeasure(widthSpec,heightSpec);
                if(getChildCount()!=3)return;
                View left=getChildAt(0),right=getChildAt(2);int height=Math.max(left.getMeasuredHeight(),right.getMeasuredHeight());
                left.measure(View.MeasureSpec.makeMeasureSpec(left.getMeasuredWidth(),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
                right.measure(View.MeasureSpec.makeMeasureSpec(right.getMeasuredWidth(),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            }
        };
        row.setOrientation(LinearLayout.HORIZONTAL);row.setBaselineAligned(false);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(0,dp(6),0,dp(6));
        row.addView(metric("My sales outstanding",outstanding,unpaid==0?"none of my sales unpaid":unpaid+" of my sales unpaid",GREEN),lp);
        row.addView(new View(this),dp(8),1);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,-2,1);rp.setMargins(0,dp(6),0,dp(6));
        row.addView(textMetric("Awaiting upfront",awaiting.size()+" "+plural(awaiting.size(),"sale","sales"),awaitingSub,WHITE),rp);
        content.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    protected void salesList(){
        List<JsonObject> all=sales();
        boolean ownSales="COMMERCIAL_DIRECTOR".equals(capacity);
        if(ownSales)filter="All";
        com.google.android.material.chip.ChipGroup chips=new com.google.android.material.chip.ChipGroup(this){
            @Override protected void onMeasure(int width,int height){
                int available=View.MeasureSpec.getSize(width);
                super.onMeasure(View.MeasureSpec.makeMeasureSpec(Math.min(available,dp(340)),View.MeasureSpec.EXACTLY),height);
            }
        };
        chips.setSingleSelection(false);
        chips.setChipSpacingHorizontal(dp(6));chips.setChipSpacingVertical(dp(4));
        for(String name:new String[]{"All","Upfront pending","Overdue","Closed"}){
            int count=0;for(JsonObject sale:all)if(matches(sale,name))count++;
            com.google.android.material.chip.Chip chip=new com.google.android.material.chip.Chip(this);
            chip.setText(name+" "+count);chip.setTextSize(13);
            chip.setTypeface(ResourcesCompat.getFont(this,R.font.manrope_semibold));
            chip.setTextColor(filter.equals(name)?WHITE:MUTED);
            chip.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(filter.equals(name)?INK:0xfff7f3eb));
            chip.setChipStrokeColor(android.content.res.ColorStateList.valueOf(0xffe4dac5));
            chip.setChipStrokeWidth(filter.equals(name)?0:dp(1));
            chip.setChipMinHeight(dp(40));chip.setEnsureMinTouchTargetSize(false);chip.setCheckable(false);
            chip.setOnClickListener(v->{filter=name;render();});
            chips.addView(chip);
        }
        if(!ownSales)content.addView(chips,new LinearLayout.LayoutParams(-1,-2));
        all.sort((a,b)->{
            int pa=priority(a),pb=priority(b);if(pa!=pb)return Integer.compare(pa,pb);
            if(pa==0)return Long.compare(FinanceDisplay.overdueDays(b),FinanceDisplay.overdueDays(a));
            String ad=dueDate(a),bd=dueDate(b);
            if(!ad.isEmpty()||!bd.isEmpty()){
                if(ad.isEmpty())return 1;if(bd.isEmpty())return -1;
                int date=ad.compareTo(bd);if(date!=0)return date;
            }
            return Long.compare(FinanceDisplay.number(b,"createdAt"),FinanceDisplay.number(a,"createdAt"));
        });
        if(ownSales){
            mySalesMetrics(all);
            LinearLayout heading=row();heading.setGravity(Gravity.CENTER_VERTICAL);heading.setPadding(0,dp(8),0,dp(4));
            heading.addView(label("My sales",20,INK,true),new LinearLayout.LayoutParams(0,-2,1));
            heading.addView(label(all.size()+" "+plural(all.size(),"sale","sales"),13,MUTED,true));content.addView(heading);
        }
        int shown=0;
        for(JsonObject sale:all)if(matches(sale,filter)){
            if(++shown>100){content.addView(label("Showing first 100 matching sales",13,MUTED,false));break;}
            content.addView(saleCard(sale));
        }
        if(shown==0)content.addView(cardText(all.isEmpty()
            ?(ownSales?"No sales yet — a sale you create appears here when a buyer accepts an offer.":"No sales yet — a sale appears here when a buyer accepts an offer.")
            :"No sales match this filter.",WHITE));
        if(ownSales){
            LinearLayout note=row();note.setGravity(Gravity.TOP);note.setPadding(dp(2),dp(10),dp(2),dp(4));
            ImageView lock=new ImageView(this);lock.setImageResource(R.drawable.ic_attention_lock);lock.setColorFilter(0xff80601d);
            LinearLayout.LayoutParams icon=new LinearLayout.LayoutParams(dp(16),dp(16));icon.topMargin=dp(2);note.addView(lock,icon);
            TextView copy=label("Payment status for your sales only. Receipts are recorded by CFO/CEO in the Finance hub — if a buyer says they have paid, tell Sekou or Hamza and the status updates here once recorded.",11,MUTED,false);
            copy.setPadding(dp(8),0,0,0);note.addView(copy,new LinearLayout.LayoutParams(0,-2,1));content.addView(note);
        }
    }
    protected LinearLayout saleCard(JsonObject sale){
        LinearLayout card=card(0xfffafafa);
        GradientDrawable surface=bg(0xfffafafa,22);surface.setStroke(dp(1),0xffe9e1cf);
        card.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x180e6b3c),surface,null));
        card.setPadding(dp(16),dp(14),dp(16),dp(14));
        boolean invoiced=!FinanceState.str(sale,"invoiceNumber").isEmpty();
        long total=FinanceDisplay.number(sale,"totalFcfa"), outstanding=FinanceDisplay.number(sale,"outstanding");
        LinearLayout top=row();top.setGravity(Gravity.TOP);
        LinearLayout left=column(),right=column();right.setGravity(Gravity.END);
        left.addView(label(FinanceState.str(sale,"buyerName"),16,INK,true));
        TextView lot=label(shortLot(sale),13,MUTED,false);
        lot.setPadding(0,dp(2),0,0);left.addView(lot);
        TextView productWeight=label(product(sale),13,MUTED,false);
        productWeight.setPadding(0,0,0,dp(2));left.addView(productWeight);
        TextView amount=label(FinanceDisplay.money(invoiced?outstanding:total),17,INK,true);
        amount.setGravity(Gravity.END);
        amount.setMaxLines(1);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            amount,12,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        right.addView(amount,new LinearLayout.LayoutParams(-1,-2));
        TextView currency=label(invoiced?"FCFA outstanding":"FCFA agreed",12,MUTED,false);
        currency.setGravity(Gravity.END);right.addView(currency,new LinearLayout.LayoutParams(-1,-2));
        TextView tag=label(stateLabel(sale),10,stateTextColor(sale),true);
        tag.setGravity(Gravity.CENTER);
        tag.setPadding(dp(8),dp(4),dp(8),dp(4));
        tag.setBackground(bg(stateBackground(sale),20));
        LinearLayout.LayoutParams tagParams=new LinearLayout.LayoutParams(-2,-2);
        tagParams.topMargin=dp(3);right.addView(tag,tagParams);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
        lp.rightMargin=dp(8);top.addView(left,lp);
        top.addView(right,new LinearLayout.LayoutParams(0,-2,1));
        card.addView(top);
        if(invoiced){
            bar(card,sale);
            LinearLayout footer=row();footer.setGravity(Gravity.CENTER_VERTICAL);
            TextView paid=label("Paid "+FinanceDisplay.money(FinanceDisplay.number(sale,"received"))
                +" of "+FinanceDisplay.money(total),12,MUTED,true);
            TextView milestone=label(milestone(sale),12,MUTED,true);milestone.setGravity(Gravity.END);
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,-2,1);
            fp.rightMargin=dp(6);footer.addView(paid,fp);
            footer.addView(milestone,new LinearLayout.LayoutParams(0,-2,1));card.addView(footer);
        } else {
            LinearLayout footer=row();footer.setGravity(Gravity.CENTER_VERTICAL);
            footer.addView(label("Not invoiced yet",12,MUTED,true),new LinearLayout.LayoutParams(0,-2,1));
            int percent=(int)FinanceDisplay.number(sale,"upfrontPercent");
            footer.addView(label("Terms "+percent+" / "+(100-percent),12,MUTED,true));
            card.addView(footer);
        }
        long credit=FinanceDisplay.number(sale,"credit");
        if(credit>0)card.addView(label("Buyer credit · "+money(credit),13,GREEN,true));
        card.setOnClickListener(v->detail(sale));return card;
    }
    protected boolean upfrontPending(JsonObject sale){
        return FinanceDisplay.flag(sale,"approved")
            && FinanceDisplay.number(sale,"expectedUpfront")>FinanceDisplay.number(sale,"received")
            && FinanceDisplay.number(sale,"dispatchedAt")==0;
    }
    protected boolean matches(JsonObject sale,String f){
        switch(f){
            case "Upfront pending":return upfrontPending(sale);
            case "Overdue":return FinanceDisplay.overdueDays(sale)>0;
            case "Closed":return "RECONCILED".equals(FinanceState.str(sale,"state"));
            default:return true;
        }
    }
    protected int priority(JsonObject sale){
        return FinanceDisplay.overdueDays(sale)>0?0:upfrontPending(sale)?1:matches(sale,"Closed")?3:2;
    }
    protected String shortLot(JsonObject sale){
        JsonArray batches=FinanceDisplay.array(sale,"batches");if(batches.size()==0)return FinanceState.str(sale,"offerId");
        String id=FinanceState.str(batches.get(0).getAsJsonObject(),"batchId");
        String[] parts=id.split("-");return parts.length>2?"LOT-"+parts[parts.length-1]:id;
    }
    protected String product(JsonObject sale){
        JsonArray batches=FinanceDisplay.array(sale,"batches");
        boolean packed=batches.size()>0&&FinanceDisplay.flag(batches.get(0).getAsJsonObject(),"packed");
        double weight=0;
        try{if(sale.has("totalWeightKg"))weight=sale.get("totalWeightKg").getAsDouble();}catch(Exception ignored){}
        if(weight<=0)for(JsonElement element:batches){
            JsonObject batch=element.getAsJsonObject();
            for(String key:new String[]{"saleWeightKg","packedWeightKg","weightKg","rawWeightKg"}){
                try{double value=batch.get(key).getAsDouble();if(value>0){weight+=value;break;}}catch(Exception ignored){}
            }
        }
        return (packed?"Kernel":"RCN")+" · "+FinanceDisplay.money(FinanceState.wholeFcfa(weight))+" kg";
    }
    protected String stateLabel(JsonObject sale){
        if("COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved"))return "PENDING APPROVAL — CFO/CEO";
        String state=FinanceState.str(sale,"state").replace('_',' ');
        if(FinanceDisplay.overdueDays(sale)>0)return state+" · OVERDUE";
        if(!"AGREED".equals(state)&&!"RECONCILED".equals(state)
            &&!FinanceDisplay.flag(sale,"upfrontReceived"))return state+" · UPFRONT PENDING";
        return state;
    }
    protected int stateBackground(JsonObject sale){
        if("COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved"))return 0xffeae5dc;
        if(FinanceDisplay.overdueDays(sale)>0)return RED;
        String state=FinanceState.str(sale,"state");
        if("RECONCILED".equals(state))return GREEN;
        if("AGREED".equals(state))return 0xffeae5dc;
        if(!FinanceDisplay.flag(sale,"upfrontReceived"))return AMBER;
        return 0xffdcece2;
    }
    protected int stateTextColor(JsonObject sale){
        if("COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved"))return MUTED;
        if(FinanceDisplay.overdueDays(sale)>0)return 0xffb3402a;
        String state=FinanceState.str(sale,"state");
        if("RECONCILED".equals(state))return WHITE;
        if("AGREED".equals(state))return MUTED;
        return !FinanceDisplay.flag(sale,"upfrontReceived")?0xff80601d:GREEN;
    }
    protected String dueDate(JsonObject sale){
        return FinanceDisplay.balanceDueDate(sale);
    }
    protected String balanceTerm(JsonObject sale){
        int days=FinanceDisplay.balanceDueDays(sale);
        return days==0?"balance due on delivery":"balance due "+days+" "+plural(days,"day","days")+" after delivery";
    }
    protected String milestone(JsonObject sale){
        if(matches(sale,"Closed"))return "Closed";
        if(upfrontPending(sale))return "Dispatch held";
        String due=dueDate(sale);
        if(!due.isEmpty())return "Balance due "+LocalDate.parse(due).format(
            java.time.format.DateTimeFormatter.ofPattern("d MMM",Locale.ENGLISH));
        return FinanceDisplay.number(sale,"dispatchedAt")>0?"Awaiting delivery":"";
    }
    protected void bar(LinearLayout box,JsonObject sale){
        long total=FinanceDisplay.number(sale,"totalFcfa"),paid=FinanceDisplay.number(sale,"received");
        View track=new View(this){
            private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                float radius=dp(5),width=getWidth(),height=getHeight();
                paint.setColor(SAND);canvas.drawRoundRect(0,0,width,height,radius,radius,paint);
                float fraction=total<=0?0:Math.max(0,Math.min(1,(float)((double)paid/total)));
                if(fraction>0){paint.setColor(GREEN);canvas.drawRoundRect(0,0,width*fraction,height,radius,radius,paint);}
            }
        };
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(8));
        p.topMargin=dp(12);p.bottomMargin=dp(4);box.addView(track,p);
    }
}
