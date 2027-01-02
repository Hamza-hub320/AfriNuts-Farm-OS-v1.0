package com.afrinuts.farmos.ui.finance;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.FinanceDisplay;
import com.afrinuts.farmos.utils.SessionManager;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Screen 2: expense entry sheet. */
public final class RecordExpenseDialog {
    private RecordExpenseDialog() {}
    public static void show(FinanceHubActivity h) { show(h,null); }

    public static void show(FinanceHubActivity h, ExpenseRecordEntity editing) {
        new Thread(() -> {
            ExpensePolicy.refreshSettingsFromServer(h,h.farm);
            List<SupplierEntity> suppliers;
            try { suppliers=AppDatabase.getInstance(h).supplierDao().getActiveSuppliers(h.farm); }
            catch(Exception ignored) { suppliers=new ArrayList<>(); }
            List<QualityBatchEntity> lots;
            try { lots=AppDatabase.getInstance(h).qualityBatchDao().getActiveBatchesByFarmId(h.farm); }
            catch(Exception ignored) { lots=new ArrayList<>(); }
            List<ExpensePolicy.Category> categories;
            try { categories=ExpensePolicy.forCapacity(AppDatabase.getInstance(h),h.farm,h.capacity); }
            catch(Exception ignored) { categories=ExpensePolicy.forCapacity(h.capacity); }
            List<SupplierEntity> ready=suppliers;
            List<QualityBatchEntity> readyLots=lots;
            List<ExpensePolicy.Category> readyCategories=categories;
            h.runOnUiThread(() -> build(h,editing,ready,readyLots,readyCategories));
        }).start();
    }

    public static void showCorrection(FinanceHubActivity h,ExpenseRecordEntity rejected){
        ExpenseRecordEntity corrected=new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(rejected),ExpenseRecordEntity.class);
        String originalId=rejected.id;boolean reversed="REVERSED".equals(rejected.state);corrected.id="";corrected.reference="";corrected.state="DRAFT";corrected.recorderUid="";corrected.recorderCapacity="";corrected.createdAt=0;corrected.submittedAt=0;corrected.approvalsJson="[]";corrected.journalEntryId="";corrected.reversalOfId=reversed?originalId:"";corrected.reversedById="";corrected.correctionOfId=reversed?"":originalId;corrected.historyJson="[]";corrected.reversalReason="";corrected.reversedByUid="";corrected.reversedAt=0;corrected.synced=false;
        show(h,corrected);
    }

    private static void build(FinanceHubActivity h, ExpenseRecordEntity editing, List<SupplierEntity> suppliers,List<QualityBatchEntity> lots,List<ExpensePolicy.Category> categories) {
        if(categories.isEmpty()){Toast.makeText(h,"No expense categories are available for your role.",Toast.LENGTH_LONG).show();return;}
        h.pendingEvidence=null;h.pendingEvidenceName=null;
        LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(h.dp(2),0,h.dp(2),h.dp(6));
        ExpensePolicy.Settings policy=ExpensePolicy.settings(h,h.farm);

        LinearLayout tags=new LinearLayout(h);tags.setOrientation(LinearLayout.HORIZONTAL);
        boolean recurring=editing!=null&&!editing.recurringTemplateId.isEmpty();
        tags.addView(tag(h,recurring?"RECURRING DRAFT":"TYPED BY HAND",recurring?0xffe2f0e8:FinanceHubState.AMBER,recurring?FinanceHubState.GREEN:0xff765500));
        if(!"CEO".equals(h.capacity)&&!"CFO".equals(h.capacity)){TextView scoped=tag(h,"SCOPED RECORDER",0xffe2f0e8,FinanceHubState.GREEN);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.leftMargin=h.dp(8);tags.addView(scoped,p);}
        form.addView(tags);
        TextView intro=infoCard(h,"The category picks the account it posts to — you never type or see account numbers. The approval route is shown before you submit.",0xfff6f1e7,FinanceHubState.INK);
        LinearLayout.LayoutParams introLp=new LinearLayout.LayoutParams(-1,-2);introLp.topMargin=h.dp(12);form.addView(intro,introLp);

        Spinner category=new Spinner(h);List<String> categoryNames=new ArrayList<>();for(ExpensePolicy.Category c:categories)categoryNames.add(c.name);h.styleManualAccountPicker(category,categoryNames);
        addField(h,form,"Category",category);
        if(editing!=null&&!editing.categoryKey.isEmpty())for(int i=0;i<categories.size();i++)if(editing.categoryKey.equals(categories.get(i).key)){category.setSelection(i);break;}
        TextView categoryHint=h.label("",13,FinanceHubState.GREEN,true);addHint(h,form,categoryHint);

        List<String> payeeNames=new ArrayList<>();payeeNames.add("Choose supplier or one-off payee");payeeNames.add("One-off payee…");for(SupplierEntity supplier:suppliers)payeeNames.add(supplier.getName());
        String[] oneOffPayee={editing!=null&&editing.supplierId.isEmpty()?editing.payeeName:""};
        Spinner payeePicker=new Spinner(h);h.styleManualAccountPicker(payeePicker,payeeNames);addField(h,form,"Supplier / payee",payeePicker);
        if(editing!=null&&!editing.supplierId.isEmpty()){
            for(int i=0;i<suppliers.size();i++)if(String.valueOf(suppliers.get(i).getId()).equals(editing.supplierId)){payeePicker.setSelection(i+2);break;}
        }else if(editing!=null&&!oneOffPayee[0].isEmpty())payeePicker.setSelection(1);
        TextView payeeHint=h.label("",13,FinanceHubState.GREEN,false);addHint(h,form,payeeHint);

        EditText amount=h.input(form,"Amount — actual, in FCFA",editing==null?"":String.valueOf(editing.amountTtc),true);amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        String amountHelper=recurring?recurringGuideHelper(editing):"Enter the amount paid or owed, as a whole FCFA amount.";
        TextView amountHint=h.label(amountHelper,12,FinanceHubState.MUTED,false);addHint(h,form,amountHint);
        boolean existingExpense=editing!=null&&editing.createdAt>0;
        EditText editReason=existingExpense?h.input(form,"What changed and why? (optional)","",false):null;if(editReason!=null){editReason.setMinLines(2);editReason.setGravity(Gravity.TOP|Gravity.START);}
        LinearLayout capitalBox=new LinearLayout(h);capitalBox.setTag("preserve_dialog_surface");capitalBox.setOrientation(LinearLayout.VERTICAL);capitalBox.setPadding(h.dp(14),h.dp(12),h.dp(14),h.dp(12));GradientDrawable capitalBg=h.bg(0xfff6f1e7,18);capitalBg.setStroke(h.dp(1),0xffe9e1cf);capitalBox.setBackground(capitalBg);capitalBox.setVisibility(View.GONE);capitalBox.addView(h.label("At "+FinanceDisplay.money(policy.capital)+" FCFA — asset or expense?",14,FinanceHubState.INK,true));RadioGroup capitalChoice=new RadioGroup(h);capitalChoice.setOrientation(RadioGroup.HORIZONTAL);RadioButton expenseChoice=new RadioButton(h);expenseChoice.setMinHeight(h.dp(48));expenseChoice.setText("Expense");expenseChoice.setId(View.generateViewId());RadioButton assetChoice=new RadioButton(h);assetChoice.setMinHeight(h.dp(48));assetChoice.setText("Asset");assetChoice.setId(View.generateViewId());capitalChoice.addView(expenseChoice);capitalChoice.addView(assetChoice);capitalBox.addView(capitalChoice);LinearLayout.LayoutParams capitalLp=new LinearLayout.LayoutParams(-1,-2);capitalLp.topMargin=h.dp(8);form.addView(capitalBox,capitalLp);if(editing!=null&&editing.amountTtc>=policy.capital)capitalChoice.check("ASSET".equals(editing.capitalTreatment)?assetChoice.getId():expenseChoice.getId());

        LinearLayout dates=new LinearLayout(h);dates.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout incurredCol=new LinearLayout(h);incurredCol.setOrientation(LinearLayout.VERTICAL);LinearLayout dueCol=new LinearLayout(h);dueCol.setOrientation(LinearLayout.VERTICAL);
        TextView incurred=h.dateField(incurredCol,"Incurred date");TextView due=h.dateField(dueCol,"Due date");
        dates.addView(incurredCol,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams dueLp=new LinearLayout.LayoutParams(0,-2,1);dueLp.leftMargin=h.dp(10);dates.addView(dueCol,dueLp);LinearLayout.LayoutParams datesLp=new LinearLayout.LayoutParams(-1,-2);datesLp.topMargin=h.dp(8);form.addView(dates,datesLp);
        TextView incurredMeaning=h.label("When the work was done or goods received (invoice date).",12,FinanceHubState.MUTED,false);LinearLayout.LayoutParams incurredMeaningLp=new LinearLayout.LayoutParams(-1,-2);incurredMeaningLp.topMargin=h.dp(3);form.addView(incurredMeaning,incurredMeaningLp);
        TextView dueMeaning=h.label("Payment is owed by this date.",12,FinanceHubState.MUTED,false);LinearLayout.LayoutParams dueMeaningLp=new LinearLayout.LayoutParams(-1,-2);dueMeaningLp.topMargin=h.dp(2);form.addView(dueMeaning,dueMeaningLp);
        if(editing!=null){setDate(h,incurred,editing.incurredDate);setDate(h,due,editing.dueDate);}
        TextView dateError=h.label("",12,0xffb3402a,true);dateError.setVisibility(View.GONE);form.addView(dateError);

        LinearLayout allocationBox=new LinearLayout(h);allocationBox.setOrientation(LinearLayout.VERTICAL);
        List<String> allocationKinds=new ArrayList<>(),allocationLabels=new ArrayList<>();allocationKinds.add("NONE");allocationLabels.add("None");allocationKinds.add("FARM_WIDE");allocationLabels.add("Farm-wide");allocationKinds.add("BLOCK");allocationLabels.add("One block");for(QualityBatchEntity lot:lots){if(lot.getBatchNumber()==null||lot.getBatchNumber().trim().isEmpty())continue;allocationKinds.add("LOT:"+lot.getBatchNumber());allocationLabels.add("Lot "+shortLot(lot.getBatchNumber()));}allocationKinds.add("SPLIT");allocationLabels.add("Split");
        Spinner allocation=new Spinner(h);h.styleManualAccountPicker(allocation,allocationLabels);h.field(allocationBox,"Allocation",allocation);
        LinearLayout allocationRefField=new LinearLayout(h);allocationRefField.setOrientation(LinearLayout.VERTICAL);EditText allocationRef=h.input(allocationRefField,"Block / split target reference","",false);allocationBox.addView(allocationRefField);
        LinearLayout splitAmountField=new LinearLayout(h);splitAmountField.setOrientation(LinearLayout.VERTICAL);EditText splitAmount=h.input(splitAmountField,"Allocated parts total · FCFA","",true);splitAmount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);allocationBox.addView(splitAmountField);
        TextView allocationHint=h.label("",13,FinanceHubState.GREEN,false);addHint(h,allocationBox,allocationHint);
        LinearLayout.LayoutParams allocLp=new LinearLayout.LayoutParams(-1,-2);allocLp.topMargin=h.dp(4);form.addView(allocationBox,allocLp);
        if(editing!=null){String saved=editing.allocationKind;int selection=allocationKinds.indexOf(saved);if("LOT".equals(saved))selection=allocationKinds.indexOf("LOT:"+editing.allocationLotRef);if(selection<0)selection=0;allocation.setSelection(selection);allocationRef.setText("BLOCK".equals(saved)?editing.allocationBlockId:editing.allocationProgramme);}else allocation.setSelection(0);

        EditText description=h.input(form,"Description","",false);if(editing!=null)description.setText(editing.description);
        h.evidenceField(form,"Receipt");
        TextView evidencePill=findTaggedText(form,"attachment_optional");
        TextView receiptHint=h.label("",13,FinanceHubState.GREEN,false);addHint(h,form,receiptHint);
        LinearLayout noReceiptCard=new LinearLayout(h);noReceiptCard.setTag("preserve_dialog_surface");noReceiptCard.setOrientation(LinearLayout.VERTICAL);noReceiptCard.setPadding(h.dp(8),h.dp(6),h.dp(8),h.dp(6));GradientDrawable noReceiptBg=h.bg(0xfff6f1e7,18);noReceiptBg.setStroke(h.dp(1),0xffd9c7a7);noReceiptCard.setBackground(noReceiptBg);
        FinanceUi.FinanceCheckRow noReceiptRow=h.checkRow("No receipt — tick to declare","Only below 25,000 FCFA, and it goes on the register");CheckBox noReceipt=noReceiptRow.control;noReceiptCard.addView(noReceiptRow.view);LinearLayout.LayoutParams noReceiptLp=new LinearLayout.LayoutParams(-1,-2);noReceiptLp.topMargin=h.dp(8);form.addView(noReceiptCard,noReceiptLp);if(editing!=null)noReceipt.setChecked(editing.noReceiptDeclared);
        TextView noReceiptExplanation=noReceiptRow.view.getChildCount()>1&&noReceiptRow.view.getChildAt(1) instanceof LinearLayout&&((LinearLayout)noReceiptRow.view.getChildAt(1)).getChildCount()>1?(TextView)((LinearLayout)noReceiptRow.view.getChildAt(1)).getChildAt(1):null;

        LinearLayout paidCard=new LinearLayout(h);paidCard.setOrientation(LinearLayout.VERTICAL);
        FinanceUi.FinanceToggleRow paidRow=h.toggleRow("Already paid?","Leave off if the work is done but not yet paid — payment is recorded after approval.");androidx.appcompat.widget.SwitchCompat alreadyPaid=paidRow.control;TextView paidNote=paidRow.explanation;paidCard.addView(paidRow.view);
        LinearLayout paymentDetails=new LinearLayout(h);paymentDetails.setOrientation(LinearLayout.VERTICAL);paymentDetails.setVisibility(View.GONE);Spinner paymentMethod=new Spinner(h);List<String> paymentMethods=Arrays.asList("Bank transfer","Mobile money","Cash");h.styleContrastAccountPicker(paymentMethod,paymentMethods);h.field(paymentDetails,"Payment method",paymentMethod);EditText paymentReference=h.input(paymentDetails,"Payment reference","",false);paymentReference.setBackground(h.contrastInputSurface());TextView paymentDate=h.dateField(paymentDetails,"Value date");paymentDate.setBackground(h.contrastInputSurface());paidCard.addView(paymentDetails);
        LinearLayout.LayoutParams paidLp=new LinearLayout.LayoutParams(-1,-2);paidLp.topMargin=h.dp(10);form.addView(paidCard,paidLp);
        if(editing!=null&&editing.payOnApproval){alreadyPaid.setChecked(true);paymentReference.setText(editing.paymentReference);try{paymentMethod.setSelection(editing.paymentMethod.equals("CASH")?2:editing.paymentMethod.equals("MOBILE_MONEY")?1:0);}catch(Exception ignored){}setDate(h,paymentDate,editing.paymentValueDate);}

        LinearLayout route=new LinearLayout(h);route.setTag("preserve_dialog_surface");route.setOrientation(LinearLayout.VERTICAL);route.setPadding(h.dp(14),h.dp(12),h.dp(14),h.dp(12));GradientDrawable routeBg=h.bg(0xfffbf8f1,18);routeBg.setStroke(h.dp(1),0xffe9e1cf);route.setBackground(routeBg);route.addView(h.label("Save draft keeps this private and editable. Submit expense sends it to a chief for approval.",13,FinanceHubState.MUTED,false));TextView routeTitle=h.label("ON SUBMIT",12,FinanceHubState.MUTED,true);LinearLayout.LayoutParams routeTitleLp=new LinearLayout.LayoutParams(-1,-2);routeTitleLp.topMargin=h.dp(7);route.addView(routeTitle,routeTitleLp);TextView routeText=h.label("",14,FinanceHubState.INK,true);LinearLayout.LayoutParams routeTextLp=new LinearLayout.LayoutParams(-1,-2);routeTextLp.topMargin=h.dp(4);route.addView(routeText,routeTextLp);TextView routeDetail=h.label("",13,FinanceHubState.MUTED,false);LinearLayout.LayoutParams routeDetailLp=new LinearLayout.LayoutParams(-1,-2);routeDetailLp.topMargin=h.dp(3);route.addView(routeDetail,routeDetailLp);LinearLayout.LayoutParams routeLp=new LinearLayout.LayoutParams(-1,-2);routeLp.topMargin=h.dp(10);form.addView(route,routeLp);

        final FinanceUi.FinanceFormDialog[] shown={null};
        Runnable update=()->{
            int ci=Math.max(0,Math.min(category.getSelectedItemPosition(),categories.size()-1));ExpensePolicy.Category selected=categories.get(ci);long value=h.parseAmount(amount.getText().toString());
            capitalBox.setVisibility(value>=policy.capital?View.VISIBLE:View.GONE);
            String accountName="TRANSPORT_TO_BUYER".equals(selected.key)?"Transports":selected.name;
            categoryHint.setText(h.chief()?"Posts to "+selected.account+" "+accountName+(selected.lot?" · can be allocated to a lot.":"."):"The category picks the account it posts to."+(selected.lot?" · can be allocated to a lot.":""));
            int payeePosition=Math.max(0,payeePicker.getSelectedItemPosition());boolean oneOffSelected=payeePosition==1;boolean supplierSelected=payeePosition>=2;
            String name=oneOffSelected?oneOffPayee[0].trim():supplierSelected?payeeNames.get(payeePosition):"";
            payeeHint.setText(supplierSelected?(value>policy.supplier?"✓ Supplier record — required above "+FinanceDisplay.money(policy.supplier)+" FCFA.":"Supplier record selected."):oneOffSelected?(value>policy.supplier?"A supplier record is required above "+FinanceDisplay.money(policy.supplier)+" FCFA.":oneOffPayee[0].isEmpty()?"A typed payee is allowed up to "+FinanceDisplay.money(policy.supplier)+" FCFA.":"One-off payee: "+oneOffPayee[0]):"Choose a supplier record or one-off payee.");payeeHint.setTextColor(value>policy.supplier&&!supplierSelected?0xffb3402a:FinanceHubState.GREEN);
            allocationBox.setVisibility(selected.lot?View.VISIBLE:View.GONE);int ai=Math.max(0,Math.min(allocation.getSelectedItemPosition(),allocationKinds.size()-1));String kind=allocationKinds.get(ai);
            allocationRefField.setVisibility(selected.lot&&("BLOCK".equals(kind)||"SPLIT".equals(kind))?View.VISIBLE:View.GONE);splitAmountField.setVisibility(selected.lot&&"SPLIT".equals(kind)?View.VISIBLE:View.GONE);
            String allocationMessage=kind.startsWith("LOT:")?"Direct cost — lands in this lot’s margin (Page 13, Screen 9B).":"SPLIT".equals(kind)&&h.parseAmount(splitAmount.getText().toString())!=value?"Split parts are "+FinanceDisplay.money(Math.abs(value-h.parseAmount(splitAmount.getText().toString())))+" FCFA "+(h.parseAmount(splitAmount.getText().toString())<value?"short.":"over."):"";allocationHint.setText(allocationMessage);allocationHint.setVisibility(allocationMessage.isEmpty()?View.GONE:View.VISIBLE);
            String periodError="";try{LocalDate in=LocalDate.parse(String.valueOf(incurred.getTag())),out=LocalDate.parse(String.valueOf(due.getTag()));if(out.isBefore(in))periodError="Due date cannot be before incurred date.";}catch(Exception ignored){}
            dateError.setText(periodError);dateError.setVisibility(periodError.isEmpty()?View.GONE:View.VISIBLE);
            boolean attached=h.pendingEvidence!=null||(editing!=null&&editing.attachmentRefsJson!=null&&!"[]".equals(editing.attachmentRefsJson));
            if(attached&&noReceipt.isChecked())noReceipt.setChecked(false);
            boolean templateEvidence=editing!=null&&editing.recurringTemplateId.length()>0&&editing.autoApprovalRuleVersion.contains("|e=1");boolean evidenceRequired=selected.evidence||templateEvidence;
            if(evidencePill!=null){evidencePill.setText(evidenceRequired||value>policy.receipt?"REQUIRED":"OPTIONAL");evidencePill.setTextColor(evidenceRequired||value>policy.receipt?0xffb3402a:FinanceHubState.MUTED);}
            receiptHint.setText(attached?"✓ Receipt attached.":evidenceRequired?"Receipt required for this category or template at any amount.":value>policy.receipt?"Receipt required above "+FinanceDisplay.money(policy.receipt)+" FCFA.":"At or below "+FinanceDisplay.money(policy.receipt)+" FCFA, attach a receipt or tick No receipt.");receiptHint.setTextColor((evidenceRequired||value>policy.receipt)&&!attached?0xffb3402a:FinanceHubState.GREEN);
            boolean canDeclareNoReceipt=value<=policy.receipt&&!evidenceRequired&&!attached;noReceipt.setEnabled(canDeclareNoReceipt);noReceiptRow.view.setEnabled(canDeclareNoReceipt);noReceiptCard.setVisibility(canDeclareNoReceipt?View.VISIBLE:View.GONE);
            if(noReceiptExplanation!=null)noReceiptExplanation.setText(evidenceRequired?"Receipt required for this category or template at any amount.":value>policy.receipt?"Receipt required above "+FinanceDisplay.money(policy.receipt)+" FCFA.":"At or below "+FinanceDisplay.money(policy.receipt)+" FCFA, and it goes on the register.");
            boolean correction=editing!=null&&editing.correctionOfId!=null&&!editing.correctionOfId.isEmpty();ExpenseApprovalRoute.Route approvalRoute=ExpenseApprovalRoute.classify(value,!attached&&noReceipt.isChecked(),attached,false,selected.key,false,new com.google.gson.JsonArray(),selected.autoApproval,policy,correction);
            String routeName=approvalRoute.kind==ExpenseApprovalRoute.Kind.DUAL?"Waiting approval — dual approval":approvalRoute.kind==ExpenseApprovalRoute.Kind.SINGLE?"Waiting approval — single approval":approvalRoute.kind==ExpenseApprovalRoute.Kind.AUTO||approvalRoute.kind==ExpenseApprovalRoute.Kind.RECEIPT_PENDING?"Auto-approval eligible — chief review":"Waiting approval — single approval";
            String routeDesc=attached&&(approvalRoute.kind==ExpenseApprovalRoute.Kind.AUTO||approvalRoute.kind==ExpenseApprovalRoute.Kind.RECEIPT_PENDING)?"Receipt attached — verification pending. A chief reviews this expense before approval.":approvalRoute.copy;
            routeText.setText(routeName);routeDetail.setText(routeDesc);
        };
        route.setId(R.id.expense_route_refresh);route.setTag(R.id.expense_route_refresh,update);
        category.setOnItemSelectedListener(listener(update));payeePicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){boolean first=true;public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){update.run();if(first){first=false;return;}if(pos==1){showOneOffPayeeDialog(h,oneOffPayee[0],name->{oneOffPayee[0]=name;update.run();if(shown[0]!=null)shown[0].refreshActions();},()->payeePicker.setSelection(0));}if(shown[0]!=null)shown[0].refreshActions();}});allocation.setOnItemSelectedListener(listener(update));
        TextWatcher watcher=new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){update.run();if(shown[0]!=null)shown[0].refreshActions();}public void afterTextChanged(android.text.Editable e){}};
        amount.addTextChangedListener(watcher);allocationRef.addTextChangedListener(watcher);splitAmount.addTextChangedListener(watcher);description.addTextChangedListener(watcher);noReceipt.setOnCheckedChangeListener((b,c)->{update.run();if(shown[0]!=null)shown[0].refreshActions();});capitalChoice.setOnCheckedChangeListener((g,id)->{if(shown[0]!=null)shown[0].refreshActions();});
        alreadyPaid.setOnCheckedChangeListener((button,checked)->{paymentDetails.setVisibility(checked?View.VISIBLE:View.GONE);paidNote.setText(checked?"Payment posts with approval, using these details.":"No — payment is recorded after approval (Screen 4).");if(shown[0]!=null)shown[0].refreshActions();});paymentDetails.setVisibility(alreadyPaid.isChecked()?View.VISIBLE:View.GONE);
        shown[0]=h.showFormWithDraft(!existingExpense?"Record expense":"Edit expense",form,"Submit expense",
            ()->save(h,editing,categories,category,suppliers,payeePicker,oneOffPayee,amount,editReason,incurred,due,allocation,allocationKinds,allocationRef,splitAmount,description,noReceipt,alreadyPaid,paymentMethod,paymentMethods,paymentReference,paymentDate,capitalChoice,assetChoice,false),
            ()->save(h,editing,categories,category,suppliers,payeePicker,oneOffPayee,amount,editReason,incurred,due,allocation,allocationKinds,allocationRef,splitAmount,description,noReceipt,alreadyPaid,paymentMethod,paymentMethods,paymentReference,paymentDate,capitalChoice,assetChoice,true),
            ()->{long value=h.parseAmount(amount.getText().toString());if(value<=0)return false;boolean attached=h.pendingEvidence!=null||(editing!=null&&editing.attachmentRefsJson!=null&&!("[]").equals(editing.attachmentRefsJson));int payeePosition=payeePicker.getSelectedItemPosition();boolean supplier=payeePosition>=2;String name=supplier?payeeNames.get(payeePosition):payeePosition==1?oneOffPayee[0].trim():"";if(value>policy.supplier&&!supplier)return false;if(name.isEmpty())return false;if((value>policy.receipt||categories.get(Math.max(0,Math.min(category.getSelectedItemPosition(),categories.size()-1))).evidence)&&!attached)return false;if(value<=policy.receipt&&!categories.get(Math.max(0,Math.min(category.getSelectedItemPosition(),categories.size()-1))).evidence&&!attached&&!noReceipt.isChecked())return false;if(value>=policy.capital&&capitalChoice.getCheckedRadioButtonId()==-1)return false;if(alreadyPaid.isChecked()&&paymentReference.getText().toString().trim().isEmpty())return false;try{if(LocalDate.parse(String.valueOf(due.getTag())).isBefore(LocalDate.parse(String.valueOf(incurred.getTag()))))return false;}catch(Exception ex){return false;}return !"SPLIT".equals(allocationKinds.get(Math.max(0,Math.min(allocation.getSelectedItemPosition(),allocationKinds.size()-1))))||h.parseAmount(splitAmount.getText().toString())==value;});
        update.run();shown[0].refreshActions();
    }

    private static String recurringGuideHelper(ExpenseRecordEntity e){
        long guide=e.amountTtc;String marker=e.autoApprovalRuleVersion==null?"":e.autoApprovalRuleVersion;
        for(String part:marker.split("\\|"))if(part.startsWith("rg="))try{guide=Long.parseLong(part.substring(3));}catch(Exception ignored){}
        String note="";for(String part:marker.split("\\|"))if(part.startsWith("rn="))try{note=new String(android.util.Base64.decode(part.substring(3),android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP),java.nio.charset.StandardCharsets.UTF_8);}catch(Exception ignored){}
        return "Guide: "+FinanceDisplay.money(guide)+" FCFA"+(note.isEmpty()?"":" · "+note)+" — confirm the actual amount";
    }
    private static TextView findTaggedText(View view,String tag){if(view==null)return null;if(tag.equals(view.getTag())&&view instanceof TextView)return (TextView)view;if(view instanceof android.view.ViewGroup)for(int i=0;i<((android.view.ViewGroup)view).getChildCount();i++){TextView found=findTaggedText(((android.view.ViewGroup)view).getChildAt(i),tag);if(found!=null)return found;}return null;}

    private static void showOneOffPayeeDialog(FinanceHubActivity h,String initial,java.util.function.Consumer<String> onUse,Runnable onCancel){
        LinearLayout panel=new LinearLayout(h);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(h.dp(20),h.dp(18),h.dp(20),h.dp(18));GradientDrawable surface=h.bg(Color.WHITE,24);surface.setStroke(h.dp(1),0xffe8dcc6);panel.setBackground(surface);
        panel.addView(h.label("One-off payee",18,FinanceHubState.INK,true));
        EditText nameInput=new EditText(h);nameInput.setSingleLine(true);nameInput.setText(initial);nameInput.setHint("Payee name");nameInput.setTextColor(FinanceHubState.INK);nameInput.setHintTextColor(FinanceHubState.MUTED);nameInput.setTextSize(16);nameInput.setPadding(h.dp(16),h.dp(12),h.dp(16),h.dp(12));nameInput.setBackground(h.inputSurface());LinearLayout.LayoutParams inputLp=new LinearLayout.LayoutParams(-1,h.dp(54));inputLp.topMargin=h.dp(12);panel.addView(nameInput,inputLp);
        LinearLayout actions=new LinearLayout(h);actions.setOrientation(LinearLayout.HORIZONTAL);LinearLayout.LayoutParams actionsLp=new LinearLayout.LayoutParams(-1,-2);actionsLp.topMargin=h.dp(16);panel.addView(actions,actionsLp);
        TextView cancel=h.label("Cancel",15,FinanceHubState.INK,true);cancel.setGravity(Gravity.CENTER);cancel.setBackground(h.bg(0xfff3ead8,24));LinearLayout.LayoutParams cancelLp=new LinearLayout.LayoutParams(0,h.dp(48),1);cancelLp.rightMargin=h.dp(8);actions.addView(cancel,cancelLp);
        TextView use=h.label("Use payee",15,Color.WHITE,true);use.setGravity(Gravity.CENTER);use.setBackground(h.bg(FinanceHubState.GREEN,24));actions.addView(use,new LinearLayout.LayoutParams(0,h.dp(48),1));
        androidx.appcompat.app.AlertDialog dialog=new com.google.android.material.dialog.MaterialAlertDialogBuilder(h).setView(panel).create();cancel.setOnClickListener(v->{dialog.dismiss();onCancel.run();});use.setOnClickListener(v->{String name=nameInput.getText().toString().trim();dialog.dismiss();onUse.accept(name);});dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));int width=Math.min(h.getResources().getDisplayMetrics().widthPixels-h.dp(32),h.dp(560));dialog.getWindow().setLayout(width,-2);}nameInput.requestFocus();
    }

    private static android.widget.AdapterView.OnItemSelectedListener listener(Runnable run){return new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){run.run();}};}
    private static TextView tag(FinanceHubActivity h,String text,int bg,int fg){TextView t=h.label(text,12,fg,true);t.setPadding(h.dp(12),h.dp(7),h.dp(12),h.dp(7));t.setBackground(h.bg(bg,24));return t;}
    private static TextView infoCard(FinanceHubActivity h,String text,int bg,int fg){TextView t=h.label(text,14,fg,true);t.setPadding(h.dp(14),h.dp(12),h.dp(14),h.dp(12));t.setBackground(h.bg(bg,18));return t;}
    private static void addField(FinanceHubActivity h,LinearLayout form,String name,View field){h.field(form,name,field);}
    private static void addHint(FinanceHubActivity h,LinearLayout form,TextView hint){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=h.dp(4);lp.bottomMargin=h.dp(4);form.addView(hint,lp);}
    private static String shortLot(String batchNumber){if(batchNumber==null)return "";if(batchNumber.startsWith("LOT-"))return batchNumber;int split=batchNumber.lastIndexOf('-');return "LOT-"+(split>=0?batchNumber.substring(split+1):batchNumber);}

    private static boolean save(FinanceHubActivity h,ExpenseRecordEntity prior,List<ExpensePolicy.Category> categories,Spinner category,List<SupplierEntity> suppliers,Spinner payeePicker,String[] oneOffPayee,EditText amount,EditText editReason,TextView incurred,TextView due,Spinner allocation,List<String> allocationKinds,EditText allocationRef,EditText splitAmount,EditText description,CheckBox noReceipt,androidx.appcompat.widget.SwitchCompat alreadyPaid,Spinner paymentMethod,List<String> paymentMethods,EditText paymentReference,TextView paymentDate,RadioGroup capitalChoice,RadioButton assetChoice,boolean submit){
        long total=h.parseAmount(amount.getText().toString());if(total<=0){Toast.makeText(h,"Enter an amount greater than zero.",Toast.LENGTH_LONG).show();return false;}
        ExpensePolicy.Category selected=categories.get(Math.max(0,category.getSelectedItemPosition()));int payeeIndex=payeePicker.getSelectedItemPosition();boolean supplierSelected=payeeIndex>=2;String payee=supplierSelected?suppliers.get(payeeIndex-2).getName():payeeIndex==1?oneOffPayee[0].trim():"";
        boolean attached=h.pendingEvidence!=null||(prior!=null&&prior.attachmentRefsJson!=null&&!"[]".equals(prior.attachmentRefsJson));
        try{LocalDate incurredDay=LocalDate.parse(String.valueOf(incurred.getTag()));if(incurredDay.isAfter(LocalDate.now())){Toast.makeText(h,"An expense is a cost already incurred. Money paid before the work is an advance — record it as an advance, not an expense.",Toast.LENGTH_LONG).show();return false;}}catch(Exception ex){Toast.makeText(h,"Choose a valid incurred date.",Toast.LENGTH_LONG).show();return false;}
        ExpensePolicy.Settings policy=ExpensePolicy.settings(h,h.farm);
        boolean templateEvidence=prior!=null&&!prior.recurringTemplateId.isEmpty()&&prior.autoApprovalRuleVersion.contains("|e=1");if(submit){String error=ExpensePolicy.submitError(total,attached,!attached&&noReceipt.isChecked(),selected.key,Boolean.toString(supplierSelected),description.getText().toString(),policy);if(error.isEmpty()&&(selected.evidence||templateEvidence)&&!attached)error="Attach the required evidence for this category or recurring template.";if(!error.isEmpty()){Toast.makeText(h,error,Toast.LENGTH_LONG).show();return false;}if(payee.isEmpty()){Toast.makeText(h,"Choose a supplier or enter a payee.",Toast.LENGTH_LONG).show();return false;}try{if(LocalDate.parse(String.valueOf(due.getTag())).isBefore(LocalDate.parse(String.valueOf(incurred.getTag())))){Toast.makeText(h,"Due date cannot be before incurred date.",Toast.LENGTH_LONG).show();return false;}}catch(Exception ex){Toast.makeText(h,"Choose valid incurred and due dates.",Toast.LENGTH_LONG).show();return false;}if("SPLIT".equals(allocationKinds.get(Math.max(0,Math.min(allocation.getSelectedItemPosition(),allocationKinds.size()-1))))&&h.parseAmount(splitAmount.getText().toString())!=total){Toast.makeText(h,"Split parts must add up to the expense total.",Toast.LENGTH_LONG).show();return false;}}
        if(submit&&alreadyPaid.isChecked()&&paymentReference.getText().toString().trim().isEmpty()){Toast.makeText(h,"Enter the payment reference.",Toast.LENGTH_LONG).show();return false;}
        ExpenseRecordEntity e=prior==null?new ExpenseRecordEntity():prior;ExpenseRecordEntity before=prior==null?null:new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(prior),ExpenseRecordEntity.class);if(e.id.isEmpty())e.id=UUID.randomUUID().toString();e.farmId=h.farm;e.categoryKey=selected.key;e.accountCode=selected.account;e.supplierId=supplierSelected?String.valueOf(suppliers.get(payeeIndex-2).getId()):payeeIndex==1?"":"";e.payeeName=payee;e.amountHt=total;e.vatAmount=0;e.amountTtc=total;e.capitalTreatment=total>=policy.capital&&capitalChoice.getCheckedRadioButtonId()==assetChoice.getId()?"ASSET":"EXPENSE";e.incurredDate=String.valueOf(incurred.getTag());e.dueDate=String.valueOf(due.getTag());e.description=description.getText().toString().trim();e.noReceiptDeclared=!attached&&noReceipt.isChecked();e.payOnApproval=alreadyPaid.isChecked();e.paymentMethod=paymentMethods.get(paymentMethod.getSelectedItemPosition()).toUpperCase(Locale.ROOT).replace(' ','_');e.paymentReference=paymentReference.getText().toString().trim();e.paymentValueDate=String.valueOf(paymentDate.getTag());
        int ai=Math.max(0,Math.min(allocation.getSelectedItemPosition(),allocationKinds.size()-1));String kind=allocationKinds.get(ai);if(prior!=null&&!selected.lot)kind=prior.allocationKind;else if(prior==null&&!selected.lot)kind="NONE";e.allocationKind="FARM_WIDE".equals(kind)?"FARM_WIDE":kind.startsWith("LOT:")?"LOT":kind;e.allocationLotRef=kind.startsWith("LOT:")?kind.substring(4):"";e.allocationBlockId="BLOCK".equals(kind)?allocationRef.getText().toString().trim():"";
        if("SPLIT".equals(kind)){com.google.gson.JsonArray split=new com.google.gson.JsonArray();com.google.gson.JsonObject line=new com.google.gson.JsonObject();line.addProperty("targetRef",allocationRef.getText().toString().trim());line.addProperty("amount",h.parseAmount(splitAmount.getText().toString()));split.add(line);e.allocationSplitsJson=split.toString();}
        if(prior!=null&&"RETURNED".equals(prior.state)&&before.amountTtc!=total&&editReason!=null&&editReason.getText().toString().trim().isEmpty()){Toast.makeText(h,"Explain why the returned expense amount changed.",Toast.LENGTH_LONG).show();return false;}
        if(h.pendingEvidence!=null){com.google.gson.JsonArray refs=ExpenseHistory.parse(e.attachmentRefsJson);for(com.google.gson.JsonElement oldRef:refs)if(oldRef.isJsonObject()&&!oldRef.getAsJsonObject().has("supersededAt"))oldRef.getAsJsonObject().addProperty("supersededAt",System.currentTimeMillis());com.google.gson.JsonObject ref=new com.google.gson.JsonObject();ref.addProperty("localPath",h.pendingEvidence.getAbsolutePath());ref.addProperty("name",h.pendingEvidenceName);ref.addProperty("storageId",UUID.randomUUID().toString());refs.add(ref);e.attachmentRefsJson=refs.toString();e.noReceiptDeclared=false;}
        SessionManager session=new SessionManager(h);long at=System.currentTimeMillis();boolean isNew=prior==null||prior.createdAt==0;if(isNew){e.recorderUid=session.getUserUid();e.recorderCapacity=h.capacity;e.createdAt=at;if(e.correctionOfId.isEmpty()&&e.reversalOfId.isEmpty())e.historyJson="[]";ExpenseHistory.append(e,session.getUserUid(),h.capacity,"RECORDED","Expense recorded", "",null,at);if(!e.correctionOfId.isEmpty())ExpenseHistory.append(e,session.getUserUid(),h.capacity,"CORRECTED_COPY","Corrected copy of "+e.correctionOfId,"",java.util.Collections.singletonMap("original expense",e.correctionOfId),at);if(!e.reversalOfId.isEmpty())ExpenseHistory.append(e,session.getUserUid(),h.capacity,"CORRECTED_COPY","Replacement for reversed expense "+e.reversalOfId,"",java.util.Collections.singletonMap("original expense",e.reversalOfId),at);}else{
            java.util.Map<String,String> changes=new java.util.LinkedHashMap<>();recordChange(changes,"amount",before.amountTtc,total);recordChange(changes,"category",before.categoryKey,e.categoryKey);recordChange(changes,"payee",before.payeeName,e.payeeName);recordChange(changes,"incurred date",before.incurredDate,e.incurredDate);recordChange(changes,"due date",before.dueDate,e.dueDate);recordChange(changes,"allocation",before.allocationLotRef,e.allocationLotRef);recordChange(changes,"description",before.description,e.description);if(!java.util.Objects.equals(before.attachmentRefsJson,e.attachmentRefsJson))changes.put("receipt","receipt replaced");
            if(!changes.isEmpty())ExpenseHistory.append(e,session.getUserUid(),h.capacity,"EDITED","Expense corrected",editReason==null?"":editReason.getText().toString().trim(),changes,at);
        }e.updatedAt=at;if(!isNew&&"RETURNED".equals(prior.state))e.state="RETURNED";else if(isNew)e.state="DRAFT";
        new Thread(()->{AppDatabase db=AppDatabase.getInstance(h);db.expenseRecordDao().save(e);db.syncDao().insert(new SyncEntity("expense_record",e.id,String.valueOf(h.farm),isNew?SyncEntity.SyncAction.CREATE:SyncEntity.SyncAction.UPDATE));if(isNew){String originalId=!e.reversalOfId.isEmpty()?e.reversalOfId:e.correctionOfId;if(!originalId.isEmpty())linkCorrection(h,db,originalId,e);}SyncManager.getInstance(h).triggerAutoSync();if(submit)ExpenseLifecycle.submit(h,h.farm,e,true,message->h.runOnUiThread(()->{Toast.makeText(h,message,Toast.LENGTH_LONG).show();ExpensesScreen.refresh(h);}));else h.runOnUiThread(()->{Toast.makeText(h,"Draft saved — find it under Drafts to edit, submit or discard.",Toast.LENGTH_SHORT).show();ExpensesScreen.refresh(h);});}).start();return true;
    }
    private static void recordChange(java.util.Map<String,String> changes,String field,Object before,Object after){String a=String.valueOf(before==null?"":before),b=String.valueOf(after==null?"":after);if(!a.equals(b))changes.put(field,a+" → "+b);}
    private static void linkCorrection(FinanceHubActivity h,AppDatabase db,String originalId,ExpenseRecordEntity replacement){try{ExpenseRecordEntity original=db.expenseRecordDao().get(h.farm,originalId);if(original==null)return;original.reversedById=replacement.id;long at=System.currentTimeMillis();ExpenseHistory.append(original,new SessionManager(h).getUserUid(),h.capacity,"CORRECTED_BY","Corrected by "+replacement.id,"",java.util.Collections.singletonMap("replacement",replacement.id),at);original.updatedAt=at;db.expenseRecordDao().save(original);db.syncDao().insert(new SyncEntity("expense_record",original.id,String.valueOf(h.farm),SyncEntity.SyncAction.UPDATE));}catch(Exception error){android.util.Log.w("ExpenseRecord","Could not link corrected expense",error);}}
    private static void setDate(FinanceHubActivity h,TextView view,String value){try{LocalDate d=LocalDate.parse(value);view.setTag(value);view.setText(h.displayDate(d));}catch(Exception ignored){}}
}
