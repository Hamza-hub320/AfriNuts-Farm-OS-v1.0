package com.afrinuts.farmos.ui.finance;

import android.app.AlertDialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.InputType;
import android.text.TextPaint;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Spinner;
import android.widget.Toast;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper;
import com.afrinuts.farmos.data.sync.FirestoreSyncManager;
import com.afrinuts.farmos.utils.SessionManager;
import com.afrinuts.farmos.utils.FinanceDisplay;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Chief-only Screen 6: expense categories and the policy applied to future submissions. */
final class ExpenseCategoriesScreen {
    private static final int SAND = 0xfff4efe4;
    private static final int BORDER = 0xffeee4d3;
    private static final int GREEN = 0xff0d7542;
    private ExpenseCategoriesScreen() {}

    static void render(FinanceHubActivity h) {
        if (!h.chief()) {
            h.expenseCategoriesOpen = false;
            h.render();
            Toast.makeText(h, "Categories and thresholds are chief only.", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout root = h.content;
        root.removeAllViews();
        TextView breadcrumb = h.label("‹  Expenses", 15, GREEN, true);
        breadcrumb.setPadding(0, h.dp(2), 0, h.dp(5));
        root.addView(breadcrumb);
        breadcrumb.setOnClickListener(v -> { h.expenseCategoriesOpen = false; h.render(); });
        LinearLayout heading = new LinearLayout(h);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = h.label("Categories & thresholds", 19, FinanceHubState.INK, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1);
        titleLp.topMargin = h.dp(18);
        heading.addView(title, titleLp);
        LinearLayout.LayoutParams chiefLp = new LinearLayout.LayoutParams(-2, -2);
        chiefLp.topMargin = h.dp(18);
        heading.addView(h.label("Chief only", 13, FinanceHubState.MUTED, true), chiefLp);
        root.addView(heading);

        LinearLayout intro = cardText(h, "!", "Chief only. Categories decide which account an expense posts to — recorders pick plain words and never see this screen.", 15, 0xff765500, 0xfffff6df);
        LinearLayout.LayoutParams introLp = new LinearLayout.LayoutParams(-1, -2);
        introLp.topMargin = h.dp(14);
        root.addView(intro, introLp);

        TextView catHeader = h.label("CATEGORIES · PLAIN WORD → ACCOUNT", 13, FinanceHubState.MUTED, true);
        LinearLayout.LayoutParams catHeaderLp = new LinearLayout.LayoutParams(-1, -2);
        catHeaderLp.topMargin = h.dp(18);
        root.addView(catHeader, catHeaderLp);
        TextView addCategory = h.label("＋ Add category", 16, GREEN, true);
        addCategory.setGravity(Gravity.CENTER);
        addCategory.setMinHeight(h.dp(52));
        addCategory.setBackground(outline(h, SAND, GREEN, 18));
        LinearLayout.LayoutParams addCategoryLp = new LinearLayout.LayoutParams(-1, h.dp(52));
        addCategoryLp.topMargin = h.dp(10);
        root.addView(addCategory, addCategoryLp);
        addCategory.setOnClickListener(v -> openCategoryAdd(h));
        LinearLayout categoryRows = new LinearLayout(h);
        categoryRows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rowsLp = new LinearLayout.LayoutParams(-1, -2);
        rowsLp.topMargin = h.dp(12);
        root.addView(categoryRows, rowsLp);

        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(h);
            ExpensePolicy.seed(db, h.farm);
            List<ExpenseCategoryEntity> categories = db.expenseCategoryDao().forFarm(h.farm);
            List<ExpenseRecordEntity> expenses = db.expenseRecordDao().byFarm(h.farm);
            for (ExpenseCategoryEntity category : categories) {
                boolean used = category.hasPostedExpenses;
                for (ExpenseRecordEntity expense : expenses) {
                    if (category.key.equals(expense.categoryKey) && !"DRAFT".equals(expense.state)) { used = true; break; }
                }
                category.hasPostedExpenses = used;
            }
            h.runOnUiThread(() -> {
                if (h.isFinishing() || !h.expenseCategoriesOpen) return;
                categoryRows.removeAllViews();
                for (ExpenseCategoryEntity category : categories) addCategoryRow(h, categoryRows, category);
                if (categories.isEmpty()) categoryRows.addView(h.label("No categories are configured yet.", 14, FinanceHubState.MUTED, false));
            });
        }, "expense-category-screen-load").start();

        TextView help = h.label("Tap a category to edit its mapping or deactivate it. Posted expenses keep their saved account and remain readable.", 13, FinanceHubState.MUTED, false);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(-1, -2);
        helpLp.topMargin = h.dp(10);
        root.addView(help, helpLp);

        LinearLayout thresholds = new LinearLayout(h);
        thresholds.setOrientation(LinearLayout.VERTICAL);
        thresholds.setPadding(h.dp(16), h.dp(15), h.dp(16), h.dp(15));
        thresholds.setBackground(surface(h, Color.WHITE, BORDER, 24));
        LinearLayout.LayoutParams thresholdLp = new LinearLayout.LayoutParams(-1, -2);
        thresholdLp.topMargin = h.dp(18);
        root.addView(thresholds, thresholdLp);
        LinearLayout th = new LinearLayout(h);
        th.setGravity(Gravity.CENTER_VERTICAL);
        thresholds.addView(th);
        th.addView(h.label("Thresholds", 18, FinanceHubState.INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        th.addView(h.label("Audit-trailed", 13, FinanceHubState.MUTED, true));
        addThreshold(h, thresholds, "Receipt mandatory above", "receipt", 25_000, "FCFA");
        addThreshold(h, thresholds, "Supplier record above", "supplier", 100_000, "FCFA");
        addThreshold(h, thresholds, "Auto-approve (with receipt)", "auto", 50_000, "≤");
        addThreshold(h, thresholds, "Single chief approval", "single", 500_000, "≤");
        addThreshold(h, thresholds, "Dual chief approval", "dual", 500_000, "above");
        addThreshold(h, thresholds, "Capitalisation — asset, not expense", "capital", 500_000, "FCFA");
        thresholdRow(h, thresholds, "Petty cash", "None until NDC operating", false, null);

        TextView note = h.label("Every change is logged with who, when, old value and new value. It applies to new submissions only; waiting expenses keep their submitted route. Travel uses destination per-diem for food and lodging and receipts for transport.", 13, FinanceHubState.MUTED, false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(-1, -2);
        noteLp.topMargin = h.dp(12);
        root.addView(note, noteLp);
        root.addView(new View(h), new LinearLayout.LayoutParams(1, h.dp(100)));
        refreshPolicyFromServer(h);
    }

    private static void addCategoryRow(FinanceHubActivity h, LinearLayout root, ExpenseCategoryEntity category) {
        LinearLayout row = new LinearLayout(h);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(h.dp(14), h.dp(16), h.dp(12), h.dp(16));
        row.setBackground(surface(h, Color.WHITE, BORDER, 22));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = h.dp(10);
        root.addView(row, rowLp);
        android.widget.ImageView icon = new android.widget.ImageView(h);
        icon.setImageResource(iconFor(category.key));
        boolean sandy = sandyIcon(category.key);
        icon.setColorFilter(category.active ? (sandy ? 0xff81642d : GREEN) : FinanceHubState.MUTED);
        icon.setBackground(h.bg(category.active ? (sandy ? 0xfff4ead7 : 0xffe2f0e8) : 0xffefebe2, 18));
        icon.setPadding(h.dp(12), h.dp(12), h.dp(12), h.dp(12));
        row.addView(icon, new LinearLayout.LayoutParams(h.dp(48), h.dp(48)));
        LinearLayout copy = new LinearLayout(h);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, -2, 1);
        copyLp.leftMargin = h.dp(12);
        row.addView(copy, copyLp);
        TextView name = h.label(category.name, 16, FinanceHubState.INK, true);
        copy.addView(name);
        String metadataText = category.accountCode + " " + accountLabel(category.accountCode) + flags(category);
        SpannableString metadata = new SpannableString(metadataText);
        metadata.setSpan(new AccountCodePillSpan(h.dp(8), h.dp(3), 0xfff4ead7, 0xff81642d), 0, category.accountCode.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView details = h.label("", 13, FinanceHubState.MUTED, false);
        details.setText(metadata);
        LinearLayout.LayoutParams detailsLp = new LinearLayout.LayoutParams(-1, -2);
        detailsLp.topMargin = h.dp(2);
        copy.addView(details, detailsLp);
        android.widget.FrameLayout arrow = new android.widget.FrameLayout(h);
        arrow.setBackground(h.bg(SAND, 24));
        android.widget.ImageView chevron = new android.widget.ImageView(h);
        chevron.setImageResource(com.afrinuts.farmos.R.drawable.ic_chevron_right);
        chevron.setColorFilter(FinanceHubState.MUTED);
        android.widget.FrameLayout.LayoutParams chevronLp = new android.widget.FrameLayout.LayoutParams(h.dp(16), h.dp(16), Gravity.CENTER);
        arrow.addView(chevron, chevronLp);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(h.dp(36), h.dp(36));
        arrowLp.leftMargin = h.dp(8);
        row.addView(arrow, arrowLp);
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription("Edit category " + category.name);
        row.setOnClickListener(v -> openCategoryEditor(h, category));
        if (!category.active) row.setAlpha(.62f);
    }

    private static void openCategoryEditor(FinanceHubActivity h, ExpenseCategoryEntity category) {
        if (!h.chief()) { Toast.makeText(h, "Category settings are chief only.", Toast.LENGTH_LONG).show(); return; }
        new Thread(() -> {
            List<com.afrinuts.farmos.data.local.entity.AccountEntity> accounts;
            try {
                new com.afrinuts.farmos.utils.AccountingCore(h,h.farm).seedChart();
                accounts = classSixAccounts(AppDatabase.getInstance(h).accountingDao().accounts(h.farm));
            }
            catch (Exception error) { accounts = new ArrayList<>(); }
            List<com.afrinuts.farmos.data.local.entity.AccountEntity> ready = accounts;
            h.runOnUiThread(() -> showCategoryEditor(h, category, ready));
        }, "expense-category-editor-load").start();
    }

    private static void openCategoryAdd(FinanceHubActivity h) {
        if (!h.chief()) { Toast.makeText(h, "Category settings are chief only.", Toast.LENGTH_LONG).show(); return; }
        new Thread(() -> {
            List<com.afrinuts.farmos.data.local.entity.AccountEntity> ready;
            List<ExpenseCategoryEntity> existing;
            try {
                new com.afrinuts.farmos.utils.AccountingCore(h,h.farm).seedChart();
                ready = classSixAccounts(AppDatabase.getInstance(h).accountingDao().accounts(h.farm));
                existing = AppDatabase.getInstance(h).expenseCategoryDao().forFarm(h.farm);
            } catch (Exception error) { ready = new ArrayList<>(); existing = new ArrayList<>(); }
            List<com.afrinuts.farmos.data.local.entity.AccountEntity> accounts = ready;
            List<ExpenseCategoryEntity> categories = existing;
            h.runOnUiThread(() -> showCategoryAdd(h, accounts, categories));
        }, "expense-category-add-load").start();
    }

    private static List<com.afrinuts.farmos.data.local.entity.AccountEntity> classSixAccounts(List<com.afrinuts.farmos.data.local.entity.AccountEntity> accounts) {
        List<com.afrinuts.farmos.data.local.entity.AccountEntity> result = new ArrayList<>();
        for (com.afrinuts.farmos.data.local.entity.AccountEntity account : accounts) {
            if (account.active && account.code != null && account.code.matches("6[0-9]{2,3}")) result.add(account);
        }
        result.sort((a,b) -> a.code.compareTo(b.code));
        return result;
    }

    private static void showCategoryAdd(FinanceHubActivity h, List<com.afrinuts.farmos.data.local.entity.AccountEntity> accounts, List<ExpenseCategoryEntity> existing) {
        LinearLayout form = h.column();
        form.setPadding(h.dp(2),0,h.dp(2),h.dp(6));
        form.setFocusableInTouchMode(true);
        LinearLayout chips=h.row();chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.addView(pill(h,"CHIEF ONLY",0xfff5ebce,0xff795800));
        TextView auditPill=pill(h,"AUDIT-TRAILED",0xffe2f0e8,0xff0e6b3c);
        LinearLayout.LayoutParams chipLp=new LinearLayout.LayoutParams(-2,-2);chipLp.leftMargin=h.dp(8);chips.addView(auditPill,chipLp);
        form.addView(chips);
        addInset(form,h.dp(12));
        form.addView(infoCard(h,"Recorders pick the plain name and never see the account. A new category applies to new submissions only."));

        addInset(form,h.dp(16));
        form.addView(h.label("Plain name",14,FinanceHubState.MUTED,true));
        EditText name=h.accountInput("e.g. Water & electricity","");
        addField(form,h,name,6);
        form.addView(h.label("What recorders pick on Screen 2 — plain words, no account number.",13,GREEN,true));

        addInset(form,h.dp(14));
        form.addView(h.label("Posts to account",14,FinanceHubState.MUTED,true));
        List<String> accountCodes=new ArrayList<>();
        List<String> accountOptions=new ArrayList<>();
        accountCodes.add("");accountOptions.add("Pick the account");
        for(com.afrinuts.farmos.data.local.entity.AccountEntity a:accounts){
            accountCodes.add(a.code);
            String label=a.label==null||a.label.trim().isEmpty()?a.name:a.label;
            accountOptions.add(a.code+" · "+label);
        }
        Spinner account=new Spinner(h);h.styleManualAccountPicker(account,accountOptions);account.setSelection(0);
        addField(form,h,account,6);
        form.addView(h.label("Chief picks from the chart of accounts. Account mapping to be confirmed with the accountant before first close.",13,GREEN,true));

        FinanceUi.FinanceToggleRow allocation=toggle(h,form,"Lot-allocatable","Reveals the Allocation field on Screen 2",false,16);
        FinanceUi.FinanceToggleRow evidence=toggle(h,form,"Evidence required at any amount","Off — receipt mandatory above "+FinanceDisplay.money(ExpensePolicy.settings(h,h.farm).receipt)+" FCFA",false,16);
        evidence.control.setOnCheckedChangeListener((button,checked)->evidence.explanation.setText(checked?"On — attachment required whatever the amount":"Off — receipt mandatory above "+FinanceDisplay.money(ExpensePolicy.settings(h,h.farm).receipt)+" FCFA"));
        ExpensePolicy.Settings settings=ExpensePolicy.settings(h,h.farm);
        FinanceUi.FinanceToggleRow auto=toggle(h,form,"Can auto-approve","With receipt, up to "+FinanceDisplay.money(settings.auto)+" FCFA — Other is never auto-approved",true,16);
        auto.control.setOnCheckedChangeListener((button,checked)->auto.explanation.setText(checked?"With receipt, up to "+FinanceDisplay.money(ExpensePolicy.settings(h,h.farm).auto)+" FCFA — Other is never auto-approved":"Off — every amount waits for a chief"));
        name.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                boolean isOther="OTHER".equals(categoryKey(s.toString().trim()));
                auto.control.setEnabled(!isOther);
                if(isOther){auto.control.setChecked(false);auto.explanation.setText("Other is never auto-approved — a chief always decides");}
                else auto.explanation.setText(auto.control.isChecked()?"With receipt, up to "+FinanceDisplay.money(ExpensePolicy.settings(h,h.farm).auto)+" FCFA — Other is never auto-approved":"Off — every amount waits for a chief");
            }
            public void afterTextChanged(android.text.Editable s){}
        });

        addInset(form,h.dp(16));
        form.addView(h.label("Recorder scope",14,FinanceHubState.MUTED,true));
        form.addView(h.label("Who may record it. Chiefs can always record every category. None ticked means chiefs only.",13,GREEN,true));
        Set<String> scopes=new LinkedHashSet<>();
        addScopeCheckbox(h,form,scopes,"COMMERCIAL_DIRECTOR","Commercial Director");
        addScopeCheckbox(h,form,scopes,"COMPLIANCE_HR","Compliance Officer");
        addScopeCheckbox(h,form,scopes,"FARM_DIRECTOR","Farm Director");
        addScopeCheckbox(h,form,scopes,"NDC_MANAGER","NDC Manager");

        FinanceUi.FinanceToggleRow active=toggle(h,form,"Active","Shown in the recorder picker",true,16);
        TextView validation=h.label("",13,0xffb3402a,true);
        validation.setVisibility(View.GONE);
        LinearLayout.LayoutParams validationLp=new LinearLayout.LayoutParams(-1,-2);validationLp.topMargin=h.dp(10);
        form.addView(validation,validationLp);
        addInset(form,h.dp(14));
        LinearLayout saveCard=h.column();saveCard.setTag("preserve_dialog_surface");saveCard.setPadding(h.dp(15),h.dp(13),h.dp(15),h.dp(13));saveCard.setBackground(surface(h,0xfffcf9f2,0xffe9e1cf,16));
        saveCard.addView(h.label("ON SAVE",13,FinanceHubState.MUTED,false));
        saveCard.addView(h.label("Applies to new submissions only — audit-trailed. Expenses already waiting keep their submitted route.",14,FinanceHubState.MUTED,false));
        form.addView(saveCard);

        h.showForm("Add category",form,"Save category",()->saveNewCategory(h,name,account,accountCodes,allocation,evidence,auto,active,scopes,existing,validation),false);
        name.clearFocus();account.clearFocus();
    }

    private static void addScopeCheckbox(FinanceHubActivity h,LinearLayout form,Set<String> scopes,String value,String label){
        FinanceUi.FinanceCheckRow option=h.checkRow(label,"",28);
        option.control.setContentDescription(label);
        LinearLayout copy=(LinearLayout)option.view.getChildAt(1);
        if(copy.getChildCount()>1)copy.getChildAt(1).setVisibility(View.GONE);
        TextView role=(TextView)copy.getChildAt(0);role.setTextSize(15);role.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(h,R.font.manrope_extrabold));
        option.view.setTag("preserve_dialog_surface");
        option.view.setPadding(h.dp(12),h.dp(8),h.dp(12),h.dp(8));
        option.view.setMinimumHeight(h.dp(68));
        option.view.setBackground(surface(h,SAND,BORDER,16));
        option.control.setChecked(scopes.contains(value));
        option.control.setOnCheckedChangeListener((button,checked)->{if(checked)scopes.add(value);else scopes.remove(value);});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=h.dp(10);form.addView(option.view,lp);
    }

    private static boolean saveNewCategory(FinanceHubActivity h,EditText name,Spinner account,List<String> accountCodes,FinanceUi.FinanceToggleRow allocation,FinanceUi.FinanceToggleRow evidence,FinanceUi.FinanceToggleRow auto,FinanceUi.FinanceToggleRow active,Set<String> scopes,List<ExpenseCategoryEntity> existing,TextView validation){
        String plain=name.getText().toString().trim();
        String message="";
        if(plain.isEmpty())message="Enter the plain name recorders will pick.";
        else {
            String comparable=plain.toLowerCase(Locale.ROOT).replaceAll("\\s+","");
            for(ExpenseCategoryEntity row:existing)if(row.name!=null&&row.name.toLowerCase(Locale.ROOT).replaceAll("\\s+","").equals(comparable)){message="A category called "+row.name+" already exists — edit that one instead.";break;}
        }
        String key=categoryKey(plain);
        if(message.isEmpty()&&!plain.isEmpty()){
            if(key.isEmpty())message="That name needs at least one letter or number.";
            else for(ExpenseCategoryEntity row:existing)if(key.equals(row.key)){message="That name is too close to "+row.name+" — make the plain name more distinct.";break;}
        }
        int selection=account.getSelectedItemPosition();
        String accountCode=selection>=0&&selection<accountCodes.size()?accountCodes.get(selection):"";
        if(message.isEmpty()&&accountCode.isEmpty())message="Pick the account this category posts to.";
        if(!message.isEmpty()){validation.setText(message);validation.setVisibility(View.VISIBLE);return false;}
        validation.setVisibility(View.GONE);

        ExpenseCategoryEntity created=new ExpenseCategoryEntity();
        created.farmId=h.farm;created.key=key;created.name=plain;created.accountCode=accountCode;
        created.lotAllocatable=allocation.control.isChecked();created.evidenceRequired=evidence.control.isChecked();created.autoApprovalEnabled=auto.control.isChecked();created.active=active.control.isChecked();
        created.recorderScopesJson=new com.google.gson.Gson().toJson(scopes);created.sortOrder=0;
        for(ExpenseCategoryEntity row:existing)created.sortOrder=Math.max(created.sortOrder,row.sortOrder+1);
        created.travelRatesJson="{}";

        SessionManager session=new SessionManager(h);String id=UUID.randomUUID().toString();long at=System.currentTimeMillis();
        Map<String,Object> categoryMap=new HashMap<>();categoryMap.put("key",created.key);categoryMap.put("farmId",created.farmId);categoryMap.put("name",created.name);categoryMap.put("accountCode",created.accountCode);categoryMap.put("evidenceRequired",created.evidenceRequired);categoryMap.put("lotAllocatable",created.lotAllocatable);categoryMap.put("autoApprovalEnabled",created.autoApprovalEnabled);categoryMap.put("active",created.active);categoryMap.put("sortOrder",created.sortOrder);categoryMap.put("recorderScopes",new ArrayList<>(scopes));categoryMap.put("travelRates",new HashMap<String,Long>());categoryMap.put("updatedAt",at);categoryMap.put("updatedBy",session.getUserUid());
        Map<String,Object> audit=audit(h,id,"category",created.key,"",snapshot(created),at,session);
        String farm=String.valueOf(h.farm);FirebaseFirestore fs=FirebaseFirestore.getInstance();
        FinanceUi.FinanceFormDialog dialog=(FinanceUi.FinanceFormDialog)h.getSupportFragmentManager().findFragmentByTag("finance-form");
        new Thread(()->{
            try{
                com.google.firebase.firestore.WriteBatch batch=fs.batch();
                batch.set(fs.collection("farms").document(farm).collection("expense_categories").document(created.key),categoryMap);
                batch.set(fs.collection("farms").document(farm).collection("expense_policy_audit").document(id),audit);
                Tasks.await(batch.commit(),30,TimeUnit.SECONDS);
                AppDatabase.getInstance(h).expenseCategoryDao().saveAll(java.util.Collections.singletonList(created));
                h.runOnUiThread(()->{if(dialog!=null&&dialog.isAdded())dialog.dismiss();if(h.expenseCategoriesOpen)render(h);});
            }catch(Exception error){h.runOnUiThread(()->{validation.setText("Could not save the category. Nothing was changed — check the connection and save again.");validation.setVisibility(View.VISIBLE);});}
        },"expense-category-create").start();
        return false;
    }

    private static String categoryKey(String name){
        String unaccented=java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","");
        return unaccented.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+","_").replaceAll("^_+|_+$","");
    }

    private static void showCategoryEditor(FinanceHubActivity h, ExpenseCategoryEntity source, List<com.afrinuts.farmos.data.local.entity.AccountEntity> accounts) {
        ExpenseCategoryEntity category = copy(source);
        LinearLayout form = h.column();
        form.setPadding(h.dp(2), 0, h.dp(2), h.dp(6));
        form.setFocusableInTouchMode(true);
        LinearLayout chips = h.row(); chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.addView(pill(h, "CHIEF ONLY", 0xfff5ebce, 0xff795800));
        TextView auditPill = pill(h, "AUDIT-TRAILED", 0xffe2f0e8, 0xff0e6b3c);
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-2, -2); chipLp.leftMargin = h.dp(8); chips.addView(auditPill, chipLp);
        form.addView(chips);
        addInset(form, h.dp(12));
        form.addView(infoCard(h, "Recorders pick the plain name and never see the account. A mapping change applies to new submissions only — it never re-posts history."));

        addInset(form, h.dp(16));
        form.addView(h.label("Plain name", 14, FinanceHubState.MUTED, true));
        EditText name = h.accountInput("Category name", category.name);
        addField(form, h, name, 6);
        form.addView(h.label("What recorders pick on Screen 2 — plain words, no account number.", 13, GREEN, true));

        addInset(form, h.dp(14));
        form.addView(h.label("Posts to account", 14, FinanceHubState.MUTED, true));
        List<String> accountOptions = new ArrayList<>();
        List<String> accountCodes = new ArrayList<>();
        for (com.afrinuts.farmos.data.local.entity.AccountEntity account : accounts) {
            if (!account.active || account.code == null || account.code.trim().isEmpty()) continue;
            accountCodes.add(account.code);
            String label = account.label == null || account.label.trim().isEmpty() ? account.name : account.label;
            accountOptions.add(account.code + " · " + label);
        }
        if (!accountCodes.contains(category.accountCode)) { accountCodes.add(0, category.accountCode); accountOptions.add(0, category.accountCode + " · " + accountLabel(category.accountCode)); }
        Spinner account = new Spinner(h); h.styleManualAccountPicker(account, accountOptions);
        account.setSelection(Math.max(0, accountCodes.indexOf(category.accountCode)));
        addField(form, h, account, 6);
        form.addView(h.label("Chief picks from the chart of accounts. Account mapping to be confirmed with the accountant before first close.", 13, GREEN, true));

        FinanceUi.FinanceToggleRow allocation = toggle(h, form, "LAND_CLEARING".equals(category.key) ? "Block-allocatable" : "Lot-allocatable", "Reveals the Allocation field on Screen 2", category.lotAllocatable, 16);
        FinanceUi.FinanceToggleRow evidence = toggle(h, form, "Evidence required at any amount", category.evidenceRequired ? "On — receipt required at any amount" : "Off — receipt mandatory above 25,000 FCFA", category.evidenceRequired, 16);
        evidence.control.setOnCheckedChangeListener((button, checked) -> evidence.explanation.setText(checked ? "On — receipt required at any amount" : "Off — receipt mandatory above 25,000 FCFA"));
        FinanceUi.FinanceToggleRow auto = toggle(h, form, "Can auto-approve", "With receipt, up to 50,000 FCFA — Other is never auto-approved", category.autoApprovalEnabled && !"OTHER".equals(category.key), 16);
        if ("OTHER".equals(category.key)) { auto.control.setChecked(false); auto.control.setEnabled(false); auto.explanation.setText("Other is never auto-approved — a chief always decides"); }

        LinearLayout.LayoutParams spacer = new LinearLayout.LayoutParams(-1, h.dp(16)); form.addView(new View(h), spacer);
        LinearLayout travelRows = "TRAVEL".equals(category.key) ? addTravelRates(h, form, category) : null;

        form.addView(h.label("Recorder scope", 14, FinanceHubState.MUTED, true));
        Set<String> scopeValues = parseScopes(category.recorderScopesJson);
        form.addView(h.label("Who may record it. Chiefs can always record every category. None ticked means chiefs only.", 13, GREEN, true));
        addScopeCheckbox(h,form,scopeValues,"COMMERCIAL_DIRECTOR","Commercial Director");
        addScopeCheckbox(h,form,scopeValues,"COMPLIANCE_HR","Compliance Officer");
        addScopeCheckbox(h,form,scopeValues,"FARM_DIRECTOR","Farm Director");
        addScopeCheckbox(h,form,scopeValues,"NDC_MANAGER","NDC Manager");

        FinanceUi.FinanceToggleRow active = toggle(h, form, "Active", "Shown in the recorder picker", category.active, 16);
        active.view.setPadding(h.dp(15),h.dp(9),h.dp(15),h.dp(9));
        form.addView(h.label("Deactivate, never delete: a category with posted expenses is deactivated, leaves the picker and stays readable in history. Only a never-used category can be removed.", 13, GREEN, true));
        addInset(form, h.dp(14));
        form.addView(saveInfoCard(h));

        h.showForm("Edit category", form, "Save category", () -> saveCategory(h, category, name, account, accountCodes, allocation, evidence, auto, active, scopeValues, travelRows), false);
        form.requestFocus();name.clearFocus();account.clearFocus();
    }

    private static boolean saveCategory(FinanceHubActivity h, ExpenseCategoryEntity original, EditText name, Spinner account, List<String> codes, FinanceUi.FinanceToggleRow allocation, FinanceUi.FinanceToggleRow evidence, FinanceUi.FinanceToggleRow auto, FinanceUi.FinanceToggleRow active, Set<String> scopes, LinearLayout travelRows) {
        ExpenseCategoryEntity updated = copy(original);
        updated.name = name.getText().toString().trim();
        if (updated.name.isEmpty()) { Toast.makeText(h, "Enter a plain category name.", Toast.LENGTH_LONG).show(); return false; }
        int position = Math.max(0, Math.min(account.getSelectedItemPosition(), codes.size() - 1));
        updated.accountCode = codes.isEmpty() ? updated.accountCode : codes.get(position);
        updated.lotAllocatable = allocation.control.isChecked();
        updated.evidenceRequired = evidence.control.isChecked();
        updated.autoApprovalEnabled = auto.control.isChecked() && !"OTHER".equals(updated.key);
        updated.active = active.control.isChecked();
        updated.recorderScopesJson = new com.google.gson.Gson().toJson(scopes);
        if (travelRows != null) {
            Map<String,Long> rates = new LinkedHashMap<>();
            for (int i=0;i<travelRows.getChildCount();i++) {
                View rowView=travelRows.getChildAt(i); if (!(rowView instanceof LinearLayout)) continue;
                LinearLayout row=(LinearLayout)rowView; if(row.getChildCount()<2||!(row.getChildAt(0) instanceof EditText)||!(row.getChildAt(1) instanceof EditText))continue;
                String destination=((EditText)row.getChildAt(0)).getText().toString().trim();String amount=((EditText)row.getChildAt(1)).getText().toString().replaceAll("[^0-9]","").trim();
                if(destination.isEmpty()&&amount.isEmpty())continue;if(destination.isEmpty()||amount.isEmpty()){Toast.makeText(h,"Enter both a destination and a per-diem rate.",Toast.LENGTH_LONG).show();return false;}
                try { rates.put(destination,Long.parseLong(amount)); } catch(Exception error) { Toast.makeText(h,"Enter a valid whole FCFA rate.",Toast.LENGTH_LONG).show();return false; }
            }
            updated.travelRatesJson = new com.google.gson.Gson().toJson(rates);
        }
        if (same(original, updated)) return true;
        SessionManager session = new SessionManager(h);
        String id = UUID.randomUUID().toString(); long at = System.currentTimeMillis();
        String oldValue = snapshot(original), newValue = snapshot(updated);
        Map<String,Object> categoryMap = new HashMap<>();
        categoryMap.put("key", updated.key); categoryMap.put("farmId", updated.farmId); categoryMap.put("name", updated.name); categoryMap.put("accountCode", updated.accountCode);
        categoryMap.put("evidenceRequired", updated.evidenceRequired); categoryMap.put("lotAllocatable", updated.lotAllocatable); categoryMap.put("autoApprovalEnabled", updated.autoApprovalEnabled);
        categoryMap.put("active", updated.active); categoryMap.put("sortOrder", updated.sortOrder); categoryMap.put("recorderScopes", new ArrayList<>(scopes));
        categoryMap.put("travelRates", parseRates(updated.travelRatesJson)); categoryMap.put("updatedAt", at); categoryMap.put("updatedBy", session.getUserUid());
        Map<String,Object> audit = audit(h, id, "category", updated.key, oldValue, newValue, at, session);
        FirebaseFirestore fs = FirebaseFirestore.getInstance(); String farm = String.valueOf(h.farm);
        new Thread(() -> {
            try {
                com.google.firebase.firestore.WriteBatch batch = fs.batch();
                batch.set(fs.collection("farms").document(farm).collection("expense_categories").document(updated.key), categoryMap, com.google.firebase.firestore.SetOptions.merge());
                batch.set(fs.collection("farms").document(farm).collection("expense_policy_audit").document(id), audit);
                Tasks.await(batch.commit(), 30, TimeUnit.SECONDS);
                AppDatabase.getInstance(h).expenseCategoryDao().saveAll(java.util.Collections.singletonList(updated));
                h.runOnUiThread(() -> { Toast.makeText(h, "Category updated for new submissions.", Toast.LENGTH_LONG).show(); if (h.expenseCategoriesOpen) render(h); });
            } catch (Exception error) { h.runOnUiThread(() -> Toast.makeText(h, "Could not save category. No change was applied.", Toast.LENGTH_LONG).show()); }
        }, "expense-category-save").start();
        return true;
    }

    private static LinearLayout addTravelRates(FinanceHubActivity h, LinearLayout form, ExpenseCategoryEntity category) {
        addInset(form, h.dp(16)); form.addView(h.label("Per-diem rates by destination", 15, FinanceHubState.INK, true));
        form.addView(h.label("Food and lodging use the flat per-diem. Transport uses actuals with receipts.", 13, FinanceHubState.MUTED, false));
        LinearLayout rows = h.column(); form.addView(rows);
        Map<String,Long> rates = parseRates(category.travelRatesJson);
        if (rates.isEmpty()) addRateRow(h, rows, "", "");
        else for (Map.Entry<String,Long> entry : rates.entrySet()) addRateRow(h, rows, entry.getKey(), String.valueOf(entry.getValue()));
        TextView add = h.label("+ Add destination", 14, GREEN, true); add.setPadding(0,h.dp(10),0,h.dp(4)); add.setOnClickListener(v -> addRateRow(h, rows, "", "")); form.addView(add);
        return rows;
    }

    private static void addRateRow(FinanceHubActivity h, LinearLayout rows, String destinationValue, String amountValue) {
        LinearLayout row = h.row(); row.setGravity(Gravity.CENTER_VERTICAL);
        EditText destination = h.accountInput("Destination", destinationValue); destination.setSingleLine(true);
        EditText amount = h.accountInput("FCFA", amountValue); amount.setInputType(InputType.TYPE_CLASS_NUMBER); amount.setSingleLine(true);
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0,h.dp(52),1); left.rightMargin=h.dp(8); row.addView(destination,left);
        row.addView(amount,new LinearLayout.LayoutParams(h.dp(104),h.dp(52)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2); lp.topMargin=h.dp(8); rows.addView(row,lp);
    }

    private static FinanceUi.FinanceToggleRow toggle(FinanceHubActivity h, LinearLayout form, String title, String explanation, boolean checked, int top) {
        FinanceUi.FinanceToggleRow row = h.toggleRow(title, explanation); row.control.setChecked(checked);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2); lp.topMargin=h.dp(top); form.addView(row.view,lp); return row;
    }
    private static TextView pill(FinanceHubActivity h, String text, int bg, int fg) { TextView view=h.label(text,12,fg,true);view.setGravity(Gravity.CENTER);view.setPadding(h.dp(11),h.dp(7),h.dp(11),h.dp(7));view.setBackground(h.bg(bg,24));return view; }
    private static LinearLayout infoCard(FinanceHubActivity h, String text) { LinearLayout card=h.column();card.setTag("preserve_dialog_surface");card.setPadding(h.dp(15),h.dp(13),h.dp(15),h.dp(13));card.setBackground(surface(h,0xfff6f1e7,0xffe9e1cf,16));TextView body=h.label(text,14,FinanceHubState.INK,true);card.addView(body);return card; }
    private static LinearLayout saveInfoCard(FinanceHubActivity h) {
        LinearLayout card=h.column();
        card.setTag("preserve_dialog_surface");
        card.setPadding(h.dp(15),h.dp(13),h.dp(15),h.dp(13));
        card.setBackground(surface(h,0xfffcf9f2,0xffe9e1cf,16));

        TextView heading=h.label("ON SAVE",13,FinanceHubState.MUTED,false);
        heading.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(h,R.font.manrope_regular));
        heading.setPadding(0,0,0,0);
        card.addView(heading);

        TextView applies=h.label("Applies to new submissions only",15,FinanceHubState.INK,true);
        applies.setPadding(0,0,0,0);
        LinearLayout.LayoutParams appliesLp=new LinearLayout.LayoutParams(-1,-2);
        appliesLp.topMargin=h.dp(6);
        card.addView(applies,appliesLp);

        TextView detail=h.label("Audit-trailed — who, when, old value, new value. Expenses already waiting keep the route they were submitted under.",14,FinanceHubState.MUTED,false);
        detail.setPadding(0,0,0,0);
        LinearLayout.LayoutParams detailLp=new LinearLayout.LayoutParams(-1,-2);
        detailLp.topMargin=h.dp(4);
        card.addView(detail,detailLp);
        return card;
    }
    private static TextView dropdown(FinanceHubActivity h,String value) { TextView t=h.label(value,15,FinanceHubState.INK,false);t.setGravity(Gravity.CENTER_VERTICAL);t.setPadding(h.dp(16),h.dp(12),h.dp(16),h.dp(12));android.graphics.drawable.Drawable arrow=androidx.core.content.ContextCompat.getDrawable(h,com.afrinuts.farmos.R.drawable.ic_chevron_down);if(arrow!=null){arrow=arrow.mutate();arrow.setTint(FinanceHubState.MUTED);int size=h.dp(18);arrow.setBounds(0,0,size,size);t.setCompoundDrawablePadding(h.dp(12));t.setCompoundDrawables(null,null,arrow,null);}t.setBackground(h.inputSurface());return t; }
    private static void addInset(LinearLayout form,int height) { form.addView(new View(form.getContext()),new LinearLayout.LayoutParams(-1,height)); }
    private static void addField(LinearLayout form,FinanceHubActivity h,View view,int top) { LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,h.dp(52));lp.topMargin=h.dp(top);lp.bottomMargin=h.dp(6);form.addView(view,lp); }
    private static void chooseScopes(FinanceHubActivity h,Set<String> selected,TextView target) {
        String[] values={"FARM_DIRECTOR","NDC_MANAGER","COMMERCIAL_DIRECTOR","COMPLIANCE_HR"}; String[] labels={"Farm director","NDC manager","Commercial director","Compliance / HR"}; boolean[] checked=new boolean[values.length];for(int i=0;i<values.length;i++)checked[i]=selected.contains(values[i]);
        new AlertDialog.Builder(h).setTitle("Recorder scope").setMultiChoiceItems(labels,checked,(dialog,which,isChecked)->{if(isChecked)selected.add(values[which]);else selected.remove(values[which]);}).setNegativeButton("Cancel",null).setPositiveButton("Done",(dialog,which)->target.setText(scopeSummary(selected))).show();
    }
    private static Set<String> parseScopes(String json) { try { List<String> values=new com.google.gson.Gson().fromJson(json,new com.google.gson.reflect.TypeToken<List<String>>(){}.getType());return values==null?new LinkedHashSet<>():new LinkedHashSet<>(values); } catch(Exception error) { return new LinkedHashSet<>(); } }
    private static String scopeSummary(Set<String> scopes) { if(scopes.isEmpty())return "No recorder roles selected";List<String> labels=new ArrayList<>();for(String value:scopes){if("FARM_DIRECTOR".equals(value))labels.add("Farm director");else if("NDC_MANAGER".equals(value))labels.add("NDC manager");else if("COMMERCIAL_DIRECTOR".equals(value))labels.add("Commercial director");else if("COMPLIANCE_HR".equals(value))labels.add("Compliance / HR");}labels.add("chiefs");return String.join(" · ",labels); }
    private static Map<String,Long> parseRates(String json) { try { java.lang.reflect.Type type=new com.google.gson.reflect.TypeToken<LinkedHashMap<String,Long>>(){}.getType();Map<String,Long> result=new com.google.gson.Gson().fromJson(json,type);return result==null?new LinkedHashMap<>():result; } catch(Exception error) { return new LinkedHashMap<>(); } }
    private static ExpenseCategoryEntity copy(ExpenseCategoryEntity source) { ExpenseCategoryEntity c=new ExpenseCategoryEntity();c.key=source.key;c.farmId=source.farmId;c.name=source.name;c.accountCode=source.accountCode;c.evidenceRequired=source.evidenceRequired;c.lotAllocatable=source.lotAllocatable;c.autoApprovalEnabled=source.autoApprovalEnabled;c.active=source.active;c.sortOrder=source.sortOrder;c.recorderScopesJson=source.recorderScopesJson;c.travelRatesJson=source.travelRatesJson;c.hasPostedExpenses=source.hasPostedExpenses;return c; }
    private static boolean same(ExpenseCategoryEntity a,ExpenseCategoryEntity b) { return a.name.equals(b.name)&&a.accountCode.equals(b.accountCode)&&a.evidenceRequired==b.evidenceRequired&&a.lotAllocatable==b.lotAllocatable&&a.autoApprovalEnabled==b.autoApprovalEnabled&&a.active==b.active&&a.recorderScopesJson.equals(b.recorderScopesJson)&&a.travelRatesJson.equals(b.travelRatesJson); }
    private static String snapshot(ExpenseCategoryEntity e) { Map<String,Object> value=new LinkedHashMap<>();value.put("name",e.name);value.put("accountCode",e.accountCode);value.put("lotAllocatable",e.lotAllocatable);value.put("evidenceRequired",e.evidenceRequired);value.put("autoApprovalEnabled",e.autoApprovalEnabled);value.put("recorderScopes",parseScopes(e.recorderScopesJson));value.put("active",e.active);value.put("travelRates",parseRates(e.travelRatesJson));return new com.google.gson.Gson().toJson(value); }

    static void refreshPolicyFromServer(FinanceHubActivity h) {
        new Thread(() -> {
            try {
                com.google.firebase.firestore.DocumentSnapshot doc = Tasks.await(FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(h.farm)).collection("expense_settings").document("policy").get(), 12, TimeUnit.SECONDS);
                if (!doc.exists()) return;
                ExpensePolicy.Settings before = ExpensePolicy.settings(h, h.farm);
                boolean changed = false;
                String[] keys = {"receipt", "supplier", "auto", "single", "capital"};
                for (String key : keys) {
                    Long value = doc.getLong(key);
                    if (value == null) continue;
                    if (before.value(key, 0) != value) changed = true;
                    ExpensePolicy.updateCachedSetting(h, h.farm, key, value);
                }
                if (changed) h.runOnUiThread(() -> { if (h.expenseCategoriesOpen) render(h); });
            } catch (Exception ignored) { }
        }, "expense-policy-load").start();
    }

    private static void addThreshold(FinanceHubActivity h, LinearLayout root, String label, String key, long fallback, String suffix) {
        ExpensePolicy.Settings settings = ExpensePolicy.settings(h, h.farm);
        long value = settings.value(key, fallback);
        String valueText = ("above".equals(suffix) ? "above " : "≤".equals(suffix) ? "≤ " : "") + String.format(Locale.US, "%,d", value) + ("FCFA".equals(suffix) ? " FCFA" : "");
        thresholdRow(h, root, label, valueText, true, v -> editThreshold(h, key, label, value));
    }

    private static void thresholdRow(FinanceHubActivity h, LinearLayout root, String label, String value, boolean divider, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(h);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = h.dp(11);
        root.addView(row, lp);
        TextView name = h.label(label, 14, FinanceHubState.MUTED, true);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView amount = h.label(value, 15, FinanceHubState.INK, true);
        amount.setGravity(Gravity.RIGHT);
        row.addView(amount, new LinearLayout.LayoutParams(-2, -2));
        if (click != null) row.setOnClickListener(click);
        if (divider) {
            View line = new View(h);
            line.setBackgroundColor(BORDER);
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-1, h.dp(1));
            lineLp.topMargin = h.dp(10);
            root.addView(line, lineLp);
        }
    }

    private static void editThreshold(FinanceHubActivity h, String key, String label, long old) {
        EditText value = new EditText(h);
        value.setInputType(InputType.TYPE_CLASS_NUMBER);
        value.setText(String.valueOf(old));
        value.setSelectAllOnFocus(true);
        new AlertDialog.Builder(h).setTitle(label).setMessage("Applies to new submissions. Expenses already waiting keep their route.")
                .setView(value).setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, which) -> {
                    long next;
                    try { next = Long.parseLong(value.getText().toString().replace(",", "").trim()); }
                    catch (Exception ex) { Toast.makeText(h, "Enter a whole FCFA amount.", Toast.LENGTH_LONG).show(); return; }
                    if (next < 0) { Toast.makeText(h, "The threshold cannot be negative.", Toast.LENGTH_LONG).show(); return; }
                    saveThreshold(h, key, label, old, next);
                }).show();
    }

    private static void saveThreshold(FinanceHubActivity h, String key, String label, long old, long next) {
        if (old == next) return;
        SessionManager session = new SessionManager(h);
        String auditId = UUID.randomUUID().toString();
        long at = System.currentTimeMillis();
        Map<String,Object> policy = new HashMap<>();
        policy.put("id", "policy"); policy.put(key, next); policy.put("updatedAt", at); policy.put("updatedBy", session.getUserUid());
        Map<String,Object> audit = audit(h, auditId, "threshold", label, String.valueOf(old), String.valueOf(next), at, session);
        String farm = String.valueOf(h.farm);
        FirebaseFirestore fs = FirebaseFirestore.getInstance();
        new Thread(() -> {
            try {
                com.google.firebase.firestore.WriteBatch batch = fs.batch();
                batch.set(fs.collection("farms").document(farm).collection("expense_settings").document("policy"), policy, com.google.firebase.firestore.SetOptions.merge());
                batch.set(fs.collection("farms").document(farm).collection("expense_policy_audit").document(auditId), audit);
                Tasks.await(batch.commit(), 30, TimeUnit.SECONDS);
                ExpensePolicy.updateCachedSetting(h, h.farm, key, next);
                h.runOnUiThread(() -> { Toast.makeText(h, label + " updated for new submissions.", Toast.LENGTH_LONG).show(); render(h); });
            } catch (Exception error) { h.runOnUiThread(() -> Toast.makeText(h, "Could not save threshold. No change was applied.", Toast.LENGTH_LONG).show()); }
        }, "expense-policy-threshold-save").start();
    }

    private static Map<String,Object> audit(FinanceHubActivity h, String id, String type, String target, String old, String next, long at, SessionManager session) {
        Map<String,Object> row = new HashMap<>(); row.put("id", id); row.put("farmId", h.farm); row.put("type", type); row.put("target", target); row.put("oldValue", old); row.put("newValue", next); row.put("changedBy", session.getUserUid()); row.put("changedByName", session.getUserName()); row.put("capacity", h.capacity); row.put("changedAt", at); return row;
    }
    private static LinearLayout cardText(FinanceHubActivity h, String symbol, String text, int size, int color, int bg) {
        LinearLayout card = new LinearLayout(h);
        card.setGravity(Gravity.TOP);
        card.setPadding(h.dp(18), h.dp(18), h.dp(18), h.dp(18));
        card.setBackground(surface(h, bg, 0xffead9a8, 22));
        TextView icon = h.label(symbol, size + 1, color, true);
        icon.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        card.addView(icon, new LinearLayout.LayoutParams(h.dp(18), -2));
        TextView body = h.label(text, size, color, true);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(0, -2, 1);
        bodyLp.leftMargin = h.dp(14);
        card.addView(body, bodyLp);
        return card;
    }
    private static GradientDrawable surface(FinanceHubActivity h, int fill, int stroke, int radius) { GradientDrawable d = h.bg(fill, radius); d.setStroke(h.dp(1), stroke); return d; }
    private static GradientDrawable outline(FinanceHubActivity h,int fill,int stroke,int radius){GradientDrawable d=h.bg(fill,radius);d.setStroke(h.dp(2),stroke);return d;}
    private static String flags(ExpenseCategoryEntity e) { List<String> f = new ArrayList<>(); if (e.lotAllocatable) f.add("lot/block allocatable"); if (e.evidenceRequired) f.add("evidence required"); if ("TRAVEL".equals(e.key)) f.add("hybrid rates + receipts"); if ("OTHER".equals(e.key)) f.add("never auto-approved"); if (!e.active) f.add("deactivated"); return f.isEmpty() ? "" : " · " + String.join(" · ", f); }
    private static String accountLabel(String code) { if (code.startsWith("611") || code.startsWith("612")) return "Transports"; if (code.startsWith("621")) return "Sous-traitance"; if (code.startsWith("661")) return "Rémunérations"; if (code.startsWith("632")) return "Rémunérations d’intermédiaires"; if (code.startsWith("628")) return "Télécommunications"; if (code.startsWith("604")) return "Achats stockés"; if (code.startsWith("605")) return "Autres achats"; if (code.startsWith("622")) return "Locations"; if (code.startsWith("624")) return "Entretien et réparations"; if (code.startsWith("641")) return "Impôts et taxes"; if (code.startsWith("664")) return "Charges sociales"; if (code.startsWith("627")) return "Publicité"; return "SYSCOHADA"; }
    private static int iconFor(String key) { if (key.equals("RENT")) return com.afrinuts.farmos.R.drawable.ic_nav_home; if (key.contains("TRANSPORT")) return com.afrinuts.farmos.R.drawable.ic_expense_transport; if (key.contains("FUEL")) return com.afrinuts.farmos.R.drawable.ic_expense_fuel; if (key.contains("SALAR") || key.contains("LABOUR")) return com.afrinuts.farmos.R.drawable.ic_person; if (key.contains("TRAVEL")) return com.afrinuts.farmos.R.drawable.ic_calendar; if (key.contains("INSPECTION") || key.contains("PROFESSIONAL")) return com.afrinuts.farmos.R.drawable.ic_certificate; if (key.contains("FARM")) return com.afrinuts.farmos.R.drawable.ic_nav_sprout; if (key.contains("PHONE")) return com.afrinuts.farmos.R.drawable.ic_phone; if (key.equals("OTHER") || key.contains("BANK") || key.contains("TAX")) return com.afrinuts.farmos.R.drawable.ic_audit_receipt; return com.afrinuts.farmos.R.drawable.ic_photo_expense; }
    private static boolean sandyIcon(String key) { return key.contains("LAND") || key.contains("FUEL") || key.contains("PHONE") || key.equals("OTHER") || key.contains("BANK") || key.contains("TAX") || key.contains("RENT") || key.contains("SECURITY"); }

    private static final class AccountCodePillSpan extends ReplacementSpan {
        private final int horizontalPadding;
        private final int verticalPadding;
        private final int background;
        private final int foreground;

        AccountCodePillSpan(int horizontalPadding, int verticalPadding, int background, int foreground) {
            this.horizontalPadding = horizontalPadding;
            this.verticalPadding = verticalPadding;
            this.background = background;
            this.foreground = foreground;
        }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            if (fm != null) {
                paint.getFontMetricsInt(fm);
                fm.ascent -= verticalPadding;
                fm.top -= verticalPadding;
                fm.descent += verticalPadding;
                fm.bottom += verticalPadding;
            }
            return Math.round(paint.measureText(text, start, end)) + horizontalPadding * 2;
        }

        @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            float pillTop = y + fm.ascent - verticalPadding;
            float pillBottom = y + fm.descent + verticalPadding;
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(background);
            canvas.drawRoundRect(new RectF(x, pillTop, x + getSize(paint, text, start, end, null), pillBottom), (pillBottom - pillTop) / 2f, (pillBottom - pillTop) / 2f, fill);
            int oldColor = paint.getColor();
            paint.setColor(foreground);
            canvas.drawText(text, start, end, x + horizontalPadding, y, paint);
            paint.setColor(oldColor);
        }
    }
}
