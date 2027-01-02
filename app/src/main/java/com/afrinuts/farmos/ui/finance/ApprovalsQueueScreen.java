package com.afrinuts.farmos.ui.finance;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.FinanceDisplay;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Screen 5: oldest-first expense approvals and automatic-approval review. */
public final class ApprovalsQueueScreen {
    private static final Handler REFRESH_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService REFRESH_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "expense-approvals-refresh");
        t.setDaemon(true);
        return t;
    });
    private static final java.util.Map<FinanceHubActivity,Runnable> REFRESH_JOBS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private ApprovalsQueueScreen() {}

    public static void open(FinanceHubActivity h) {
        if (!h.chief()) { Toast.makeText(h,"The approvals queue is for chiefs.",Toast.LENGTH_LONG).show(); return; }
        h.approvalsQueueOpen=true;
        for(int i=0;i<h.keys.length;i++) if("EXPENSES".equals(h.keys[i])) {
            if(h.tabs.getSelectedTabPosition()==i)h.render();else h.tabs.getTabAt(i).select();
            return;
        }
    }

    public static void render(FinanceHubActivity h) {
        LinearLayout root=h.content;
        stopRefresh(h);TextView back=h.label("‹  Expenses",15,FinanceHubState.GREEN,true);back.setPadding(0,h.dp(2),0,h.dp(5));back.setOnClickListener(v->{h.approvalsQueueOpen=false;stopRefresh(h);h.render();});root.addView(back);
        LinearLayout heading=new LinearLayout(h);heading.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams headingLp=new LinearLayout.LayoutParams(-1,-2);headingLp.topMargin=h.dp(12);root.addView(heading,headingLp);heading.addView(h.label("Approvals queue",22,FinanceHubState.INK,true),new LinearLayout.LayoutParams(0,-2,1));heading.addView(h.label("Oldest first",14,FinanceHubState.MUTED,true));
        LinearLayout summary=new LinearLayout(h);LinearLayout.LayoutParams summaryLp=new LinearLayout.LayoutParams(-1,-2);summaryLp.topMargin=h.dp(12);root.addView(summary,summaryLp);LinearLayout waitingCard=metric(h,"Waiting for approval","—","Loading saved expenses…",true);LinearLayout valueCard=metric(h,"Value waiting","—","SIM excluded",false);summary.addView(waitingCard,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams valueLp=new LinearLayout.LayoutParams(0,-2,1);valueLp.leftMargin=h.dp(10);summary.addView(valueCard,valueLp);
        LinearLayout banner=new LinearLayout(h);banner.setGravity(Gravity.TOP);banner.setPadding(h.dp(15),h.dp(13),h.dp(15),h.dp(13));GradientDrawable bannerBg=h.bg(0xffe2f0e8,20);bannerBg.setStroke(h.dp(1),0xffb8d9c5);banner.setBackground(bannerBg);TextView check=h.label("✓",18,FinanceHubState.GREEN,true);banner.addView(check);TextView bannerText=h.label("Your own submissions are hidden here. A recorder never approves their own expense — it waits for the other chief.",14,0xff075d36,true);LinearLayout.LayoutParams bannerTextLp=new LinearLayout.LayoutParams(0,-2,1);bannerTextLp.leftMargin=h.dp(12);banner.addView(bannerText,bannerTextLp);LinearLayout.LayoutParams bannerLp=new LinearLayout.LayoutParams(-1,-2);bannerLp.topMargin=h.dp(12);root.addView(banner,bannerLp);
        LinearLayout limits=limitsCard(h);LinearLayout.LayoutParams limitsLp=new LinearLayout.LayoutParams(-1,-2);limitsLp.topMargin=h.dp(14);root.addView(limits,limitsLp);
        TextView waitingLabel=h.label("WAITING · OLDEST FIRST",14,FinanceHubState.MUTED,true);LinearLayout.LayoutParams waitingLabelLp=new LinearLayout.LayoutParams(-1,-2);waitingLabelLp.topMargin=h.dp(16);root.addView(waitingLabel,waitingLabelLp);
        LinearLayout waitingList=new LinearLayout(h);waitingList.setOrientation(LinearLayout.VERTICAL);root.addView(waitingList);
        TextView reviewLabel=h.label("Auto-approved · chief review",14,FinanceHubState.MUTED,true);LinearLayout.LayoutParams reviewLabelLp=new LinearLayout.LayoutParams(-1,-2);reviewLabelLp.topMargin=h.dp(16);root.addView(reviewLabel,reviewLabelLp);
        LinearLayout reviewList=new LinearLayout(h);reviewList.setOrientation(LinearLayout.VERTICAL);root.addView(reviewList);
        Thread loader=new Thread(()->load(h,waitingCard,valueCard,waitingList,reviewList),"expense-approvals-queue");loader.start();
        scheduleRefresh(h,waitingCard,valueCard,waitingList,reviewList);
    }

    private static void scheduleRefresh(FinanceHubActivity h,LinearLayout waitingCard,LinearLayout valueCard,LinearLayout waitingList,LinearLayout reviewList){
        Runnable prior=REFRESH_JOBS.get(h);if(prior!=null)REFRESH_HANDLER.removeCallbacks(prior);
        Runnable job=new Runnable(){@Override public void run(){if(h.isFinishing()||!h.approvalsQueueOpen){REFRESH_JOBS.remove(h);return;}REFRESH_EXECUTOR.execute(()->load(h,waitingCard,valueCard,waitingList,reviewList));REFRESH_HANDLER.postDelayed(this,5000);}};
        REFRESH_JOBS.put(h,job);REFRESH_HANDLER.postDelayed(job,5000);
    }
    private static void stopRefresh(FinanceHubActivity h){Runnable prior=REFRESH_JOBS.remove(h);if(prior!=null)REFRESH_HANDLER.removeCallbacks(prior);}

    private static void load(FinanceHubActivity h,LinearLayout waitingCard,LinearLayout valueCard,LinearLayout waitingList,LinearLayout reviewList) {
        try {
            AppDatabase db=AppDatabase.getInstance(h);String uid=new SessionManager(h).getUserUid();String capacity=h.capacity;
            List<ExpenseRecordEntity> all=db.expenseRecordDao().byFarm(h.farm);List<ExpenseRecordEntity> waiting=new ArrayList<>(),review=new ArrayList<>();java.util.Set<String> receiptBlocked=new java.util.HashSet<>();Map<String,ExpenseCategoryEntity> categories=new HashMap<>();for(ExpenseCategoryEntity c:db.expenseCategoryDao().forFarm(h.farm))categories.put(c.key,c);
            Map<String,String> names=new HashMap<>(),chiefNames=new HashMap<>();for(UserEntity user:db.userDao().getAllUsers()){String name=user.getName()==null?"":user.getName().trim();if(!name.isEmpty())names.put(user.getUid(),name);String userCapacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(user.getRole(),user.getBusinessRoles());if(!name.isEmpty()&&("CEO".equals(userCapacity)||"CFO".equals(userCapacity)))chiefNames.put(userCapacity,name);}
            long realValue=0;
            for(ExpenseRecordEntity e:all){
                if(uid.equals(e.recorderUid))continue;
                if("SUBMITTED".equals(e.state)){
                    JsonArray approvals=parse(e.approvalsJson);boolean alreadyApproved=hasChiefApproval(approvals,capacity);
                    if(alreadyApproved)continue;
                    boolean hasReceipt=e.attachmentRefsJson!=null&&!e.attachmentRefsJson.trim().isEmpty()&&!("[]".equals(e.attachmentRefsJson));boolean uploaded=hasReceipt&&com.afrinuts.farmos.data.sync.ExpenseAttachmentVerifier.allUploaded(h,h.farm,e);
                    if(e.amountTtc>25000&&!e.noReceiptDeclared&&!uploaded)receiptBlocked.add(e.id);ExpenseApprovalRoute.Route route=ExpenseApprovalRoute.forExpense(e,uploaded,approvals);
                    if(route.kind==ExpenseApprovalRoute.Kind.DUAL||route.kind==ExpenseApprovalRoute.Kind.SINGLE||route.kind==ExpenseApprovalRoute.Kind.NO_RECEIPT||route.kind==ExpenseApprovalRoute.Kind.EXCLUDED_CATEGORY||route.kind==ExpenseApprovalRoute.Kind.RECEIPT_PENDING){waiting.add(e);if(!e.simulation)realValue+=e.amountTtc;}
                } else if(e.autoApproved&&e.autoReviewReviewedAt==0&&"APPROVED".equals(e.state)) review.add(e);
            }
            Comparator<ExpenseRecordEntity> oldest=Comparator.comparingLong(e->e.submittedAt>0?e.submittedAt:e.createdAt);waiting.sort(oldest);review.sort(oldest);
            long finalRealValue=realValue;String finalRouteCounts=routeCounts(waiting,receiptBlocked);h.runOnUiThread(()->{
                if(h.isFinishing()||!h.approvalsQueueOpen)return;
                setMetric(waitingCard,"Waiting for approval",String.valueOf(waiting.size()),finalRouteCounts,true);setMetric(valueCard,"Value waiting",FinanceDisplay.money(finalRealValue),"FCFA real · SIM excluded",false);
                waitingList.removeAllViews();if(waiting.isEmpty())waitingList.addView(empty(h,"Nothing is waiting for your approval."));else for(ExpenseRecordEntity e:waiting)waitingList.addView(expenseCard(h,e,categories.get(e.categoryKey),names,chiefNames,capacity,true,receiptBlocked.contains(e.id)));
                reviewList.removeAllViews();if(review.isEmpty())reviewList.addView(empty(h,"Nothing to review."));else {for(ExpenseRecordEntity e:review)reviewList.addView(reviewExpenseCard(h,e,categories.get(e.categoryKey),names));TextView mark=reviewAction(h,review.size()==2?"Mark both reviewed":review.size()==1?"Mark reviewed":"Mark all "+review.size()+" reviewed",true,()->markReviewed(h,review));LinearLayout.LayoutParams markLp=new LinearLayout.LayoutParams(-1,h.dp(48));markLp.topMargin=h.dp(10);reviewList.addView(mark,markLp);}
            });
        } catch(Exception error){h.runOnUiThread(()->{if(h.isFinishing())return;waitingList.removeAllViews();waitingList.addView(empty(h,"Could not load approvals. Check sync and try again."));Toast.makeText(h,error.getMessage()==null?"Could not load approvals.":error.getMessage(),Toast.LENGTH_LONG).show();});}
    }

    private static LinearLayout metric(FinanceHubActivity h,String title,String value,String sub,boolean primary){LinearLayout card=new LinearLayout(h);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(h.dp(16),h.dp(14),h.dp(16),h.dp(14));card.setBackground(h.bg(primary?FinanceHubState.GREEN:Color.WHITE,24));TextView label=h.label(title,14,primary?0xffdcefe4:FinanceHubState.MUTED,true);card.addView(label);TextView amount=h.label(value,27,primary?Color.WHITE:FinanceHubState.INK,true);LinearLayout.LayoutParams amountLp=new LinearLayout.LayoutParams(-1,-2);amountLp.topMargin=h.dp(2);card.addView(amount,amountLp);TextView detail=h.label(sub,13,primary?0xffdcefe4:FinanceHubState.MUTED,false);LinearLayout.LayoutParams detailLp=new LinearLayout.LayoutParams(-1,-2);detailLp.topMargin=h.dp(2);card.addView(detail,detailLp);return card;}
    private static void setMetric(LinearLayout card,String title,String value,String subtitle,boolean primary){((TextView)card.getChildAt(0)).setText(title);((TextView)card.getChildAt(1)).setText(value);((TextView)card.getChildAt(2)).setText(subtitle);}

    private static LinearLayout limitsCard(FinanceHubActivity h){LinearLayout card=new LinearLayout(h);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(h.dp(16),h.dp(14),h.dp(16),h.dp(14));card.setBackground(h.bg(Color.WHITE,22));card.addView(h.label("Approval limits",17,FinanceHubState.INK,true));limitRule(h,card,8);limit(h,card,"Auto","up to 50,000 with receipt","≤ 50,000",FinanceHubState.GREEN);limitRule(h,card,8);limit(h,card,"Single chief","Hamza or Sekou","≤ 500,000",0xffc7a022);limitRule(h,card,8);limit(h,card,"Dual","both chiefs, separately","> 500,000",0xffb3402a);return card;}
    private static void limitRule(FinanceHubActivity h,LinearLayout card,int top){View line=new View(h);line.setBackgroundColor(0xffe9e1cf);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,h.dp(1));lp.topMargin=h.dp(top);card.addView(line,lp);}
    private static void limit(FinanceHubActivity h,LinearLayout card,String title,String detail,String amount,int dot){LinearLayout row=new LinearLayout(h);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,h.dp(9),0,h.dp(9));card.addView(row,new LinearLayout.LayoutParams(-1,-2));View bullet=new View(h);bullet.setBackground(h.bg(dot,20));row.addView(bullet,new LinearLayout.LayoutParams(h.dp(8),h.dp(8)));TextView copy=h.label(title+" — "+detail,14,FinanceHubState.INK,false);android.text.SpannableStringBuilder styled=new android.text.SpannableStringBuilder(title+" — "+detail);styled.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),0,title.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);copy.setText(styled);LinearLayout.LayoutParams copyLp=new LinearLayout.LayoutParams(0,-2,1);copyLp.leftMargin=h.dp(10);row.addView(copy,copyLp);TextView threshold=h.label(amount,14,FinanceHubState.GREEN,true);threshold.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams thresholdLp=new LinearLayout.LayoutParams(-2,-2);thresholdLp.leftMargin=h.dp(8);row.addView(threshold,thresholdLp);}

    private static View empty(FinanceHubActivity h,String text){TextView t=h.label(text,14,FinanceHubState.MUTED,false);t.setPadding(h.dp(14),h.dp(12),h.dp(14),h.dp(12));t.setBackground(h.bg(Color.WHITE,18));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=h.dp(8);t.setLayoutParams(lp);return t;}

    private static LinearLayout reviewExpenseCard(FinanceHubActivity h,ExpenseRecordEntity e,ExpenseCategoryEntity category,Map<String,String> names){
        LinearLayout card=new LinearLayout(h);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(h.dp(14),h.dp(14),h.dp(14),h.dp(14));GradientDrawable surface=h.bg(Color.WHITE,24);surface.setStroke(h.dp(1),0xffeee5d7);card.setBackground(surface);
        LinearLayout identity=new LinearLayout(h);identity.setGravity(Gravity.TOP);card.addView(identity);
        android.widget.ImageView icon=new android.widget.ImageView(h);icon.setImageResource(ExpensesScreen.expenseIcon(e.categoryKey));ExpensesScreen.styleExpenseIcon(h,icon,e.categoryKey,18);icon.setPadding(h.dp(11),h.dp(11),h.dp(11),h.dp(11));identity.addView(icon,new LinearLayout.LayoutParams(h.dp(48),h.dp(48)));
        LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);cp.leftMargin=h.dp(10);identity.addView(copy,cp);copy.addView(h.label(ExpensePolicy.label(e.categoryKey,category),16,FinanceHubState.INK,true));long stamp=e.submittedAt>0?e.submittedAt:e.createdAt;copy.addView(h.label("Auto-approved · receipt attached · "+new SimpleDateFormat("d MMM",Locale.ENGLISH).format(new Date(stamp)),13,FinanceHubState.MUTED,false));
        LinearLayout amountCol=new LinearLayout(h);amountCol.setOrientation(LinearLayout.VERTICAL);amountCol.setGravity(Gravity.RIGHT);LinearLayout.LayoutParams amountLp=new LinearLayout.LayoutParams(h.dp(124),-2);amountLp.leftMargin=h.dp(8);identity.addView(amountCol,amountLp);TextView amount=h.label(FinanceDisplay.money(e.amountTtc)+" FCFA",16,FinanceHubState.INK,true);amount.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);amount.setSingleLine(true);amount.setMaxLines(1);amount.setIncludeFontPadding(false);amount.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM);amountCol.addView(amount,new LinearLayout.LayoutParams(-1,-2));TextView auto=chip(h,"AUTO ✓",0xffe2f0e8,FinanceHubState.GREEN);auto.setPadding(h.dp(7),h.dp(2),h.dp(7),h.dp(2));auto.setIncludeFontPadding(false);LinearLayout.LayoutParams autoLp=new LinearLayout.LayoutParams(-2,h.dp(23));autoLp.gravity=Gravity.RIGHT;autoLp.topMargin=h.dp(5);amountCol.addView(auto,autoLp);
        TextView mark=reviewAction(h,"Mark reviewed",false,()->{ExpenseLifecycle.markAutoReviewed(h,h.farm,e,message->h.runOnUiThread(()->{Toast.makeText(h,message,Toast.LENGTH_SHORT).show();reload(h);}));});LinearLayout.LayoutParams markLp=new LinearLayout.LayoutParams(-1,h.dp(48));markLp.topMargin=h.dp(10);card.addView(mark,markLp);
        card.setOnClickListener(v->ExpenseDetailScreen.show(h,e,category));LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);cardLp.topMargin=h.dp(10);card.setLayoutParams(cardLp);return card;
    }

    private static LinearLayout expenseCard(FinanceHubActivity h,ExpenseRecordEntity e,ExpenseCategoryEntity category,Map<String,String> names,Map<String,String> chiefNames,String capacity,boolean actionable,boolean receiptBlocked){
        LinearLayout card=new LinearLayout(h);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(h.dp(14),h.dp(14),h.dp(14),h.dp(14));GradientDrawable surface=h.bg(Color.WHITE,24);surface.setStroke(h.dp(1),0xffeee5d7);card.setBackground(surface);LinearLayout identity=new LinearLayout(h);identity.setGravity(Gravity.TOP);card.addView(identity);
        android.widget.ImageView icon=new android.widget.ImageView(h);icon.setImageResource(ExpensesScreen.expenseIcon(e.categoryKey));ExpensesScreen.styleExpenseIcon(h,icon,e.categoryKey,18);icon.setPadding(h.dp(11),h.dp(11),h.dp(11),h.dp(11));identity.addView(icon,new LinearLayout.LayoutParams(h.dp(48),h.dp(48)));
        LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams copyLp=new LinearLayout.LayoutParams(0,-2,1);copyLp.leftMargin=h.dp(10);identity.addView(copy,copyLp);String name=ExpensePolicy.label(e.categoryKey,category);TextView title=h.label(name,16,FinanceHubState.INK,true);title.setMaxLines(2);copy.addView(title);String recorder=names.getOrDefault(e.recorderUid,"Recorder");long stamp=e.submittedAt>0?e.submittedAt:e.createdAt;String subtitle=recorder+" recorded · "+new SimpleDateFormat("d MMM",Locale.ENGLISH).format(new Date(stamp));String badge=badge(e,actionable);TextView status=h.label(badge,10,badge.startsWith("DUAL")?0xffb3402a:badge.startsWith("NO RECEIPT")?0xff80601d:FinanceHubState.GREEN,true);status.setGravity(Gravity.CENTER);status.setPadding(h.dp(8),h.dp(4),h.dp(8),h.dp(4));status.setBackground(h.bg(badge.startsWith("DUAL")?0xfffae4dd:badge.startsWith("NO RECEIPT")?0xfff5ebd0:0xffe2f0e8,24));LinearLayout.LayoutParams statusLp=new LinearLayout.LayoutParams(-2,-2);statusLp.topMargin=h.dp(5);copy.addView(status,statusLp);if(receiptBlocked){String held=ExpenseApprovalRoute.forExpense(e,false,parse(e.approvalsJson)).copy.replace("the recorder",recorder);copy.addView(h.label(held,13,FinanceHubState.MUTED,false));}else if("DUAL · 1 OF 2".equals(badge)){String approvedBy=firstApprovedBy(e,names);String missing=otherChief(e,chiefNames,capacity);copy.addView(h.label(approvedBy+" approved — waiting "+missing,13,FinanceHubState.MUTED,false));}else if(!e.noReceiptDeclared){ExpenseApprovalRoute.Route route=ExpenseApprovalRoute.forExpense(e,true,parse(e.approvalsJson));if(route.kind==ExpenseApprovalRoute.Kind.SINGLE&&e.amountTtc<=policy(e).auto)copy.addView(h.label(route.copy,13,FinanceHubState.MUTED,false));else copy.addView(h.label(subtitle,13,FinanceHubState.MUTED,false));}else{copy.addView(h.label(recorder+" recorded · no receipt declared · never auto-approved",13,FinanceHubState.MUTED,false));}
        LinearLayout amountCol=new LinearLayout(h);amountCol.setOrientation(LinearLayout.VERTICAL);amountCol.setGravity(Gravity.RIGHT);LinearLayout.LayoutParams amountLp=new LinearLayout.LayoutParams(-2,-2);amountLp.leftMargin=h.dp(8);identity.addView(amountCol,amountLp);TextView amount=h.label(FinanceDisplay.money(e.amountTtc),16,FinanceHubState.INK,true);amount.setText(FinanceDisplay.money(e.amountTtc)+" FCFA");amount.setGravity(Gravity.RIGHT);amountCol.addView(amount);if(e.simulation){TextView sim=chip(h,"SIM · "+(e.amountTtc>policy(e).single?"DUAL":"SINGLE"),0xfff5ebd0,0xff80601d);LinearLayout.LayoutParams simLp=new LinearLayout.LayoutParams(-2,-2);simLp.topMargin=h.dp(5);amountCol.addView(sim,simLp);}else if("DUAL · 1 OF 2".equals(badge)){}else if(e.noReceiptDeclared){amountCol.addView(chip(h,"NO RECEIPT",0xfff5ebd0,0xff80601d));}
        if(actionable){LinearLayout actions=new LinearLayout(h);actions.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams actionsLp=new LinearLayout.LayoutParams(-1,h.dp(46));actionsLp.topMargin=h.dp(12);card.addView(actions,actionsLp);TextView ret=button(h,"Return",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->reason(h,e,false));TextView reject=button(h,"Reject",0xfffae4dd,0xffa83827,()->reason(h,e,true));if(receiptBlocked){addThird(actions,h,ret,false);addThird(actions,h,reject,true);}else{TextView approve=button(h,"✓  Approve",FinanceHubState.GREEN,Color.WHITE,()->approve(h,e));addThird(actions,h,approve,false);addThird(actions,h,ret,true);addThird(actions,h,reject,true);}}else {TextView auto=chip(h,"AUTO ✓",0xffe2f0e8,FinanceHubState.GREEN);LinearLayout.LayoutParams autoLp=new LinearLayout.LayoutParams(-2,-2);autoLp.topMargin=h.dp(10);card.addView(auto,autoLp);card.setOnClickListener(v->ExpenseDetailScreen.show(h,e,category));}
        LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);cardLp.topMargin=h.dp(10);card.setLayoutParams(cardLp);if(actionable)card.setOnClickListener(v->ExpenseDetailScreen.show(h,e,category));return card;
    }

    private static void addThird(LinearLayout row,FinanceHubActivity h,TextView button,boolean gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);if(gap)lp.leftMargin=h.dp(8);row.addView(button,lp);}
    private static TextView button(FinanceHubActivity h,String text,int background,int foreground,Runnable action){TextView t=h.label(text,13,foreground,true);t.setGravity(Gravity.CENTER);t.setPadding(h.dp(5),h.dp(5),h.dp(5),h.dp(5));t.setBackground(h.bg(background,40));t.setOnClickListener(v->action.run());return t;}
    private static TextView reviewAction(FinanceHubActivity h,String text,boolean prominent,Runnable action){TextView t=h.label(text,prominent?14:13,FinanceHubState.INK,true);t.setGravity(Gravity.CENTER);t.setPadding(h.dp(12),0,h.dp(12),0);android.graphics.drawable.GradientDrawable bg=h.bg(prominent?0xfff2e5cd:0xfff7efdf,24);bg.setStroke(h.dp(1),prominent?0xffcdb98e:0xffdfcfb0);t.setBackground(bg);t.setOnClickListener(v->action.run());return t;}
    private static TextView chip(FinanceHubActivity h,String text,int background,int foreground){TextView t=h.label(text,10,foreground,true);t.setGravity(Gravity.CENTER);t.setPadding(h.dp(8),h.dp(4),h.dp(8),h.dp(4));t.setBackground(h.bg(background,40));return t;}
    private static ExpensePolicy.Settings policy(ExpenseRecordEntity e){return ExpensePolicy.Settings.parse(e.autoApprovalRuleVersion);}
    private static String badge(ExpenseRecordEntity e,boolean actionable){if(e.simulation)return "SIM · "+(e.amountTtc>policy(e).single?"DUAL":"SINGLE");if(e.amountTtc>policy(e).single)return "DUAL · "+approvalCount(e.approvalsJson)+" OF 2";if(e.noReceiptDeclared)return "NO RECEIPT";return "SINGLE · CHIEF";}
    private static String routeKind(ExpenseRecordEntity e){return e.amountTtc>policy(e).single?"DUAL":"SINGLE";}
    private static int approvalCount(String value){int n=0;for(JsonElement item:parse(value))if(item.isJsonObject()){String action=str(item.getAsJsonObject(),"action");if(action.isEmpty()||"APPROVED".equals(action))n++;}return n;}
    private static String firstApprovedBy(ExpenseRecordEntity e,Map<String,String> names){for(JsonElement item:parse(e.approvalsJson))if(item.isJsonObject()){String action=str(item.getAsJsonObject(),"action");if(action.isEmpty()||"APPROVED".equals(action))return names.getOrDefault(str(item.getAsJsonObject(),"uid"),str(item.getAsJsonObject(),"capacity"));}return "One chief";}
    private static String otherChief(ExpenseRecordEntity e,Map<String,String> names,String capacity){for(JsonElement item:parse(e.approvalsJson))if(item.isJsonObject()&&("".equals(str(item.getAsJsonObject(),"action"))||"APPROVED".equals(str(item.getAsJsonObject(),"action")))){String approvedCapacity=str(item.getAsJsonObject(),"capacity");String other="CEO".equals(approvedCapacity)?"CFO":"CEO";return names.getOrDefault(other,other);}return "the other chief";}
    private static boolean hasChiefApproval(JsonArray approvals,String capacity){for(JsonElement item:approvals)if(item.isJsonObject()){String action=str(item.getAsJsonObject(),"action");if((action.isEmpty()||"APPROVED".equals(action))&&capacity.equals(str(item.getAsJsonObject(),"capacity")))return true;}return false;}
    private static String routeCounts(List<ExpenseRecordEntity> rows,java.util.Set<String> receiptBlocked){int dual=0,single=0,noReceipt=0,receipt=0;for(ExpenseRecordEntity e:rows){if(receiptBlocked.contains(e.id)){receipt++;continue;}if(e.amountTtc>policy(e).single)dual++;else if(e.noReceiptDeclared)noReceipt++;else single++;}List<String> bits=new ArrayList<>();if(dual>0)bits.add(dual+" dual");if(single>0)bits.add(single+" single");if(noReceipt>0)bits.add(noReceipt+" no-receipt");if(receipt>0)bits.add(receipt+" receipt-blocked");return bits.isEmpty()?"nothing waiting":String.join(" · ",bits);}
    private static JsonArray parse(String json){try{JsonElement e=JsonParser.parseString(json==null?"[]":json);return e.isJsonArray()?e.getAsJsonArray():new JsonArray();}catch(Exception ignored){return new JsonArray();}}
    private static String str(com.google.gson.JsonObject o,String k){try{return o.has(k)&&!o.get(k).isJsonNull()?o.get(k).getAsString():"";}catch(Exception ignored){return "";}}

    private static void approve(FinanceHubActivity h,ExpenseRecordEntity e){ExpenseLifecycle.approve(h,h.farm,e,message->h.runOnUiThread(()->{Toast.makeText(h,message,Toast.LENGTH_LONG).show();reload(h);}));}
    private static void reason(FinanceHubActivity h,ExpenseRecordEntity e,boolean reject){LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(h.dp(2),0,h.dp(2),0);form.addView(h.label(reject?"The recorder will see this reason on the rejected expense.":"The recorder will see this note and can edit and submit the expense again.",13,FinanceHubState.MUTED,false));android.widget.EditText note=h.input(form,reject?"Reason for rejection":"What needs to change?","",false);note.setMinLines(3);note.setGravity(Gravity.TOP|Gravity.START);h.showForm(reject?"Reject expense":"Return expense",form,reject?"Reject expense":"Return expense",()->{String value=note.getText().toString().trim();if(value.isEmpty()){note.setError(reject?"Enter a reason before rejecting.":"Enter a note before returning.");return false;}ExpenseLifecycle.returnOrReject(h,h.farm,e,value,reject,message->h.runOnUiThread(()->{Toast.makeText(h,message,Toast.LENGTH_LONG).show();reload(h);}));return true;});}
    private static void markReviewed(FinanceHubActivity h,List<ExpenseRecordEntity> rows){for(ExpenseRecordEntity e:rows)ExpenseLifecycle.markAutoReviewed(h,h.farm,e,message->h.runOnUiThread(()->{Toast.makeText(h,message,Toast.LENGTH_SHORT).show();reload(h);}));}
    private static void reload(FinanceHubActivity h){if(h.approvalsQueueOpen)h.render();}
}
