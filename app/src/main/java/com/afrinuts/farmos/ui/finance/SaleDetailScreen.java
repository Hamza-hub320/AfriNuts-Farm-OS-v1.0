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

public abstract class SaleDetailScreen extends FinanceAuditScreen {
    protected LinearLayout detailCard(){
        LinearLayout card=card(0xfffafafa);
        GradientDrawable surface=bg(0xfffafafa,24);
        surface.setStroke(dp(1),0xffe9e1cf);card.setBackground(surface);
        card.setPadding(dp(18),dp(16),dp(18),dp(16));return card;
    }
    protected TextView detailPill(String value,int foreground,int background,boolean outline){
        TextView pill=label(value,13,foreground,true);
        pill.setGravity(Gravity.CENTER);pill.setPadding(dp(12),dp(6),dp(12),dp(6));
        GradientDrawable surface=bg(background,30);
        if(outline)surface.setStroke(dp(1),0xffe4dac5);
        pill.setBackground(surface);return pill;
    }
    protected ImageView circleIcon(int resource,String description){
        ImageView icon=new ImageView(this);icon.setImageResource(resource);
        icon.setColorFilter(INK);icon.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable surface=bg(0xfffafafa,30);surface.setStroke(dp(1),0xffe4dac5);
        icon.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x180e6b3c),surface,null));
        icon.setContentDescription(description);return icon;
    }
    protected String fullLot(JsonObject sale){
        JsonArray batches=FinanceDisplay.array(sale,"batches");List<String> ids=new ArrayList<>();
        for(JsonElement e:batches)if(e.isJsonObject())ids.add(FinanceState.str(e.getAsJsonObject(),"batchId"));
        return ids.isEmpty()?FinanceState.str(sale,"offerId"):android.text.TextUtils.join(" · ",ids);
    }
    protected String detailProduct(JsonObject sale){
        String value=product(sale);
        JsonArray batches=FinanceDisplay.array(sale,"batches");long units=0;boolean known=false;
        for(JsonElement e:batches){
            JsonObject batch=e.getAsJsonObject();
            for(String key:new String[]{"cartonCount","bagCount","bags"}){
                if(batch.has(key)&&!batch.get(key).isJsonNull()){
                    long n=FinanceDisplay.number(batch,key);if(n>0){units+=n;known=true;break;}
                }
            }
        }
        if(known)value+=" · "+units+(value.startsWith("Kernel")?" cartons":" bags");
        return value;
    }
    protected String displayWhen(JsonObject item,String key){
        if(item==null||!item.has(key)||item.get(key).isJsonNull())return "";
        try{
            String raw=item.get(key).getAsString();
            LocalDate date;
            if(raw.matches("[0-9]{10,13}")){
                long time=Long.parseLong(raw);if(time<100000000000L)time*=1000;
                date=java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            }else date=LocalDate.parse(raw.substring(0,Math.min(10,raw.length())));
            return date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH));
        }catch(Exception ignored){return "";}
    }
    protected String joined(String... values){
        List<String> parts=new ArrayList<>();for(String value:values)if(value!=null&&!value.isEmpty())parts.add(value);
        return android.text.TextUtils.join(" · ",parts);
    }
    protected Map<String,JsonObject> reversals(JsonObject sale){
        Map<String,JsonObject> result=new HashMap<>();
        for(JsonElement e:FinanceDisplay.array(sale,"events"))if(e.isJsonObject()){
            JsonObject r=e.getAsJsonObject();
            if("RECEIPT_REVERSAL".equals(FinanceState.str(r,"kind")))result.put(FinanceState.str(r,"reversesId"),r);
        }
        return result;
    }
    protected List<JsonObject> activeReceipts(JsonObject sale){
        Map<String,JsonObject> reversed=reversals(sale);List<JsonObject> result=new ArrayList<>();
        for(JsonElement e:FinanceDisplay.array(sale,"events"))if(e.isJsonObject()){
            JsonObject r=e.getAsJsonObject();
            if("RECEIPT".equals(FinanceState.str(r,"kind"))&&!reversed.containsKey(FinanceState.str(r,"id")))result.add(r);
        }
        result.sort(Comparator.comparingLong(r->FinanceDisplay.number(r,"createdAt")));
        return result;
    }
    protected String receiptProof(List<JsonObject> receipts,long threshold,boolean balance){
        List<String> proof=new ArrayList<>();long running=0;
        for(JsonObject r:receipts){
            long amount=FinanceDisplay.number(r,"amountFcfa");
            boolean isBalance=running>=threshold;
            if(isBalance==balance)proof.add(joined(money(amount),
                FinanceState.str(r,"bankReference").isEmpty()?"":"bank ref "+FinanceState.str(r,"bankReference"),
                displayWhen(r,"valueDate").isEmpty()?"":"value date "+displayWhen(r,"valueDate"),
                FinanceState.str(r,"actorName").isEmpty()?"":"recorded by "+FinanceState.str(r,"actorName")));
            running+=amount;
        }
        return android.text.TextUtils.join("\n",proof);
    }
    protected void stat(LinearLayout row,String title,String value,boolean primary){
        LinearLayout box=column();box.setPadding(dp(9),dp(8),dp(9),dp(8));
        GradientDrawable surface=bg(primary?GREEN:0xfffafafa,18);
        if(!primary)surface.setStroke(dp(1),0xffe9e1cf);box.setBackground(surface);
        box.addView(label(title,12,primary?WHITE:MUTED,false));
        TextView amount=label(value,16,primary?WHITE:INK,true);
        amount.setPadding(0,0,0,0);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            amount,10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        amount.setMinHeight(dp(22));box.addView(amount,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(78),1);
        if(row.getChildCount()>0)params.leftMargin=dp(8);row.addView(box,params);
    }
    protected void timelineStep(LinearLayout timeline,String title,String note,boolean done,boolean current,boolean late,boolean last){
        timelineStep(timeline,title,note,done,current,late,last,null,14);
    }
    protected void timelineStep(LinearLayout timeline,String title,String note,boolean done,boolean current,boolean late,boolean last,
                             String redPrefix,int trailingGapDp){
        LinearLayout line=row();line.setGravity(Gravity.TOP);
        View rail=new View(this){
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                float x=getWidth()/2f,y=dp(14);
                if(!last){paint.setColor(done?GREEN:0xffe4dac5);paint.setStrokeWidth(dp(2));canvas.drawLine(x,y,x,getHeight(),paint);}
                paint.setColor(late?0xffb3402a:done?GREEN:current?0xffe5bd62:0xffe4dac5);
                canvas.drawCircle(x,y,dp(14),paint);
                if(!done&&!late){paint.setColor(current?0xfffafafa:0xffeee9df);canvas.drawCircle(x,y,dp(11),paint);}
                paint.setColor(done||late?WHITE:current?0xff80601d:MUTED);
                paint.setTextAlign(android.graphics.Paint.Align.CENTER);paint.setTypeface(Typeface.DEFAULT_BOLD);
                if(!done&&!current&&title.contains("Dispatch confirmation")){
                    Drawable lock=androidx.core.content.ContextCompat.getDrawable(SaleDetailScreen.this,R.drawable.ic_attention_lock);
                    if(lock!=null){lock=lock.mutate();lock.setTint(0xff817c72);
                        lock.setBounds((int)(x-dp(8)),(int)(y-dp(8)),(int)(x+dp(8)),(int)(y+dp(8)));lock.draw(canvas);}
                }else{
                    paint.setTextSize(dp(15));String symbol=late?"!":done?"✓":String.valueOf(stepNumber[0]);
                    canvas.drawText(symbol,x,y-(paint.ascent()+paint.descent())/2,paint);
                }
            }
            final int[] stepNumber={Integer.parseInt(title.substring(0,title.indexOf(' ')))};
        };
        line.addView(rail,new LinearLayout.LayoutParams(dp(30),-1));
        LinearLayout text=column();text.setPadding(dp(10),0,0,dp(last?0:trailingGapDp));
        text.addView(label(title.substring(title.indexOf(' ')+1),16,done||current||late?INK:0xff817c72,true));
        if(!note.isEmpty()){
            TextView detail=label(note,13,MUTED,false);
            if(late&&redPrefix!=null&&!redPrefix.isEmpty()){
                int start=note.indexOf(redPrefix);
                if(start>=0){android.text.SpannableString styled=new android.text.SpannableString(note);
                    styled.setSpan(new android.text.style.ForegroundColorSpan(0xffb3402a),start,start+redPrefix.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    styled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),start,start+redPrefix.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);detail.setText(styled);}
            }else if(late)detail.setTextColor(0xffb3402a);
            text.addView(detail);
        }
        line.addView(text,new LinearLayout.LayoutParams(0,-2,1));timeline.addView(line);
    }
    protected void detailMenu(View anchor,JsonObject sale){
        List<String> titles=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
        List<JsonObject> receipts=activeReceipts(sale);
        if(chief()&&!receipts.isEmpty()){
            titles.add("Reverse receipt");actions.add(()->reverseReceiptPicker(sale,receipts));
        }
        if(FinanceDisplay.number(sale,"dispatchedAt")>0 && (chief() ||
            ("COMMERCIAL_DIRECTOR".equals(capacity) && sessionManager.getUserUid().equals(FinanceState.str(sale,"createdBy"))))){
            if(!sale.has("delivery")||sale.get("delivery").isJsonNull()||!sale.get("delivery").isJsonObject()){
                titles.add("Record delivery");actions.add(()->deliveryDialog(sale));
            }else if(chief()){
                JsonObject delivery=sale.getAsJsonObject("delivery");
                titles.add("Reverse delivery");actions.add(()->reasonDialog(sale,delivery,"DELIVERY_REVERSAL","DELIVERY_REVERSED"));
                if(!FinanceState.str(delivery,"attachmentId").isEmpty()){
                    titles.add("Open delivery attachment");actions.add(()->openEvidence(delivery));
                }
            }else{
                JsonObject delivery=sale.getAsJsonObject("delivery");
                if(!FinanceState.str(delivery,"attachmentId").isEmpty()){
                    titles.add("Open delivery attachment");actions.add(()->openEvidence(delivery));
                }
            }
        }
        if(chief())for(JsonObject receipt:receipts)if(!FinanceState.str(receipt,"attachmentId").isEmpty()){
            titles.add("Open bank advice");actions.add(()->openEvidence(receipt));break;
        }
        if(titles.isEmpty())return;
        LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));
        GradientDrawable surface=bg(0xffffffff,18);surface.setStroke(dp(1),0xffe4dac5);
        panel.setBackground(surface);
        PopupWindow popup=new PopupWindow(panel,dp(224),-2,true);
        popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        for(int i=0;i<titles.size();i++){
            TextView item=label(titles.get(i),15,INK,false);
            item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(14),0,dp(14),0);
            item.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x180e6b3c),bg(0x00000000,12),null));
            Runnable action=actions.get(i);
            item.setOnClickListener(v->{popup.dismiss();action.run();});
            panel.addView(item,new LinearLayout.LayoutParams(-1,dp(48)));
        }
        popup.showAsDropDown(anchor,anchor.getWidth()-dp(224),dp(4));
    }
    protected void detail(JsonObject sale){detail(sale,"");}
    protected void detail(JsonObject sale,String focusKind){
        beginDetail("sale");
        focusedSaleId="";focusedType="";focusedScroll=null;
        selected=sale;
        LinearLayout root=column();root.setPadding(dp(18),dp(8),dp(18),0);root.setBackgroundColor(0xfff7f3eb);
        LinearLayout body=column();body.setPadding(0,0,0,dp(20));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back=circleIcon(R.drawable.ic_finance_back_chevron,"Back");
        back.setOnClickListener(v->closeDetail());header.addView(back,dp(44),dp(44));
        TextView title=label("Sale payment",20,INK,true);title.setGravity(Gravity.CENTER);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        ImageView more=circleIcon(R.drawable.ic_more_horiz,"Sale payment actions");
        more.setOnClickListener(v->detailMenu(more,sale));
        boolean ownCd="COMMERCIAL_DIRECTOR".equals(capacity)&&sessionManager.getUserUid().equals(FinanceState.str(sale,"createdBy"));
        boolean hasMenuAction=chief()||ownCd&&((FinanceDisplay.number(sale,"dispatchedAt")>0&&
            (!sale.has("delivery")||!sale.get("delivery").isJsonObject()))||
            (sale.has("delivery")&&sale.get("delivery").isJsonObject()&&!FinanceState.str(sale.getAsJsonObject("delivery"),"attachmentId").isEmpty()));
        more.setVisibility(hasMenuAction?View.VISIBLE:View.GONE);header.addView(more,dp(44),dp(44));
        header.setPadding(0,0,0,dp(6));root.addView(header);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        long total=FinanceDisplay.number(sale,"totalFcfa"),paid=FinanceDisplay.number(sale,"received");
        long outstanding=FinanceDisplay.number(sale,"outstanding"),expected=FinanceDisplay.number(sale,"expectedUpfront");
        LinearLayout hero=detailCard(),identity=row();identity.setGravity(Gravity.CENTER_VERTICAL);
        String buyer=FinanceState.str(sale,"buyerName");StringBuilder initials=new StringBuilder();
        for(String word:buyer.trim().split("\\s+"))if(!word.isEmpty()&&initials.length()<2)initials.append(word.substring(0,1).toUpperCase(Locale.ROOT));
        TextView avatar=label(initials.toString(),17,GREEN,true);avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(bg(0xffdcece2,40));identity.addView(avatar,dp(54),dp(54));
        LinearLayout identityText=column();identityText.setPadding(dp(12),0,0,0);
        identityText.addView(label(buyer,21,INK,true));
        identityText.addView(label(fullLot(sale)+" ·\n"+detailProduct(sale),13,MUTED,false));
        identity.addView(identityText,new LinearLayout.LayoutParams(0,-2,1));hero.addView(identity);
        String state="COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved")
            ?"Pending approval — CFO/CEO":FinanceState.str(sale,"state").replace('_',' ').toLowerCase(Locale.ENGLISH);
        if(!state.isEmpty())state=Character.toUpperCase(state.charAt(0))+state.substring(1);
        if(FinanceDisplay.overdueDays(sale)>0)state+=" · balance overdue";
        TextView statePill=detailPill(state,stateTextColor(sale),stateBackground(sale),false);
        LinearLayout.LayoutParams pillParams=new LinearLayout.LayoutParams(-2,-2);pillParams.topMargin=dp(10);
        hero.addView(statePill,pillParams);
        String invoice=FinanceState.str(sale,"invoiceNumber");
        if(!invoice.isEmpty()){
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-2,-2);ip.topMargin=dp(6);
            hero.addView(detailPill("Invoice "+invoice,MUTED,0xfffafafa,true),ip);
        }
        bar(hero,sale);
        LinearLayout paidRow=row();paidRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView paidText=label("",13,MUTED,false);
        String paidAmount=FinanceDisplay.money(paid);
        android.text.SpannableString paidStyled=new android.text.SpannableString("Paid "+paidAmount+" of "+money(total));
        paidStyled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),5,5+paidAmount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        paidStyled.setSpan(new android.text.style.ForegroundColorSpan(INK),5,5+paidAmount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        paidText.setText(paidStyled);
        paidRow.addView(paidText,new LinearLayout.LayoutParams(0,-2,1));
        int percent=total<=0?0:(int)Math.min(100,Math.round(100.0*paid/total));
        paidRow.addView(label(percent+"%",13,MUTED,true));hero.addView(paidRow);body.addView(hero);
        LinearLayout stats=row();
        stat(stats,"Outstanding",money(outstanding),true);
        stat(stats,"Agreed price",FinanceDisplay.money(FinanceDisplay.number(sale,"pricePerKgFcfa"))+" FCFA/kg",false);
        int split=(int)FinanceDisplay.number(sale,"upfrontPercent");
        stat(stats,"Terms",split+" / "+(100-split),false);
        LinearLayout.LayoutParams statsParams=new LinearLayout.LayoutParams(-1,-2);
        statsParams.topMargin=dp(12);body.addView(stats,statsParams);
        List<JsonObject> receipts=activeReceipts(sale);
        JsonObject delivery=sale.has("delivery")&&sale.get("delivery").isJsonObject()?sale.getAsJsonObject("delivery"):null;
        JsonObject waiver=sale.has("waiver")&&sale.get("waiver").isJsonObject()?sale.getAsJsonObject("waiver"):null;
        boolean dispatched=FinanceDisplay.number(sale,"dispatchedAt")>0;
        boolean[] done={true,!invoice.isEmpty(),FinanceDisplay.flag(sale,"upfrontReceived"),dispatched,
            delivery!=null,total>0&&outstanding==0,"RECONCILED".equals(FinanceState.str(sale,"state"))};
        int completed=0;for(boolean yes:done)if(yes)completed++;
        int current=-1;for(int i=0;i<done.length;i++)if(!done[i]){current=i;break;}
        boolean overdue=FinanceDisplay.overdueDays(sale)>0;
        String accepted=displayWhen(sale,"acceptedAt");
        String approver=FinanceState.str(sale,"approvedByName");
        if(approver.isEmpty())approver=FinanceState.str(sale,"approvedBy");
        String agreedNote=joined("Buyer accepted the offer",accepted,
            "COMMERCIAL_DIRECTOR".equals(capacity)&&!FinanceDisplay.flag(sale,"approved")?"Pending approval — CFO/CEO":approver.isEmpty()?"":"approved by "+approver);
        String[] notes={agreedNote,
            invoice.isEmpty()?"Awaiting invoice":joined("Invoice "+invoice,money(total),displayWhen(sale,"invoiceAt")),
            done[2]?receiptProof(receipts,expected,false):joined(money(Math.max(0,expected-paid))+" still short",receiptProof(receipts,expected,false)),
            dispatched?joined("Dispatch confirmed by Supervisor",displayWhen(sale,"dispatchedAt"),
                FinanceState.str(sale,"destination").isEmpty()?"":"on its way to "+FinanceState.str(sale,"destination")):"Awaiting dispatch confirmation",
            delivery==null?"Awaiting delivery":joined("Recorded by "+FinanceState.str(delivery,"actorName"),
                displayWhen(delivery,"deliveryDate"),"evidence: "+FinanceState.str(delivery,"evidenceNote")),
            done[5]?receiptProof(receipts,expected,true):overdue?money(outstanding)+" overdue · due "+
                formattedDate(dueDate(sale))+" · "+FinanceDisplay.overdueDays(sale)+" "+
                plural(FinanceDisplay.overdueDays(sale),"day","days")+" past due":
                joined(outstanding>0?money(outstanding)+" remaining":"",dueDate(sale).isEmpty()?balanceTerm(sale):
                    "due "+formattedDate(dueDate(sale)),receiptProof(receipts,expected,true)),
            done[6]?"Matched to bank statement · receivable closed to zero":"Receipts matched to bank statement lines · receivable closed to zero"
        };
        if(waiver!=null)notes[3]=joined(notes[3],"CEO waiver "+FinanceState.str(waiver,"actorName"),FinanceState.str(waiver,"reason"));
        String[] steps={"Agreed","Invoiced","Upfront received","Dispatched","Delivered","Balance received","Reconciled"};
        LinearLayout timeline=detailCard(),timelineHead=row();timelineHead.setGravity(Gravity.CENTER_VERTICAL);
        timelineHead.addView(label("Payment timeline",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        timelineHead.addView(label(completed+" of 7",13,MUTED,true));timeline.addView(timelineHead);
        for(int i=0;i<steps.length;i++)
            timelineStep(timeline,(i+1)+" "+steps[i],notes[i],done[i],i==current,i==5&&overdue,i==6);
        LinearLayout.LayoutParams timelineParams=new LinearLayout.LayoutParams(-1,-2);
        timelineParams.topMargin=dp(12);body.addView(timeline,timelineParams);
        LinearLayout receiptCard=detailCard(),receiptHead=row();receiptHead.setGravity(Gravity.CENTER_VERTICAL);
        List<JsonObject> allReceipts=new ArrayList<>();
        for(JsonElement e:FinanceDisplay.array(sale,"events"))if(e.isJsonObject()&&"RECEIPT".equals(FinanceState.str(e.getAsJsonObject(),"kind")))allReceipts.add(e.getAsJsonObject());
        receiptHead.addView(label("Receipts",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        receiptHead.addView(label(String.valueOf(allReceipts.size()),13,MUTED,true));receiptCard.addView(receiptHead);
        Map<String,JsonObject> reversed=reversals(sale);long running=0;
        for(JsonObject r:allReceipts){
            boolean balance=running>=expected;String id=FinanceState.str(r,"id");
            JsonObject reversal=reversed.get(id);
            if(reversal==null)running+=FinanceDisplay.number(r,"amountFcfa");
            detailValue(receiptCard,joined(displayWhen(r,"valueDate"),balance?"balance":"upfront"),
                money(FinanceDisplay.number(r,"amountFcfa")),reversal!=null);
            detailValue(receiptCard,"Bank reference",FinanceState.str(r,"bankReference"),reversal!=null);
            detailValue(receiptCard,"Recorded by",joined(FinanceState.str(r,"actorName"),FinanceState.str(r,"capacity")),reversal!=null);
            if(reversal!=null)receiptCard.addView(label("Reversed · "+FinanceState.str(reversal,"reason"),13,0xffb3402a,true));
        }
        if(allReceipts.isEmpty())receiptCard.addView(label("No receipts recorded",13,MUTED,false));
        body.addView(receiptCard);
        LinearLayout actions=row();actions.setGravity(Gravity.CENTER_VERTICAL);
        if(Arrays.asList(keys).contains("FINANCE_AUDIT")){
            TextView audit=detailButton("Audit trail",false,()->{
                closeDetail();showAudit(FinanceState.str(sale,"offerId"));
            });
            actions.addView(audit,new LinearLayout.LayoutParams(0,dp(52),1));
        }
        if(chief()){
            TextView record=detailButton("Record receipt",true,()->receiptDialog(sale));
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,dp(52),1);if(actions.getChildCount()>0)rp.leftMargin=dp(10);actions.addView(record,rp);
        }
        if(actions.getChildCount()>0){
            LinearLayout.LayoutParams actionSpace=new LinearLayout.LayoutParams(-1,-2);
            actionSpace.topMargin=dp(12);body.addView(actions,actionSpace);
        }
        presentDetail(root);
        if(!focusKind.isEmpty()){
            View focus;
            if(focusKind.contains("RECEIPT"))focus=receiptCard;
            else if(focusKind.contains("WAIV")||focusKind.contains("DISPATCH"))focus=timeline.getChildAt(4);
            else if(focusKind.contains("DELIVERY"))focus=timeline.getChildAt(5);
            else if(focusKind.contains("INVOICE"))focus=timeline.getChildAt(2);
            else focus=timeline.getChildAt(1);
            scroll.post(()->{
                android.graphics.Rect bounds=new android.graphics.Rect(0,0,focus.getWidth(),focus.getHeight());
                scroll.offsetDescendantRectToMyCoords(focus,bounds);
                scroll.scrollTo(0,Math.max(0,bounds.top-dp(12)));
            });
        }
    }
    protected String formattedDate(String date){
        if(date.isEmpty())return "—";
        try{return LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH));}
        catch(Exception ignored){return date;}
    }
    protected String focusDueDate(JsonObject sale){
        return formattedDate(dueDate(sale));
    }
    protected String agreedBalanceTerm(JsonObject sale){
        String term=balanceTerm(sale);
        JsonObject delivery=sale.has("delivery")&&sale.get("delivery").isJsonObject()?sale.getAsJsonObject("delivery"):null;
        String delivered=delivery==null?"":FinanceState.str(delivery,"deliveryDate");
        return delivered.isEmpty()?term:term+" on "+formattedDate(delivered);
    }
    protected long shortfall(JsonObject sale){
        return Math.max(0,FinanceDisplay.number(sale,"expectedUpfront")-FinanceDisplay.number(sale,"received"));
    }
    protected String currentTabKey(){
        if(tabs==null||keys==null||tabs.getSelectedTabPosition()<0||tabs.getSelectedTabPosition()>=keys.length)return "";
        return keys[tabs.getSelectedTabPosition()];
    }
    protected void beginDetail(String mode){
        boolean open=detailPane!=null&&detailPane.getVisibility()==View.VISIBLE||detailDialog!=null&&detailDialog.isShowing();
        if(!open){detailOriginTab=currentTabKey();detailOriginScrollY=financeScroll==null?0:financeScroll.getScrollY();}
        detailMode=mode;
    }
    protected void presentDetail(View root){
        if(detailPane!=null){detailPane.setVisibility(View.VISIBLE);detailPane.removeAllViews();detailPane.addView(root);return;}
        if(detailDialog!=null&&detailDialog.isShowing()){
            detailDialog.setContentView(root);
        }else{
            final Dialog dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
            detailDialog=dialog;
            dialog.setCancelable(true);
            dialog.setContentView(root);
            dialog.setOnDismissListener(d->{
                if(detailDialog!=dialog)return;
                detailDialog=null;
                clearDetailState();
                if(suppressDetailOriginReturn){suppressDetailOriginReturn=false;detailOriginTab="";return;}
                returnToDetailOrigin();
            });
            dialog.show();
        }
        Window window=detailDialog.getWindow();
        if(window!=null){window.setLayout(-1,-1);window.setStatusBarColor(0xfff7f3eb);
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);}
    }
    protected void clearDetailState(){
        selected=null;focusedSaleId="";focusedType="";focusedScroll=null;detailMode="";
    }
    protected void returnToDetailOrigin(){
        if(!detailOriginTab.isEmpty()&&tabs!=null&&keys!=null){
            int index=Arrays.asList(keys).indexOf(detailOriginTab);
            if(index>=0&&tabs.getSelectedTabPosition()!=index)tabs.selectTab(tabs.getTabAt(index));
        }
        detailOriginTab="";
        if(!isFinishing()){render();if(financeScroll!=null){int restore=detailOriginScrollY;financeScroll.post(()->financeScroll.scrollTo(0,restore));}}
    }
    protected void refreshOpenDetail(){
        if(detailMode.isEmpty()||selected==null)return;
        String id=detailMode.equals("sale")?FinanceState.str(selected,"offerId"):focusedSaleId;
        for(JsonObject sale:sales())if(id.equals(FinanceState.str(sale,"offerId"))){
            if(detailMode.equals("sale"))detail(sale);
            else focusedDetail(sale,detailMode.equals("dispatch"));
            return;
        }
    }
    protected void focusMenu(View anchor,JsonObject sale){
        LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));
        GradientDrawable surface=bg(0xffffffff,18);surface.setStroke(dp(1),0xffe4dac5);panel.setBackground(surface);
        PopupWindow popup=new PopupWindow(panel,dp(190),-2,true);
        popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        TextView item=label("Audit trail",15,INK,true);item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(14),0,dp(14),0);
        item.setOnClickListener(v->{popup.dismiss();closeDetail();showAudit(FinanceState.str(sale,"offerId"));});
        panel.addView(item,new LinearLayout.LayoutParams(-1,dp(48)));
        popup.showAsDropDown(anchor,anchor.getWidth()-dp(190),dp(4));
    }
    protected void focusBanner(LinearLayout hero,boolean good,boolean dispatch,String message){
        LinearLayout banner=row();banner.setGravity(Gravity.TOP);
        GradientDrawable surface=bg(good?0xffdcece2:RED,17);
        surface.setStroke(dp(1),good?0xffbdd9c7:0xffe3b6a8);
        banner.setBackground(surface);banner.setPadding(dp(13),dp(11),dp(13),dp(11));
        ImageView icon=new ImageView(this);
        icon.setImageResource(dispatch?R.drawable.ic_attention_lock:R.drawable.ic_attention_clock);
        icon.setColorFilter(good?GREEN:0xff8c3122);banner.addView(icon,dp(22),dp(22));
        TextView text=label(message,15,good?GREEN:0xff782b1e,true);
        text.setPadding(dp(10),0,0,0);banner.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(16);hero.addView(banner,p);
    }
    protected void focusAction(LinearLayout body,String title,boolean primary,Runnable action){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.topMargin=dp(14);
        body.addView(detailButton(title,primary,action),p);
    }
    protected void focusedDetail(JsonObject sale,boolean dispatch){
        beginDetail(dispatch?"dispatch":"overdue");
        int savedScroll=focusedScroll==null?0:focusedScroll.getScrollY();
        boolean same=FinanceState.str(sale,"offerId").equals(focusedSaleId)&&
            (dispatch?"dispatch":"overdue").equals(focusedType);
        if(!same)savedScroll=0;
        focusedSaleId=FinanceState.str(sale,"offerId");focusedType=dispatch?"dispatch":"overdue";selected=sale;
        long total=FinanceDisplay.number(sale,"totalFcfa"),paid=FinanceDisplay.number(sale,"received");
        long outstanding=FinanceDisplay.number(sale,"outstanding"),expected=FinanceDisplay.number(sale,"expectedUpfront");
        long shortAmount=shortfall(sale),days=FinanceDisplay.overdueDays(sale);
        boolean waived=sale.has("waiver")&&sale.get("waiver").isJsonObject();
        boolean resolved=dispatch?(shortAmount==0||waived):outstanding==0;
        LinearLayout root=column();root.setPadding(dp(18),dp(8),dp(18),0);root.setBackgroundColor(0xfff7f3eb);
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(0,0,0,dp(6));
        ImageView back=circleIcon(R.drawable.ic_finance_back_chevron,"Back");
        back.setOnClickListener(v->closeDetail());header.addView(back,dp(44),dp(44));
        TextView title=label(dispatch?"Dispatch blocked":"Balance overdue",20,INK,true);title.setGravity(Gravity.CENTER);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        ImageView more=circleIcon(R.drawable.ic_more_horiz,"Audit trail");
        more.setOnClickListener(v->focusMenu(more,sale));header.addView(more,dp(44),dp(44));root.addView(header);
        ScrollView scroll=new ScrollView(this);focusedScroll=scroll;scroll.setFillViewport(true);
        LinearLayout body=column();body.setPadding(0,0,0,dp(20));scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout hero=detailCard(),identity=row();identity.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(20),dp(24),dp(20),dp(24));
        String buyer=FinanceState.str(sale,"buyerName");StringBuilder initials=new StringBuilder();
        for(String word:buyer.trim().split("\\s+"))if(!word.isEmpty()&&initials.length()<2)initials.append(word.substring(0,1).toUpperCase(Locale.ROOT));
        TextView avatar=label(initials.toString(),17,GREEN,true);avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(bg(0xffdcece2,40));identity.addView(avatar,dp(54),dp(54));
        LinearLayout identityText=column();identityText.setPadding(dp(12),0,0,0);
        identityText.addView(label(buyer,21,INK,true));
        identityText.addView(label(fullLot(sale)+" ·\n"+detailProduct(sale),13,MUTED,false));
        identity.addView(identityText,new LinearLayout.LayoutParams(0,-2,1));hero.addView(identity);
        LinearLayout pills=row();pills.setGravity(Gravity.CENTER_VERTICAL);
        String state=dispatch?(shortAmount==0?"Upfront received":"Invoiced · upfront pending"):
            (resolved?"Balance received":"Delivered · balance overdue");
        pills.addView(detailPill(state,resolved?GREEN:dispatch?0xff80601d:0xffb3402a,
            resolved?0xffdcece2:dispatch?AMBER:RED,false));
        if(FinanceDisplay.flag(sale,"isSimulation")){
            TextView sim=detailPill("SIM",MUTED,BUTTON_SAND,false);
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-2,-2);sp.leftMargin=dp(6);pills.addView(sim,sp);
        }
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2);pp.topMargin=dp(16);hero.addView(pills,pp);
        String invoice=FinanceState.str(sale,"invoiceNumber");
        if(!invoice.isEmpty()){
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-2,-2);ip.topMargin=dp(9);
            hero.addView(detailPill("Invoice "+invoice,MUTED,0xfffafafa,true),ip);
        }
        if(dispatch){
            focusBanner(hero,resolved,true,resolved?(waived?"Dispatch gate waived — confirmation is open":
                "Upfront received — dispatch confirmation is open"):
                "Dispatch blocked — upfront not recorded as received.\n"+money(shortAmount)+
                " expected. The pick stays staged; confirmation opens when the receipt is recorded.");
        }else{
            focusBanner(hero,resolved,false,resolved?"Balance received — nothing overdue on this sale":
                "Balance overdue — "+money(outstanding)+" was due "+focusDueDate(sale)+".\n"+
                days+" "+plural(days,"day","days")+" past due. The upfront was received; this is the remaining "+
                (100-FinanceDisplay.number(sale,"upfrontPercent"))+"%.");
        }
        bar(hero,sale);
        LinearLayout paidRow=row();paidRow.setGravity(Gravity.CENTER_VERTICAL);
        String paidAmount=FinanceDisplay.money(paid);
        TextView paidText=label("",13,MUTED,false);
        android.text.SpannableString styled=new android.text.SpannableString("Paid "+paidAmount+" of "+money(total));
        styled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),5,5+paidAmount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        styled.setSpan(new android.text.style.ForegroundColorSpan(INK),5,5+paidAmount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        paidText.setText(styled);paidRow.addView(paidText,new LinearLayout.LayoutParams(0,-2,1));
        paidRow.addView(label((total<=0?0:Math.min(100,Math.round(100.0*paid/total)))+"%",13,MUTED,true));
        hero.addView(paidRow);body.addView(hero);
        LinearLayout stats=row();
        if(dispatch){
            stat(stats,"Shortfall",FinanceDisplay.money(shortAmount),true);
            stat(stats,"Expected",FinanceDisplay.money(expected),false);
            stat(stats,"Received",FinanceDisplay.money(paid),false);
        }else{
            stat(stats,"Overdue",FinanceDisplay.money(outstanding),true);
            stat(stats,"Due date",focusDueDate(sale),false);
            stat(stats,"Days late",days+" "+plural(days,"day","days"),false);
        }
        for(int i=1;i<stats.getChildCount();i++){
            View child=stats.getChildAt(i);LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)child.getLayoutParams();
            p.leftMargin=dp(16);child.setLayoutParams(p);
        }
        LinearLayout.LayoutParams statsParams=new LinearLayout.LayoutParams(-1,-2);
        statsParams.topMargin=dp(16);body.addView(stats,statsParams);
        List<JsonObject> receipts=activeReceipts(sale);
        JsonObject delivery=sale.has("delivery")&&sale.get("delivery").isJsonObject()?sale.getAsJsonObject("delivery"):null;
        LinearLayout history=detailCard(),head=row();head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label(dispatch?"Why dispatch is held":"How it got here",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        head.addView(label(dispatch?"Gate":"History",13,MUTED,true));history.addView(head);
        if(dispatch)history.setPadding(dp(20),dp(22),dp(20),dp(22));
        if(dispatch){
            String approver=FinanceState.str(sale,"invoiceIssuedByName");
            timelineStep(history,"1 Approved","Approved in the portal by "+(approver.isEmpty()?"CFO/CEO":approver)+" · approval is not gated on payment",true,false,false,false);
            long split=FinanceDisplay.number(sale,"upfrontPercent");
            timelineStep(history,"2 Invoiced",joined("Invoice "+invoice,money(total),"terms "+split+" / "+(100-split)),!invoice.isEmpty(),false,false,false);
            timelineStep(history,"3 Upfront received",resolved&&!waived?receiptProof(receipts,expected,false):
                joined(money(shortAmount)+" still short",money(paid)+" recorded as received in the bank"),shortAmount==0,shortAmount>0,false,false);
            timelineStep(history,"4 Dispatch confirmation",resolved?"Confirmation is open for the Supervisor":
                "Locked for the Supervisor · pick stays staged until the receipt is recorded or the CEO waives the gate",
                false,resolved,false,true);
            for(int i=1;i<history.getChildCount();i++){
                View step=history.getChildAt(i);LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)step.getLayoutParams();
                p.topMargin=dp(5);step.setLayoutParams(p);
            }
            body.addView(history);
            LinearLayout saleCard=detailCard(),saleHead=row();saleHead.setGravity(Gravity.CENTER_VERTICAL);
            saleHead.addView(label("Sale",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
            saleHead.addView(label(FinanceState.str(sale,"destination"),13,MUTED,true));saleCard.addView(saleHead);
            detailValue(saleCard,"Agreed price",FinanceDisplay.money(FinanceDisplay.number(sale,"pricePerKgFcfa"))+" FCFA/kg",false);
            detailValue(saleCard,"Total",money(total),false);
            detailValue(saleCard,"Dispatch pick",resolved?"Staged · confirmation open":"Staged · confirmation locked",false);
            body.addView(saleCard);
        }else{
            LinearLayout owed=detailCard(),oh=row();oh.setGravity(Gravity.CENTER_VERTICAL);
            long split=FinanceDisplay.number(sale,"upfrontPercent");
            oh.addView(label("What is owed",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));
            oh.addView(label("Terms "+split+" / "+(100-split),13,MUTED,true));owed.addView(oh);
            long upfrontReceived=0;
            for(JsonObject r:receipts){long amount=FinanceDisplay.number(r,"amountFcfa");if(upfrontReceived<expected){
                detailValue(owed,"Upfront received",joined(money(Math.min(amount,expected-upfrontReceived)),displayWhen(r,"valueDate")),false);
                detailValue(owed,"Bank reference",FinanceState.str(r,"bankReference"),false);
            }upfrontReceived+=amount;}
            // Keep the invoice total first in the breakdown.
            LinearLayout invoiceRow=detailValueStandalone("Invoice total",money(total));
            owed.addView(invoiceRow,1);
            detailValue(owed,"Balance due",joined(money(Math.max(0,total-expected)),focusDueDate(sale)),false);
            detailValue(owed,"Agreed balance term",agreedBalanceTerm(sale),false);
            detailValue(owed,"Outstanding",money(outstanding),false);
            LinearLayout.LayoutParams owedParams=new LinearLayout.LayoutParams(-1,-2);
            owedParams.topMargin=dp(16);body.addView(owed,owedParams);
            timelineStep(history,"1 Invoiced",joined("Invoice "+invoice,money(total),displayWhen(sale,"invoiceAt")),true,false,false,false,null,24);
            timelineStep(history,"2 Upfront received",receiptProof(receipts,expected,false),paid>=expected,paid<expected,false,false,null,24);
            timelineStep(history,"3 Delivered",delivery==null?"Awaiting delivery":joined(displayWhen(delivery,"deliveryDate"),
                "evidence: "+FinanceState.str(delivery,"evidenceNote")),delivery!=null,false,false,false,null,24);
            String overdueAmount=money(outstanding)+" overdue";
            timelineStep(history,"4 Balance received",resolved?receiptProof(receipts,expected,true):
                joined(overdueAmount,"due "+focusDueDate(sale),
                    days+" "+plural(days,"day","days")+" past due",agreedBalanceTerm(sale)),
                resolved,!resolved,!resolved,true,resolved?null:overdueAmount,24);
            history.setPadding(dp(20),dp(22),dp(20),dp(22));
            LinearLayout.LayoutParams historyParams=new LinearLayout.LayoutParams(-1,-2);
            historyParams.topMargin=dp(16);body.addView(history,historyParams);
        }
        if(chief()&&(dispatch?shortAmount>0:!resolved))focusAction(body,"Record receipt",true,()->receiptDialog(sale));
        if(dispatch && "CEO".equals(capacity)&&!resolved&&!waived){
            LinearLayout waive=row();waive.setGravity(Gravity.CENTER);
            GradientDrawable surface=bg(AMBER,30);surface.setStroke(dp(1),0xffdfcb9d);
            waive.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),surface,null));
            ImageView lock=new ImageView(this);lock.setImageResource(R.drawable.ic_attention_lock);
            lock.setColorFilter(0xff80601d);waive.addView(lock,dp(22),dp(22));
            TextView caption=label("Waive dispatch gate",15,0xff80601d,true);
            caption.setPadding(dp(8),0,0,0);waive.addView(caption);
            waive.setContentDescription("Waive dispatch gate");
            waive.setOnClickListener(v->reasonDialog(sale,null,"WAIVER","GATE_WAIVER_RECORDED"));
            LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,dp(48));wp.topMargin=dp(14);body.addView(waive,wp);
        }
        focusAction(body,"View sale payment",false,()->detail(sale));
        String note=dispatch?("CEO".equals(capacity)&&!resolved?"Only the CEO can waive this gate. The reason stays on the sale and audit trail.":""):
            "Buyer follow-up sits with Muhamadue. The overdue state clears only when the receipt is recorded.";
        if(!note.isEmpty()){
            LinearLayout noteRow=row();noteRow.setGravity(Gravity.TOP);noteRow.setPadding(0,dp(12),0,0);
            ImageView noteIcon=new ImageView(this);noteIcon.setImageResource(dispatch?R.drawable.ic_attention_lock:R.drawable.ic_attention_clock);
            noteIcon.setColorFilter(GREEN);noteRow.addView(noteIcon,dp(20),dp(20));
            TextView noteText=label(note,13,MUTED,true);noteText.setPadding(dp(8),0,0,0);
            noteRow.addView(noteText,new LinearLayout.LayoutParams(0,-2,1));body.addView(noteRow);
        }
        presentDetail(root);
        final int y=savedScroll;scroll.post(()->scroll.scrollTo(0,y));
    }
    protected LinearLayout detailValueStandalone(String key,String value){
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(0,dp(6),0,dp(6));
        line.addView(label(key,13,MUTED,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView right=label(value,14,INK,true);right.setGravity(Gravity.END);
        line.addView(right,new LinearLayout.LayoutParams(0,-2,1));return line;
    }
    protected void detailValue(LinearLayout box,String key,String value,boolean reversed){
        if(box.getChildCount()>1){View divider=new View(this);divider.setBackgroundColor(0xffe4dac5);
            box.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}
        LinearLayout row=row();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(6),0,dp(6));
        TextView left=label(key,13,MUTED,true),right=label(value,14,INK,true);right.setGravity(Gravity.END);
        if(reversed){left.setPaintFlags(left.getPaintFlags()|android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            right.setPaintFlags(right.getPaintFlags()|android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);}
        row.addView(left,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(right,new LinearLayout.LayoutParams(0,-2,1));box.addView(row);
    }
    protected TextView detailButton(String title,boolean primary,Runnable run){
        TextView button=label(title,15,primary?WHITE:INK,true);button.setGravity(Gravity.CENTER);
        button.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),
            bg(primary?GREEN:BUTTON_SAND,30),null));button.setOnClickListener(v->run.run());return button;
    }
    protected void closeDetail(){
        if(detailDialog!=null){Dialog current=detailDialog;current.dismiss();return;}
        if(detailPane!=null){detailPane.removeAllViews();detailPane.setVisibility(View.GONE);}
        clearDetailState();
        if(suppressDetailOriginReturn){suppressDetailOriginReturn=false;detailOriginTab="";return;}
        returnToDetailOrigin();
    }
}
