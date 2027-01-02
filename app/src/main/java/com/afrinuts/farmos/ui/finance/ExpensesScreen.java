package com.afrinuts.farmos.ui.finance;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.FinanceDisplay;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Screen 1 and its record/detail doors. Kept outside FinanceHubActivity. */
public final class ExpensesScreen {
    private ExpensesScreen(){}
    private static java.lang.ref.WeakReference<FinanceHubActivity> visibleHost=new java.lang.ref.WeakReference<>(null);
    private static AppDatabase db(FinanceHubActivity h){return AppDatabase.getInstance(h);}

    public static void render(FinanceHubActivity h){
        visibleHost=new java.lang.ref.WeakReference<>(h);
        if(!h.chief()){renderScoped(h);return;}
        LinearLayout root=h.content;
        LinearLayout periodRow=new LinearLayout(h);periodRow.setOrientation(LinearLayout.VERTICAL);periodRow.setGravity(Gravity.START);String month=expensePeriodLabel(h)+" · Open";
        TextView period=pill(h,month,true);period.setOnClickListener(v->chooseExpensePeriod(h));periodRow.addView(period,new LinearLayout.LayoutParams(-2,-2));TextView provisional=pill(h,"Provisional until month close",false);LinearLayout.LayoutParams provisionalLp=new LinearLayout.LayoutParams(-2,-2);provisionalLp.topMargin=h.dp(8);periodRow.addView(provisional,provisionalLp);root.addView(periodRow);
        LinearLayout metrics=new LinearLayout(h);metrics.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams mlp=new LinearLayout.LayoutParams(-1,-2);mlp.topMargin=h.dp(14);root.addView(metrics,mlp);
        LinearLayout list=new LinearLayout(h);list.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams listLp=new LinearLayout.LayoutParams(-1,-2);listLp.topMargin=h.dp(8);root.addView(list,listLp);h.expenseRows=list;
        LinearLayout first=new LinearLayout(h),second=new LinearLayout(h);first.setOrientation(LinearLayout.HORIZONTAL);second.setOrientation(LinearLayout.HORIZONTAL);metrics.addView(first);LinearLayout.LayoutParams secondLp=new LinearLayout.LayoutParams(-1,-2);secondLp.topMargin=h.dp(8);metrics.addView(second,secondLp);
        String periodName=expensePeriod(h).getMonth().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH);
        LinearLayout totalCard=metric(h,"Approved in "+periodName,"0",true,false,true,122),dueCard=metric(h,"Unpaid","0",false,false,true,122),waitingCard=metric(h,"Waiting approval","0",false,true,false,165),due30Card=metric(h,"Auto-approved to review","0",false,false,false,165);
        first.addView(totalCard,new LinearLayout.LayoutParams(0,h.dp(122),1));LinearLayout.LayoutParams metricGap=new LinearLayout.LayoutParams(0,h.dp(122),1);metricGap.leftMargin=h.dp(8);first.addView(dueCard,metricGap);
        second.addView(waitingCard,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams metricGap2=new LinearLayout.LayoutParams(0,-2,1);metricGap2.leftMargin=h.dp(8);second.addView(due30Card,metricGap2);
        TextView total=(TextView)totalCard.getTag(),due=(TextView)dueCard.getTag(),waiting=(TextView)waitingCard.getTag(),due30=(TextView)due30Card.getTag();
        h.expenseApprovedSub=(TextView)totalCard.getChildAt(2);h.expenseDueSub=(TextView)dueCard.getChildAt(2);h.expenseWaitingSub=(TextView)waitingCard.getChildAt(2);h.expenseReviewSub=(TextView)due30Card.getChildAt(2);
        totalCard.setOnClickListener(v->openReports(h));dueCard.setOnClickListener(v->openReports(h));waitingCard.setOnClickListener(v->ApprovalsQueueScreen.open(h));due30Card.setOnClickListener(v->ApprovalsQueueScreen.open(h));
        h.expenseTotal=total;h.expenseDue=due;h.expenseWaiting=waiting;h.expenseDue30=due30;
        TextView empty=h.label("No expenses recorded for this period.",15,FinanceHubState.MUTED,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,h.dp(28),0,h.dp(28));h.expenseEmpty=empty;
        refresh(h);
    }

    private static void addToolCard(FinanceHubActivity h,LinearLayout root,String title,String subtitle,int iconId){
        LinearLayout card=new LinearLayout(h);card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(h.dp(14),h.dp(12),h.dp(14),h.dp(12));card.setBackground(h.bg(Color.WHITE,24));LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);cardLp.topMargin=h.dp(10);root.addView(card,cardLp);
        android.widget.ImageView icon=new android.widget.ImageView(h);icon.setImageResource(iconId);icon.setColorFilter(FinanceHubState.GREEN);icon.setBackground(h.bg(0xffe2f0e8,18));icon.setPadding(h.dp(12),h.dp(12),h.dp(12),h.dp(12));card.addView(icon,new LinearLayout.LayoutParams(h.dp(48),h.dp(48)));
        LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams copyLp=new LinearLayout.LayoutParams(0,-2,1);copyLp.leftMargin=h.dp(12);card.addView(copy,copyLp);copy.addView(h.label(title,16,FinanceHubState.INK,true));copy.addView(h.label(subtitle,13,FinanceHubState.MUTED,false));
        android.widget.ImageView chevron=new android.widget.ImageView(h);chevron.setImageResource(com.afrinuts.farmos.R.drawable.ic_finance_back_chevron);chevron.setColorFilter(FinanceHubState.MUTED);chevron.setRotation(180);chevron.setScaleType(android.widget.ImageView.ScaleType.CENTER);chevron.setBackground(h.bg(0xfff5f0e6,30));card.addView(chevron,new LinearLayout.LayoutParams(h.dp(36),h.dp(36)));
        card.setOnClickListener(v->{if("Approvals queue".equals(title))ApprovalsQueueScreen.open(h);else if("Categories & thresholds".equals(title)){h.expenseCategoriesOpen=true;h.approvalsQueueOpen=false;h.recurringTemplatesOpen=false;h.render();}else if("Recurring templates".equals(title)){h.recurringTemplatesOpen=true;h.approvalsQueueOpen=false;h.expenseCategoriesOpen=false;h.expenseReportsOpen=false;h.render();}else if("Expense reports".equals(title)){openReports(h);}else Toast.makeText(h,title+" arrives in Stage B.",Toast.LENGTH_LONG).show();});
    }

    private static void openReports(FinanceHubActivity h){if(!h.chief()){Toast.makeText(h,"Expense reports are available to the CEO and CFO.",Toast.LENGTH_LONG).show();return;}ExpenseReportsScreen.clearDrill();h.expenseReportDetailOpen=false;h.expenseReportsOpen=true;h.approvalsQueueOpen=false;h.expenseCategoriesOpen=false;h.recurringTemplatesOpen=false;h.recurringTemplateDetailOpen=false;h.render();}

    private static java.time.YearMonth expensePeriod(FinanceHubActivity h){
        return h.expensePeriod==null?java.time.YearMonth.now():h.expensePeriod;
    }
    private static String expensePeriodLabel(FinanceHubActivity h){java.time.YearMonth p=expensePeriod(h);return p.getMonth().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH)+" "+p.getYear();}
    private static void chooseExpensePeriod(FinanceHubActivity h){new Thread(()->{java.util.Set<java.time.YearMonth> choices=new java.util.TreeSet<>(java.util.Collections.reverseOrder());choices.add(java.time.YearMonth.now());choices.add(java.time.YearMonth.now().minusMonths(1));String uid=new com.afrinuts.farmos.utils.SessionManager(h).getUserUid();List<ExpenseRecordEntity> visible=h.chief()?db(h).expenseRecordDao().byFarm(h.farm):db(h).expenseRecordDao().byRecorder(h.farm,uid);for(ExpenseRecordEntity row:visible){try{choices.add(java.time.YearMonth.parse(row.incurredDate.substring(0,7)));}catch(Exception ignored){}}java.util.List<java.time.YearMonth> periods=new java.util.ArrayList<>(choices);h.runOnUiThread(()->{if(h.isFinishing())return;ExpensePeriodSheet sheet=new ExpensePeriodSheet();sheet.periods=periods;sheet.selected=expensePeriod(h);sheet.show(h.getSupportFragmentManager(),"expense-period");});},"expense-period-choices").start();}

    /** Farm Dialog sheet for the shared Screen 1 expense period chooser. */
    public static final class ExpensePeriodSheet extends com.afrinuts.farmos.ui.farm.FarmDialogFragment {
        private List<java.time.YearMonth> periods=new ArrayList<>();
        private java.time.YearMonth selected;
        @Override protected int pinnedHeaderChildCount(){return 1;}
        @Override protected int maxSheetBodyHeightDp(){return 520;}
        @Override protected boolean shouldSeparateSheetActions(){return false;}
        @Override public android.app.Dialog onCreateDialog(android.os.Bundle state){
            FinanceHubActivity h=(FinanceHubActivity)requireActivity();
            LinearLayout content=new LinearLayout(h);content.setOrientation(LinearLayout.VERTICAL);
            TextView title=h.label("Expense period",22,FinanceHubState.INK,true);title.setPadding(0,0,h.dp(48),h.dp(8));content.addView(title);
            content.addView(h.label("Period",14,FinanceHubState.MUTED,true));
            for(java.time.YearMonth period:periods){boolean active=period.equals(selected);LinearLayout option=new LinearLayout(h);option.setTag("preserve_dialog_surface");option.setGravity(Gravity.CENTER_VERTICAL);option.setPadding(h.dp(16),h.dp(12),h.dp(16),h.dp(12));GradientDrawable surface=h.bg(active?0xffe2f0e8:Color.WHITE,22);surface.setStroke(h.dp(1),active?0xffb8d9c5:0xffe8ddc7);option.setBackground(surface);
                TextView label=h.label(period.getMonth().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH)+" "+period.getYear(),17,active?FinanceHubState.GREEN:FinanceHubState.INK,true);option.addView(label,new LinearLayout.LayoutParams(0,-2,1));
                android.widget.ImageView check=new android.widget.ImageView(h);check.setImageResource(com.afrinuts.farmos.R.drawable.ic_report_check);check.setVisibility(active?View.VISIBLE:View.INVISIBLE);check.setContentDescription(active?"Selected period":"");option.addView(check,new LinearLayout.LayoutParams(h.dp(24),h.dp(24)));
                LinearLayout.LayoutParams rowLp=new LinearLayout.LayoutParams(-1,h.dp(68));rowLp.topMargin=h.dp(9);content.addView(option,rowLp);option.setOnClickListener(v->{h.expensePeriod=period;dismiss();h.render();});
            }
            TextView cancel=h.label("Cancel",17,FinanceHubState.INK,true);cancel.setGravity(Gravity.CENTER);cancel.setBackground(h.bg(FinanceHubState.BUTTON_SAND,32));LinearLayout.LayoutParams cancelLp=new LinearLayout.LayoutParams(-1,h.dp(56));cancelLp.topMargin=h.dp(18);content.addView(cancel,cancelLp);cancel.setOnClickListener(v->dismiss());
            return new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext()).setView(content).create();
        }
    }
    public static void refreshVisible(long farm){refreshVisible(farm,"",false);}
    public static void refreshVisible(long farm,String changedTemplateId,boolean listenerError){FinanceHubActivity h=visibleHost.get();if(h==null||h.isFinishing()||h.farm!=farm||h.tabs==null||h.keys==null)return;h.runOnUiThread(()->{if(h.isFinishing()||h.tabs==null||h.keys==null)return;int p=Math.max(0,Math.min(h.tabs.getSelectedTabPosition(),h.keys.length-1));if(!"EXPENSES".equals(h.keys[p]))return;h.recurringListenerError=listenerError;if(h.recurringEditorOpen)return;for(androidx.fragment.app.Fragment fragment:h.getSupportFragmentManager().getFragments())if(fragment instanceof androidx.fragment.app.DialogFragment&&fragment.isAdded())return;if(h.recurringTemplatesOpen){if(h.recurringTemplateDetailOpen){if(changedTemplateId.isEmpty()||changedTemplateId.equals(RecurringTemplatesScreen.selectedIdForRefresh()))RecurringTemplatesScreen.renderDetail(h);}else RecurringTemplatesScreen.render(h);return;}refresh(h);});}

    static int expenseIcon(String key){
        if(key.contains("TRANSPORT"))return com.afrinuts.farmos.R.drawable.ic_expense_transport;
        if(key.contains("FUEL"))return com.afrinuts.farmos.R.drawable.ic_expense_fuel;
        if(key.contains("SALAR")||key.contains("LABOUR"))return com.afrinuts.farmos.R.drawable.ic_person;
        if(key.contains("LAND")||key.contains("FARM"))return com.afrinuts.farmos.R.drawable.ic_nav_sprout;
        if(key.contains("RENT")||key.contains("STORAGE"))return com.afrinuts.farmos.R.drawable.ic_warehouse;
        return com.afrinuts.farmos.R.drawable.ic_photo_expense;
    }

    static void styleExpenseIcon(FinanceHubActivity h,android.widget.ImageView icon,String key,int radius){
        String category=key==null?"":key.toUpperCase(Locale.ROOT);
        boolean sandy=category.contains("LAND")||category.contains("FUEL")||category.contains("INSPECTION")||category.contains("OFFICE_SUPPLIES")||category.equals("OTHER")||category.startsWith("OTHER_");
        icon.setColorFilter(sandy?0xff80601d:FinanceHubState.GREEN);
        icon.setBackground(h.bg(sandy?0xfff3ead8:0xffe2f0e8,radius));
    }

    private static LinearLayout metric(FinanceHubActivity h,String title,String value,boolean primary,boolean sand,boolean currency,int minHeight){
        LinearLayout card=new LinearLayout(h);card.setOrientation(LinearLayout.VERTICAL);card.setMinimumHeight(h.dp(minHeight));card.setPadding(h.dp(16),h.dp(14),h.dp(16),h.dp(14));card.setBackground(h.bg(sand?FinanceHubState.AMBER:Color.WHITE,24));
        if(primary){GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff12804a,0xff075d36});gradient.setCornerRadius(h.dp(24));card.setBackground(gradient);}
        if(sand)((GradientDrawable)card.getBackground()).setStroke(h.dp(1),0xffead59a);
        TextView heading=h.label(title,15,primary?0xffdcefe4:FinanceHubState.MUTED,true);card.addView(heading);
        TextView amount=h.label(value,30,primary?Color.WHITE:FinanceHubState.INK,true);if(currency)amount.setText(currencyAmount(value));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=h.dp(4);card.addView(amount,p);TextView sub=h.label("nothing approved yet",14,primary?0xffdcefe4:FinanceHubState.MUTED,false);LinearLayout.LayoutParams subLp=new LinearLayout.LayoutParams(-1,-2);subLp.topMargin=h.dp(3);card.addView(sub,subLp);card.setTag(amount);return card;
    }
    private static void addNeedsAttentionCard(FinanceHubActivity h,List<ExpenseRecordEntity> rows,java.util.Map<String,ExpenseCategoryEntity> categories,LocalDate today,List<com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity> templates,List<com.afrinuts.farmos.data.local.entity.UserEntity> users){
        List<ExpenseRecordEntity> attentionRows=new ArrayList<>();
        for(ExpenseRecordEntity e:rows){
            if("DISCARDED".equals(e.state))continue;
            if(e.simulation)continue;
            boolean overdue=false;try{overdue="APPROVED".equals(e.state)&&Math.max(0,e.amountTtc)>0&&LocalDate.parse(e.dueDate).isBefore(today);}catch(Exception ignored){}
            boolean review=e.autoApproved&&e.autoReviewReviewedAt==0;
            if(overdue||review)attentionRows.add(e);
        }
        List<com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity> recurringDue=new ArrayList<>();
        List<com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity> recurringScopeInvalid=new ArrayList<>();
        java.util.Map<String,com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity> templatesById=new java.util.HashMap<>();for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template:templates)templatesById.put(template.id,template);
        java.util.Map<String,ExpenseRecordEntity> recurringDrafts=new java.util.LinkedHashMap<>();List<ExpenseRecordEntity> unlinkedDrafts=new ArrayList<>();
        for(ExpenseRecordEntity e:rows)if("DRAFT".equals(e.state)&&e.recurringTemplateId!=null&&!e.recurringTemplateId.isEmpty()){
            if(templatesById.containsKey(e.recurringTemplateId))recurringDrafts.put(e.recurringTemplateId,e);else unlinkedDrafts.add(e);
        }
        for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template:templates){
            ExpenseCategoryEntity category=categories.get(template.categoryKey);
            boolean scopeValid=RecurringRecorderRoles.isChief(template.recorderCapacity)||category!=null&&RecurringRecorderRoles.forCategory(category).contains(template.recorderCapacity);
            if(!scopeValid){recurringScopeInvalid.add(template);continue;}
            if(RecurringDraftEngine.dueDate(template,today)!=null&&!recurringDrafts.containsKey(template.id))recurringDue.add(template);
        }
        LinearLayout card=new LinearLayout(h);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(h.dp(16),h.dp(14),h.dp(16),h.dp(14));GradientDrawable surface=h.bg(Color.WHITE,24);surface.setStroke(h.dp(1),0xffead59a);card.setBackground(surface);
        LinearLayout header=new LinearLayout(h);header.setGravity(Gravity.CENTER_VERTICAL);TextView mark=h.label("!",16,0xff765500,true);mark.setGravity(Gravity.CENTER);mark.setBackground(h.bg(0xfff7eed6,50));header.addView(mark,new LinearLayout.LayoutParams(h.dp(40),h.dp(40)));TextView title=h.label("Needs attention · "+(attentionRows.size()+recurringDue.size()+recurringScopeInvalid.size()+recurringDrafts.size()+unlinkedDrafts.size()),16,FinanceHubState.INK,true);LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(0,-2,1);titleLp.leftMargin=h.dp(12);header.addView(title,titleLp);card.addView(header);
        View divider=new View(h);divider.setBackgroundColor(0xffe9e1cf);LinearLayout.LayoutParams dividerLp=new LinearLayout.LayoutParams(-1,h.dp(1));dividerLp.topMargin=h.dp(10);card.addView(divider,dividerLp);
        if(h.recurringListenerError){TextView error=h.label("Recurring templates could not be checked — drafts due may not show. Check the connection and reopen Expenses.",13,0xffb3402a,true);LinearLayout.LayoutParams errorLp=new LinearLayout.LayoutParams(-1,-2);errorLp.topMargin=h.dp(12);card.addView(error,errorLp);}
        if(attentionRows.isEmpty()&&recurringDue.isEmpty()&&recurringScopeInvalid.isEmpty()&&recurringDrafts.isEmpty()&&unlinkedDrafts.isEmpty()&&!h.recurringListenerError){TextView empty=h.label("✓ Nothing needs attention.",14,FinanceHubState.GREEN,false);LinearLayout.LayoutParams emptyLp=new LinearLayout.LayoutParams(-1,-2);emptyLp.topMargin=h.dp(12);card.addView(empty,emptyLp);}
        else for(int i=0;i<attentionRows.size();i++){
            ExpenseRecordEntity e=attentionRows.get(i);ExpenseCategoryEntity cat=categories.get(e.categoryKey);String category=ExpensePolicy.label(e.categoryKey,cat);boolean overdue=false;try{overdue="APPROVED".equals(e.state)&&LocalDate.parse(e.dueDate).isBefore(today);}catch(Exception ignored){}
            String rowTitle=category+(overdue?" balance overdue":" needs review");String subtitle;if(overdue){long age=0;try{age=Math.max(0,java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(e.dueDate),today));}catch(Exception ignored){}subtitle=FinanceDisplay.money(Math.max(0,e.amountTtc))+" FCFA unpaid · "+age+" day"+(age==1?"":"s")+" past due";}else subtitle=FinanceDisplay.money(e.amountTtc)+" FCFA · auto-approved · review needed";
            LinearLayout item=new LinearLayout(h);item.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams itemLp=new LinearLayout.LayoutParams(-1,-2);itemLp.topMargin=h.dp(12);card.addView(item,itemLp);LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);item.addView(copy,new LinearLayout.LayoutParams(0,-2,1));copy.addView(h.label(rowTitle,15,FinanceHubState.INK,true));TextView detail=h.label(subtitle,13,FinanceHubState.MUTED,false);copy.addView(detail);android.widget.ImageView chevron=new android.widget.ImageView(h);chevron.setImageResource(com.afrinuts.farmos.R.drawable.ic_finance_back_chevron);chevron.setColorFilter(FinanceHubState.MUTED);chevron.setRotation(180);chevron.setScaleType(android.widget.ImageView.ScaleType.CENTER);item.addView(chevron,new LinearLayout.LayoutParams(h.dp(28),h.dp(34)));item.setOnClickListener(v->detail(h,e,cat));
            if(i<attentionRows.size()-1){View rule=new View(h);rule.setBackgroundColor(0xffe9e1cf);LinearLayout.LayoutParams ruleLp=new LinearLayout.LayoutParams(-1,h.dp(1));ruleLp.topMargin=h.dp(10);card.addView(rule,ruleLp);}
        }
        for(java.util.Map.Entry<String,ExpenseRecordEntity> item:recurringDrafts.entrySet()){
            ExpenseRecordEntity draft=item.getValue();com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template=null;for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity candidate:templates)if(candidate.id.equals(item.getKey())){template=candidate;break;}String titleText=template==null?draft.payeeName:template.title;String roleName=template==null?RecurringRecorderRoles.label(draft.recorderCapacity):RecurringRecorderRoles.label(template.recorderCapacity);
            LinearLayout itemView=new LinearLayout(h);itemView.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams itemLp=new LinearLayout.LayoutParams(-1,-2);itemLp.topMargin=h.dp(12);card.addView(itemView,itemLp);LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);itemView.addView(copy,new LinearLayout.LayoutParams(0,-2,1));copy.addView(h.label(titleText+" draft waiting",15,FinanceHubState.INK,true));boolean roleValid=template==null||RecurringRecorderRoles.isChief(template.recorderCapacity)||categories.get(template.categoryKey)!=null&&RecurringRecorderRoles.forCategory(categories.get(template.categoryKey)).contains(template.recorderCapacity);String waitingCopy=roleValid?formatAttentionDate(draft.incurredDate)+" · recorded by the "+roleName+" — not yet submitted":"Recorder role no longer in scope for "+(template==null?draft.categoryKey:ExpensePolicy.label(template.categoryKey,categories.get(template.categoryKey)))+" — edit the template or widen the scope on Categories & thresholds.";copy.addView(h.label(waitingCopy,13,roleValid?FinanceHubState.MUTED:0xff765500,false));android.widget.ImageView chevron=new android.widget.ImageView(h);chevron.setImageResource(com.afrinuts.farmos.R.drawable.ic_finance_back_chevron);chevron.setColorFilter(FinanceHubState.MUTED);chevron.setRotation(180);itemView.addView(chevron,new LinearLayout.LayoutParams(h.dp(28),h.dp(34)));itemView.setOnClickListener(v->detail(h,draft,categories.get(draft.categoryKey)));
        }
        for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template:recurringScopeInvalid){
            String category=ExpensePolicy.label(template.categoryKey,categories.get(template.categoryKey));
            LinearLayout item=new LinearLayout(h);item.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams itemLp=new LinearLayout.LayoutParams(-1,-2);itemLp.topMargin=h.dp(12);card.addView(item,itemLp);LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);item.addView(copy,new LinearLayout.LayoutParams(0,-2,1));copy.addView(h.label(template.title+" needs attention",15,FinanceHubState.INK,true));copy.addView(h.label("Recorder role no longer in scope for "+category+" — edit the template or widen the scope on Categories & thresholds.",13,0xff765500,false));android.widget.ImageView chevron=new android.widget.ImageView(h);chevron.setImageResource(com.afrinuts.farmos.R.drawable.ic_finance_back_chevron);chevron.setColorFilter(FinanceHubState.MUTED);chevron.setRotation(180);item.addView(chevron,new LinearLayout.LayoutParams(h.dp(28),h.dp(34)));item.setOnClickListener(v->RecurringTemplatesScreen.openDetail(h,template.id));
        }
        for(ExpenseRecordEntity draft:unlinkedDrafts){
            LinearLayout itemView=new LinearLayout(h);itemView.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams itemLp=new LinearLayout.LayoutParams(-1,-2);itemLp.topMargin=h.dp(12);card.addView(itemView,itemLp);LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);itemView.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
            String payee=draft.payeeName==null||draft.payeeName.trim().isEmpty()?"Unlinked expense":draft.payeeName;
            copy.addView(h.label(payee+" · "+FinanceDisplay.money(draft.amountTtc)+" FCFA",15,FinanceHubState.INK,true));
            copy.addView(h.label(formatAttentionDate(draft.incurredDate)+" · draft not yet submitted — not linked to a recurring template",13,FinanceHubState.MUTED,false));
            android.widget.ImageView chevron=new android.widget.ImageView(h);chevron.setImageResource(com.afrinuts.farmos.R.drawable.ic_finance_back_chevron);chevron.setColorFilter(FinanceHubState.MUTED);chevron.setRotation(180);itemView.addView(chevron,new LinearLayout.LayoutParams(h.dp(28),h.dp(34)));itemView.setOnClickListener(v->detail(h,draft,categories.get(draft.categoryKey)));
        }
        for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template:recurringDue){
            LocalDate due=RecurringDraftEngine.dueDate(template,today);
            boolean hasHolder=RecurringRecorderRoles.hasActiveHolder(template.recorderCapacity,users);
            String subtitle=FinanceDisplay.money(template.guideAmount)+" FCFA guide · "+RecurringRecorderRoles.label(template.recorderCapacity);
            ExpenseCategoryEntity category=categories.get(template.categoryKey);boolean scopeValid=RecurringRecorderRoles.isChief(template.recorderCapacity)||category!=null&&RecurringRecorderRoles.forCategory(category).contains(template.recorderCapacity);
            if(!scopeValid)subtitle="Recorder role no longer in scope for "+ExpensePolicy.label(template.categoryKey,category)+" — edit the template or widen the scope on Categories & thresholds";
            else if(!hasHolder&&h.chief())subtitle=FinanceDisplay.money(template.guideAmount)+" FCFA guide · no active "+RecurringRecorderRoles.label(template.recorderCapacity)+" account to record it — fill the role in Access & Accounts, or edit the template’s recorder role";
            else subtitle+=" — waiting for the "+RecurringRecorderRoles.label(template.recorderCapacity)+" to record it";
            LinearLayout item=new LinearLayout(h);item.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams itemLp=new LinearLayout.LayoutParams(-1,-2);itemLp.topMargin=h.dp(12);card.addView(item,itemLp);
            LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);item.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
            copy.addView(h.label(template.title+" draft due",15,FinanceHubState.INK,true));
            copy.addView(h.label(due.format(DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH))+" · "+subtitle,13,FinanceHubState.MUTED,false));
            android.widget.ImageView chevron=new android.widget.ImageView(h);chevron.setImageResource(com.afrinuts.farmos.R.drawable.ic_finance_back_chevron);chevron.setColorFilter(FinanceHubState.MUTED);chevron.setRotation(180);chevron.setScaleType(android.widget.ImageView.ScaleType.CENTER);item.addView(chevron,new LinearLayout.LayoutParams(h.dp(28),h.dp(34)));
            item.setOnClickListener(v->RecurringTemplatesScreen.openObligation(h,template));
        }
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=h.dp(12);h.expenseRows.addView(card,lp);
    }
    private static String formatAttentionDate(String value){try{return LocalDate.parse(value).format(DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH));}catch(Exception ignored){return value;}}
    private static CharSequence currencyAmount(String value){android.text.SpannableString text=new android.text.SpannableString(value+" FCFA");text.setSpan(new android.text.style.RelativeSizeSpan(.42f),value.length()+1,text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);return text;}
    private static CharSequence expenseCardAmount(String value){android.text.SpannableString text=new android.text.SpannableString(value+" FCFA");text.setSpan(new android.text.style.RelativeSizeSpan(.62f),value.length()+1,text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);return text;}
    private static TextView pill(FinanceHubActivity h,String text,boolean selected){TextView t=h.label(text,13,selected?FinanceHubState.GREEN:FinanceHubState.INK,true);GradientDrawable background=h.bg(selected?0xffe2f0e8:Color.WHITE,24);background.setStroke(h.dp(1),selected?0xffb8d9c5:0xffe8dcc6);t.setBackground(background);t.setPadding(h.dp(12),h.dp(7),h.dp(12),h.dp(7));return t;}
    private static void stageMessage(FinanceHubActivity h,String door){Toast.makeText(h,door+" arrives in Stage B.",Toast.LENGTH_LONG).show();}

    public static void refresh(FinanceHubActivity h){
        if(h.expenseRows==null)return;
        if(!h.chief()){refreshScoped(h);return;}
        new Thread(()->{
            AppDatabase d=db(h);ExpensePolicy.seed(d,h.farm);
            String uid=new com.afrinuts.farmos.utils.SessionManager(h).getUserUid();
            List<ExpenseRecordEntity> rows=h.chief()?d.expenseRecordDao().byFarm(h.farm):d.expenseRecordDao().byRecorder(h.farm,uid);
            java.util.Map<String,ExpenseCategoryEntity> categories=new java.util.HashMap<>();for(ExpenseCategoryEntity c:d.expenseCategoryDao().forFarm(h.farm))categories.put(c.key,c);
            List<com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity> recurringTemplates=h.chief()?d.recurringTemplateDao().forFarm(h.farm):d.recurringTemplateDao().forCapacity(h.farm,h.capacity);
            List<com.afrinuts.farmos.data.local.entity.UserEntity> activeUsers=new ArrayList<>();for(com.afrinuts.farmos.data.local.entity.UserEntity u:d.userDao().getAllUsers())if(u.getFarmId()==h.farm&&u.isActive())activeUsers.add(u);
            java.time.YearMonth period=expensePeriod(h);String month=String.format(Locale.ROOT,"%04d-%02d",period.getYear(),period.getMonthValue());String periodName=period.getMonth().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH);long approved=0,due=0,due30=0;int waitingCount=0,overdueCount=0,autoReview=0,autoReviewSim=0;LocalDate today=LocalDate.now();java.util.Map<String,Long> categoryTotals=new java.util.LinkedHashMap<>();java.util.Map<String,Long> paidByExpense=new java.util.HashMap<>();java.util.Map<String,Boolean> receiptVerified=new java.util.HashMap<>();boolean simInMonth=false;String oldestOverdue="";
            for(ExpenseRecordEntity e:rows){if("DISCARDED".equals(e.state))continue;long paid=0;for(com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity p:d.expensePaymentDao().forExpense(h.farm,e.id))if(!p.simulation)paid+=p.amount;paidByExpense.put(e.id,paid);long outstanding=Math.max(0,e.amountTtc-paid);
                boolean hasReceipt=e.attachmentRefsJson!=null&&!e.attachmentRefsJson.trim().isEmpty()&&!("[]".equals(e.attachmentRefsJson));receiptVerified.put(e.id,hasReceipt&&com.afrinuts.farmos.data.sync.ExpenseAttachmentVerifier.allUploaded(h,h.farm,e));
                if(e.simulation)simInMonth=true;
                if("SUBMITTED".equals(e.state))waitingCount++;
                if(e.autoApproved&&e.autoReviewReviewedAt==0){autoReview++;if(e.simulation)autoReviewSim++;}
                if("APPROVED".equals(e.state)&&!e.simulation){if(e.incurredDate.startsWith(month)){approved+=e.amountTtc;ExpenseCategoryEntity category=categories.get(e.categoryKey);String name=ExpensePolicy.label(e.categoryKey,category);categoryTotals.put(name,categoryTotals.getOrDefault(name,0L)+e.amountTtc);}due+=outstanding;try{LocalDate dueDate=LocalDate.parse(e.dueDate);if(outstanding>0&&dueDate.isBefore(today)){overdueCount++;long age=java.time.temporal.ChronoUnit.DAYS.between(dueDate,today);if(age>0&&(oldestOverdue.isEmpty()||age>Long.parseLong(oldestOverdue)))oldestOverdue=String.valueOf(age);}if(outstanding>0&&!dueDate.isBefore(today)&&!dueDate.isAfter(today.plusDays(30)))due30+=outstanding;}catch(Exception ignored){}}}
            final long finalApproved=approved,finalDue=due,finalDue30=due30;final int finalWaiting=waitingCount,finalOverdue=overdueCount,finalReview=autoReview,finalReviewSim=autoReviewSim;final String finalOldest=oldestOverdue;final boolean finalSim=simInMonth;final String queueSummary=ExpenseApprovalRoute.queueSummary(rows,receiptVerified);
            final java.util.Map<String,Long> finalCategories=categoryTotals;final java.util.Map<String,Long> finalPaidByExpense=paidByExpense;
            h.runOnUiThread(()->{
                if(h.isFinishing()||h.expenseRows==null)return;
                h.expenseTotal.setText(currencyAmount(FinanceDisplay.money(finalApproved)));
                h.expenseDue.setText(currencyAmount(FinanceDisplay.money(finalDue)));
                h.expenseWaiting.setText(String.valueOf(finalWaiting));h.expenseDue30.setText(String.valueOf(finalReview));
                h.expenseApprovedSub.setText(finalCategories.isEmpty()?"FCFA · nothing approved yet":"FCFA · "+String.join(", ",finalCategories.keySet()));h.expenseDueSub.setText(finalDue==0?"FCFA · nothing unpaid":finalOverdue==0?"FCFA · no overdue balances":"FCFA · oldest "+finalOldest+" days overdue");h.expenseWaitingSub.setText(finalWaiting==0?"nothing waiting":queueSummary);h.expenseReviewSub.setText(finalReview==0?"nothing to review":finalReview+" expense"+(finalReview==1?"":"s")+" awaiting review"+(finalReviewSim==0?"":" · "+finalReviewSim+" SIM"));
                h.expenseRows.removeAllViews();
                if(finalSim){LinearLayout simNote=new LinearLayout(h);simNote.setPadding(h.dp(13),h.dp(9),h.dp(13),h.dp(9));simNote.setBackground(h.bg(FinanceHubState.AMBER,15));simNote.addView(h.label("SIM expenses are labelled and excluded from every total on this screen.",12,0xff765500,true));h.expenseRows.addView(simNote);}
                addNeedsAttentionCard(h,rows,categories,today,recurringTemplates,activeUsers);
                LinearLayout categoryHeader=new LinearLayout(h);categoryHeader.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams categoryHeaderLp=new LinearLayout.LayoutParams(-1,-2);categoryHeaderLp.topMargin=h.dp(16);h.expenseRows.addView(categoryHeader,categoryHeaderLp);TextView categoryTitle=h.label("By category · "+periodName,16,FinanceHubState.INK,true);categoryHeader.addView(categoryTitle,new LinearLayout.LayoutParams(0,-2,1));categoryHeader.addView(h.label("Approved only",13,FinanceHubState.MUTED,true));LinearLayout categoryCard=new LinearLayout(h);categoryCard.setOrientation(LinearLayout.VERTICAL);categoryCard.setPadding(h.dp(16),h.dp(14),h.dp(16),h.dp(14));GradientDrawable categorySurface=h.bg(Color.WHITE,24);categorySurface.setStroke(h.dp(1),0xfff0e7d8);categoryCard.setBackground(categorySurface);LinearLayout.LayoutParams categoryLp=new LinearLayout.LayoutParams(-1,-2);categoryLp.topMargin=h.dp(8);h.expenseRows.addView(categoryCard,categoryLp);if(finalCategories.isEmpty())categoryCard.addView(h.label("No approved expenses in "+periodName+" yet.",13,FinanceHubState.MUTED,false));else{java.util.List<java.util.Map.Entry<String,Long>> ordered=new java.util.ArrayList<>(finalCategories.entrySet());ordered.sort((a,b)->Long.compare(b.getValue(),a.getValue()));java.util.List<java.util.Map.Entry<String,Long>> shownRows=new java.util.ArrayList<>();long otherTotal=0;for(int i=0;i<ordered.size();i++){if(i<4)shownRows.add(ordered.get(i));else otherTotal+=ordered.get(i).getValue();}if(otherTotal>0)shownRows.add(new java.util.AbstractMap.SimpleEntry<>("Other categories",otherTotal));int shown=0;for(java.util.Map.Entry<String,Long> entry:shownRows){shown++;LinearLayout row=new LinearLayout(h);row.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams rowLp=new LinearLayout.LayoutParams(-1,-2);rowLp.topMargin=h.dp(shown==1?2:14);categoryCard.addView(row,rowLp);TextView name=h.label(entry.getKey(),14,FinanceHubState.MUTED,true);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));int percent=finalApproved==0?0:(int)Math.round(entry.getValue()*100.0/finalApproved);row.addView(h.label(FinanceDisplay.money(entry.getValue())+" · "+percent+"%",14,FinanceHubState.INK,true));android.widget.ProgressBar bar=ExpenseReportsScreen.categoryBar(h,entry.getKey(),entry.getValue(),finalApproved,shown==1);LinearLayout.LayoutParams barLp=new LinearLayout.LayoutParams(-1,h.dp(8));barLp.topMargin=h.dp(6);categoryCard.addView(bar,barLp);}}
                LinearLayout toolsHeader=new LinearLayout(h);toolsHeader.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams toolsTitleLp=new LinearLayout.LayoutParams(-1,-2);toolsTitleLp.topMargin=h.dp(16);h.expenseRows.addView(toolsHeader,toolsTitleLp);toolsHeader.addView(h.label("Expenses tools",17,FinanceHubState.INK,true),new LinearLayout.LayoutParams(0,-2,1));toolsHeader.addView(h.label("Tap to open",13,FinanceHubState.MUTED,true));String[] toolNames={"Approvals queue","Categories & thresholds","Recurring templates","Expense reports"};String[] toolSubs={queueSummary,"Chief only · accounts, evidence, limits","Manage scheduled expense drafts","By category, supplier, lot and ageing"};int[] toolIcons={com.afrinuts.farmos.R.drawable.ic_balance_check,com.afrinuts.farmos.R.drawable.ic_settings,com.afrinuts.farmos.R.drawable.ic_refresh_due,com.afrinuts.farmos.R.drawable.ic_bar_chart};for(int ti=0;ti<toolNames.length;ti++)addToolCard(h,h.expenseRows,toolNames[ti],toolSubs[ti],toolIcons[ti]);
                String[] groups={"Waiting approval","Approved · unpaid","Paid","Drafts","Returned","Rejected","Reversed"};for(String group:groups){List<ExpenseRecordEntity> matches=new ArrayList<>();for(ExpenseRecordEntity e:rows){if("DISCARDED".equals(e.state))continue;long paid=finalPaidByExpense.getOrDefault(e.id,0L);boolean paidAll="APPROVED".equals(e.state)&&paid>=e.amountTtc;String actual="SUBMITTED".equals(e.state)?groups[0]:"APPROVED".equals(e.state)?(paidAll?groups[2]:groups[1]):"RETURNED".equals(e.state)?groups[4]:"REJECTED".equals(e.state)?groups[5]:"REVERSED".equals(e.state)?groups[6]:groups[3];if(group.equals(actual))matches.add(e);}TextView groupLabel=h.label(group.toUpperCase(Locale.ROOT),14,FinanceHubState.MUTED,true);LinearLayout.LayoutParams glp=new LinearLayout.LayoutParams(-1,-2);glp.topMargin=h.dp(16);h.expenseRows.addView(groupLabel,glp);if(matches.isEmpty()){h.expenseRows.addView(h.label("Nothing in this group.",12,FinanceHubState.MUTED,false));continue;}
                for(ExpenseRecordEntity e:matches){
                    LinearLayout card=new LinearLayout(h);card.setGravity(Gravity.TOP);card.setPadding(h.dp(14),h.dp(14),h.dp(14),h.dp(14));card.setBackground(h.bg(Color.WHITE,24));
                    LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=h.dp(10);h.expenseRows.addView(card,cp);
                    android.widget.ImageView icon=new android.widget.ImageView(h);icon.setImageResource(expenseIcon(e.categoryKey));styleExpenseIcon(h,icon,e.categoryKey,18);icon.setPadding(h.dp(11),h.dp(11),h.dp(11),h.dp(11));card.addView(icon,new LinearLayout.LayoutParams(h.dp(48),h.dp(48)));
                    LinearLayout titleCol=new LinearLayout(h);titleCol.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(0,-2,1);titleLp.leftMargin=h.dp(10);card.addView(titleCol,titleLp);
                    ExpenseCategoryEntity cat=categories.get(e.categoryKey);
                    TextView title=h.label(ExpensePolicy.label(e.categoryKey,cat),16,FinanceHubState.INK,true);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);titleCol.addView(title);
                    String subtitle=(e.payeeName.isEmpty()?"Payee not set":e.payeeName)+" · "+e.incurredDate;
                    TextView sub=h.label(subtitle,13,FinanceHubState.MUTED,false);titleCol.addView(sub);
                    LinearLayout amountCol=new LinearLayout(h);amountCol.setGravity(Gravity.RIGHT);amountCol.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(h.dp(132),-2);ap.leftMargin=h.dp(10);card.addView(amountCol,ap);
                    TextView amount=h.label(FinanceDisplay.money(e.amountTtc),16,FinanceHubState.INK,true);amount.setText(expenseCardAmount(FinanceDisplay.money(e.amountTtc)));amount.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);amount.setSingleLine(true);amount.setMaxLines(1);amount.setIncludeFontPadding(false);amount.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM);amountCol.addView(amount,new LinearLayout.LayoutParams(-1,-2));
                    String stateValue=e.state;if("APPROVED".equals(e.state)){long paid=finalPaidByExpense.getOrDefault(e.id,0L);stateValue=paid==0?"Approved unpaid":paid>=e.amountTtc?"Paid":"Partially paid";}
                    TextView state=h.label("",12,FinanceHubState.GREEN,true);ExpenseStatePill.apply(state,ExpenseStatePill.forRecord(e,finalPaidByExpense.getOrDefault(e.id,0L)),24);state.setGravity(Gravity.CENTER);state.setSingleLine(true);state.setMinWidth(0);state.setMinimumWidth(0);state.setPadding(h.dp(9),h.dp(4),h.dp(9),h.dp(4));amountCol.addView(state,new LinearLayout.LayoutParams(-2,-2));
                    if(e.simulation){TextView sim=h.label("SIM",11,0xff805d11,true);sim.setBackground(h.bg(0xfff4e8c9,22));sim.setPadding(h.dp(8),h.dp(3),h.dp(8),h.dp(3));amountCol.addView(sim);}
                    card.setOnClickListener(v->detail(h,e,cat));
                }
                }
                h.expenseEmpty.setVisibility(View.GONE);
            });
        }).start();
    }

    private static void renderScoped(FinanceHubActivity h){
        LinearLayout root=h.content;
        LinearLayout summary=new LinearLayout(h);summary.setOrientation(LinearLayout.HORIZONTAL);String month=LocalDate.now().getMonth().getDisplayName(java.time.format.TextStyle.FULL,Locale.ENGLISH);
        LinearLayout mine=commercialMetric(h,"My expenses · "+month,"0","FCFA · no expenses recorded",true);LinearLayout waiting=commercialMetric(h,"Waiting for a chief","0","No expense waiting",false);summary.addView(mine,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(0,-2,1);gap.leftMargin=h.dp(8);summary.addView(waiting,gap);LinearLayout.LayoutParams slp=new LinearLayout.LayoutParams(-1,-2);slp.topMargin=h.dp(12);root.addView(summary,slp);h.expenseTotal=(TextView)mine.getTag();h.expenseWaiting=(TextView)waiting.getTag();h.expenseHomeSub=(TextView)mine.getChildAt(2);h.expenseWaitingSub=(TextView)waiting.getChildAt(2);
        LinearLayout scope=new LinearLayout(h);scope.setOrientation(LinearLayout.VERTICAL);scope.setPadding(h.dp(16),h.dp(15),h.dp(16),h.dp(15));scope.setBackground(h.bg(Color.WHITE,20));scope.addView(h.label("You can record",17,FinanceHubState.INK,true));LinearLayout allowed=new LinearLayout(h);allowed.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams allowedLp=new LinearLayout.LayoutParams(-1,-2);allowedLp.topMargin=h.dp(5);scope.addView(allowed,allowedLp);List<ExpensePolicy.Category> allowedCategories=ExpensePolicy.forCapacity(h.capacity);List<String> allowedNames=new ArrayList<>();for(ExpensePolicy.Category c:allowedCategories)allowedNames.add(c.name);addWrappedScopeChips(h,allowed,allowedNames,true);
        TextView not=h.label("Not in your scope",17,FinanceHubState.INK,true);LinearLayout.LayoutParams nlp=new LinearLayout.LayoutParams(-1,-2);nlp.topMargin=h.dp(9);scope.addView(not,nlp);LinearLayout restricted=new LinearLayout(h);restricted.setOrientation(LinearLayout.VERTICAL);scope.addView(restricted);List<String> restrictedNames=new ArrayList<>();for(String name:new String[]{"Salaries","Transport to buyer","Categories","Reports","Accounting"}){boolean offered=false;for(String allowedName:allowedNames)if(allowedName.equalsIgnoreCase(name)){offered=true;break;}if(!offered)restrictedNames.add(name);}addWrappedScopeChips(h,restricted,restrictedNames,false);
        LinearLayout.LayoutParams scopeLp=new LinearLayout.LayoutParams(-1,-2);scopeLp.topMargin=h.dp(12);root.addView(scope,scopeLp);TextView recent=h.label("MY RECENT EXPENSES",14,FinanceHubState.MUTED,true);LinearLayout.LayoutParams recentLp=new LinearLayout.LayoutParams(-1,-2);recentLp.topMargin=h.dp(16);root.addView(recent,recentLp);LinearLayout rows=new LinearLayout(h);rows.setOrientation(LinearLayout.VERTICAL);root.addView(rows);h.expenseRows=rows;
        LinearLayout note=new LinearLayout(h);note.setGravity(Gravity.TOP);note.setOrientation(LinearLayout.HORIZONTAL);note.setPadding(h.dp(14),h.dp(14),h.dp(14),h.dp(14));note.setBackground(h.bg(FinanceHubState.AMBER,18));note.addView(h.label("!",17,0xff765500,true));TextView text=h.label("You record inside your scope and follow your own expenses to Paid. Approval, payment, categories and reports are not available here.",14,0xff765500,true);LinearLayout.LayoutParams textLp=new LinearLayout.LayoutParams(0,-2,1);textLp.leftMargin=h.dp(12);note.addView(text,textLp);LinearLayout.LayoutParams noteLp=new LinearLayout.LayoutParams(-1,-2);noteLp.topMargin=h.dp(14);root.addView(note,noteLp);root.addView(new View(h),new LinearLayout.LayoutParams(1,h.dp(136)));refreshScoped(h);
    }
    private static LinearLayout commercialMetric(FinanceHubActivity h,String title,String value,String subtitle,boolean primary){
        LinearLayout card=new LinearLayout(h);card.setOrientation(LinearLayout.VERTICAL);card.setGravity(Gravity.TOP);card.setMinimumHeight(h.dp(138));card.setPadding(h.dp(14),h.dp(12),h.dp(14),h.dp(12));card.setBackground(h.bg(primary?FinanceHubState.GREEN:Color.WHITE,24));
        TextView heading=h.label(title,13,primary?0xffdcefe4:FinanceHubState.MUTED,true);card.addView(heading);
        TextView amount=h.label(value,25,primary?Color.WHITE:FinanceHubState.INK,true);LinearLayout.LayoutParams amountLp=new LinearLayout.LayoutParams(-1,-2);amountLp.topMargin=h.dp(3);card.addView(amount,amountLp);
        TextView sub=h.label(subtitle,13,primary?0xffdcefe4:FinanceHubState.MUTED,false);LinearLayout.LayoutParams subLp=new LinearLayout.LayoutParams(-1,-2);subLp.topMargin=h.dp(3);card.addView(sub,subLp);card.setTag(amount);return card;
    }
    private static void addWrappedScopeChips(FinanceHubActivity h,LinearLayout target,List<String> names,boolean allowed){target.post(()->{int width=target.getWidth();if(width<=0)return;target.removeAllViews();LinearLayout row=new LinearLayout(h);row.setOrientation(LinearLayout.HORIZONTAL);target.addView(row,new LinearLayout.LayoutParams(-1,-2));int used=0;for(String name:names){TextView chip=scopeChip(h,name,allowed);chip.setSingleLine(true);chip.measure(View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));int chipWidth=chip.getMeasuredWidth();int gap=h.dp(7);if(used>0&&used+chipWidth+gap>width){row=new LinearLayout(h);row.setOrientation(LinearLayout.HORIZONTAL);LinearLayout.LayoutParams rowLp=new LinearLayout.LayoutParams(-1,-2);rowLp.topMargin=h.dp(3);target.addView(row,rowLp);used=0;}row.addView(chip);used+=chipWidth+gap;}});}
    private static TextView scopeChip(FinanceHubActivity h,String value,boolean allowed){TextView chip=h.label(value,14,allowed?FinanceHubState.GREEN:FinanceHubState.MUTED,true);chip.setSingleLine(true);chip.setBackground(h.bg(allowed?0xffe2f0e8:0xffefebe2,24));chip.setPadding(h.dp(12),h.dp(6),h.dp(12),h.dp(6));if(!allowed)chip.setPaintFlags(chip.getPaintFlags()|android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.topMargin=h.dp(7);lp.rightMargin=h.dp(7);chip.setLayoutParams(lp);return chip;}
    private static void refreshScoped(FinanceHubActivity h){
        if(h.expenseRows==null)return;new Thread(()->{AppDatabase d=db(h);ExpensePolicy.seed(d,h.farm);List<ExpenseRecordEntity> rows=new ArrayList<>();for(ExpenseRecordEntity record:d.expenseRecordDao().byRecorder(h.farm,new com.afrinuts.farmos.utils.SessionManager(h).getUserUid()))if(!"DISCARDED".equals(record.state))rows.add(record);List<com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity> dueTemplates=new ArrayList<>();LocalDate today=LocalDate.now();for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template:d.recurringTemplateDao().forCapacity(h.farm,h.capacity))if(RecurringDraftEngine.dueDate(template,today)!=null)dueTemplates.add(template);for(ExpenseRecordEntity e:rows)if(e.attachmentRefsJson!=null&&!"[]".equals(e.attachmentRefsJson))com.afrinuts.farmos.data.sync.ExpenseAttachmentVerifier.allUploaded(h,h.farm,e);java.util.Map<String,ExpenseCategoryEntity> categories=new java.util.HashMap<>();for(ExpenseCategoryEntity c:d.expenseCategoryDao().forFarm(h.farm))categories.put(c.key,c);java.util.Map<String,Long> paidByExpense=new java.util.HashMap<>();long mine=0;int waiting=0,monthCount=0;String month=LocalDate.now().toString().substring(0,7),waitingCategory="";boolean simTransport=false;for(ExpenseRecordEntity e:rows){long recordedPaid=0;for(com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity payment:d.expensePaymentDao().forExpense(h.farm,e.id))if(!payment.simulation)recordedPaid+=payment.amount;paidByExpense.put(e.id,recordedPaid);if("SUBMITTED".equals(e.state)&&!e.simulation){waiting++;if(waitingCategory.isEmpty()){ExpenseCategoryEntity cat=categories.get(e.categoryKey);waitingCategory=ExpensePolicy.label(e.categoryKey,cat);}}if(e.incurredDate.startsWith(month)&&!"DRAFT".equals(e.state)){if(!e.simulation){mine+=e.amountTtc;monthCount++;}simTransport|=e.simulation;}}
            long total=mine;int pending=waiting,periodCount=monthCount;String monthSub=periodCount==0?"FCFA · no expenses recorded":("FCFA · "+periodCount+" expense"+(periodCount==1?"":"s")+(simTransport?", SIM transport excluded from totals":""));String waitingSub=pending==0?"No expense waiting":waitingCategory+" · waiting Hamza or Sekou";h.runOnUiThread(()->{if(h.isFinishing()||h.expenseRows==null)return;h.expenseTotal.setText(FinanceDisplay.money(total));h.expenseWaiting.setText(String.valueOf(pending));h.expenseHomeSub.setText(monthSub);h.expenseWaitingSub.setText(waitingSub);h.expenseRows.removeAllViews();addScopedRecurringObligations(h,dueTemplates,today);if(rows.isEmpty()){if(!dueTemplates.isEmpty())return;TextView empty=h.label("No expenses recorded yet — tap + to record your first.",14,FinanceHubState.MUTED,false);LinearLayout.LayoutParams emptyLp=new LinearLayout.LayoutParams(-1,-2);emptyLp.topMargin=h.dp(8);h.expenseRows.addView(empty,emptyLp);return;}for(ExpenseRecordEntity e:rows){ExpenseCategoryEntity category=categories.get(e.categoryKey);String name=ExpensePolicy.label(e.categoryKey,category);LinearLayout card=new LinearLayout(h);card.setGravity(Gravity.TOP);card.setPadding(h.dp(14),h.dp(14),h.dp(14),h.dp(14));card.setBackground(h.bg(Color.WHITE,24));LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(-1,-2);clp.topMargin=h.dp(8);h.expenseRows.addView(card,clp);android.widget.ImageView icon=new android.widget.ImageView(h);icon.setImageResource("TRANSPORT_TO_BUYER".equals(e.categoryKey)?com.afrinuts.farmos.R.drawable.ic_expense_transport:com.afrinuts.farmos.R.drawable.ic_photo_expense);icon.setColorFilter(FinanceHubState.GREEN);icon.setBackground(h.bg(0xffe2f0e8,16));icon.setPadding(h.dp(11),h.dp(11),h.dp(11),h.dp(11));card.addView(icon,new LinearLayout.LayoutParams(h.dp(48),h.dp(48)));LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams copyLp=new LinearLayout.LayoutParams(0,-2,1);copyLp.leftMargin=h.dp(10);card.addView(copy,copyLp);TextView title=h.label(name,16,FinanceHubState.INK,true);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(title);if(e.simulation)copy.addView(scopeChip(h,"SIM",false));boolean hasRefs=e.attachmentRefsJson!=null&&!e.attachmentRefsJson.trim().isEmpty()&&!"[]".equals(e.attachmentRefsJson);String receipt=hasRefs?(com.afrinuts.farmos.data.sync.ExpenseReceiptStatus.allUploaded(e.attachmentRefsJson)?"receipt attached":"Receipt upload pending — will retry"):"no receipt";String subtitle=(e.payeeName.isEmpty()?"":e.payeeName+" · ")+"you recorded · "+receipt;TextView sub=h.label(subtitle,13,FinanceHubState.MUTED,false);sub.setMaxLines(3);copy.addView(sub);LinearLayout amountCol=new LinearLayout(h);amountCol.setOrientation(LinearLayout.VERTICAL);amountCol.setGravity(Gravity.RIGHT);LinearLayout.LayoutParams alp=new LinearLayout.LayoutParams(h.dp(132),-2);alp.leftMargin=h.dp(10);card.addView(amountCol,alp);TextView amount=h.label(FinanceDisplay.money(e.amountTtc),19,FinanceHubState.INK,true);amount.setText(expenseCardAmount(FinanceDisplay.money(e.amountTtc)));amount.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);amount.setSingleLine(true);amount.setMaxLines(1);amount.setIncludeFontPadding(false);amount.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM);amountCol.addView(amount,new LinearLayout.LayoutParams(-1,-2));TextView badge=h.label("",10,FinanceHubState.GREEN,true);ExpenseStatePill.apply(badge,ExpenseStatePill.forRecord(e,paidByExpense.getOrDefault(e.id,0L)),24);badge.setGravity(Gravity.CENTER);badge.setSingleLine(true);badge.setMinWidth(0);badge.setMinimumWidth(0);badge.setIncludeFontPadding(false);badge.setPadding(h.dp(10),h.dp(5),h.dp(10),h.dp(5));LinearLayout.LayoutParams badgeLp=new LinearLayout.LayoutParams(-2,-2);badgeLp.gravity=Gravity.RIGHT;badgeLp.topMargin=h.dp(5);amountCol.addView(badge,badgeLp);card.setOnClickListener(v->detail(h,e,category));}});
        }).start();
    }

    private static void addScopedRecurringObligations(FinanceHubActivity h,List<com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity> templates,LocalDate today){
        if(templates.isEmpty())return;
        TextView heading=h.label("DUE RECURRING DRAFTS",14,FinanceHubState.MUTED,true);
        LinearLayout.LayoutParams headingLp=new LinearLayout.LayoutParams(-1,-2);headingLp.topMargin=h.dp(10);h.expenseRows.addView(heading,headingLp);
        for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template:templates){
            LocalDate due=RecurringDraftEngine.dueDate(template,today);if(due==null)continue;
            LinearLayout card=new LinearLayout(h);card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(h.dp(14),h.dp(13),h.dp(14),h.dp(13));card.setBackground(h.bg(Color.WHITE,20));LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);cardLp.topMargin=h.dp(7);h.expenseRows.addView(card,cardLp);
            android.widget.ImageView icon=new android.widget.ImageView(h);icon.setImageResource(expenseIcon(template.categoryKey));styleExpenseIcon(h,icon,template.categoryKey,15);icon.setPadding(h.dp(10),h.dp(10),h.dp(10),h.dp(10));card.addView(icon,new LinearLayout.LayoutParams(h.dp(44),h.dp(44)));
            LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams copyLp=new LinearLayout.LayoutParams(0,-2,1);copyLp.leftMargin=h.dp(10);card.addView(copy,copyLp);copy.addView(h.label(template.title,15,FinanceHubState.INK,true));copy.addView(h.label("Draft due "+due.format(DateTimeFormatter.ofPattern("d MMM",Locale.ENGLISH))+" · guide "+FinanceDisplay.money(template.guideAmount)+" FCFA",12,FinanceHubState.MUTED,false));
            TextView role=h.label(RecurringRecorderRoles.label(template.recorderCapacity),11,FinanceHubState.GREEN,true);role.setGravity(Gravity.CENTER);role.setSingleLine(true);role.setBackground(h.bg(0xffe2f0e8,24));role.setPadding(h.dp(8),h.dp(5),h.dp(8),h.dp(5));card.addView(role);card.setOnClickListener(v->RecurringTemplatesScreen.openObligation(h,template));
        }
    }

    public static void showRecord(FinanceHubActivity h){
        if("OWNER".equals(h.capacity)){RecordExpenseDialog.show(h);return;}
        new Thread(()->{AppDatabase d=db(h);List<com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity> available=d.recurringTemplateDao().forCapacity(h.farm,h.capacity);com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity found=null;ExpenseRecordEntity existing=null;LocalDate today=LocalDate.now();for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity t:available){for(ExpenseRecordEntity e:d.expenseRecordDao().byRecurringTemplate(h.farm,t.id))if("DRAFT".equals(e.state)){found=t;existing=e;break;}if(found!=null)break;}if(found==null)for(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity t:available)if(RecurringDraftEngine.dueDate(t,today)!=null){found=t;break;}final com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template=found;final ExpenseRecordEntity draft=existing;h.runOnUiThread(()->{if(h.isFinishing())return;if(template==null)RecordExpenseDialog.show(h);else RecurringTemplatesScreen.showDueChoice(h,template,draft);});},"recurring-draft-choice").start();
    }

    static void openDetail(FinanceHubActivity h,ExpenseRecordEntity e){
        new Thread(()->{
            ExpenseCategoryEntity category=null;
            try{category=db(h).expenseCategoryDao().get(h.farm,e.categoryKey);}catch(Exception ignored){}
            ExpenseCategoryEntity ready=category;
            h.runOnUiThread(()->detail(h,e,ready));
        },"expense-detail-open").start();
    }
    private static void detail(FinanceHubActivity h,ExpenseRecordEntity e,ExpenseCategoryEntity category){
        ExpenseDetailScreen.show(h,e,category);
    }
    private static void submit(FinanceHubActivity h,ExpenseRecordEntity e){
        ExpenseLifecycle.submit(h,h.farm,e,true,message->h.runOnUiThread(()->{Toast.makeText(h,message,Toast.LENGTH_LONG).show();refresh(h);}));
    }
}
