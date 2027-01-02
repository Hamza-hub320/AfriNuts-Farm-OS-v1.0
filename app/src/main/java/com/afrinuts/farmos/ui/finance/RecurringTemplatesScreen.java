package com.afrinuts.farmos.ui.finance;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;

import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.List;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.text.Normalizer;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.content.DialogInterface;
import android.os.Bundle;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;

/** Screens 7 and 7A. Displays only templates and drafts stored for the current farm. */
public final class RecurringTemplatesScreen {
    static final int GREEN = 0xff0d7542;
    static final int PALE_GREEN = 0xffe2f0e8;
    static final int SAND = 0xfff4efe4;
    static final int BUTTON_SAND = 0xfff3ead8;
    static final int BORDER = 0xffeee4d3;
    static final int MUTED = 0xff5f5a52;

    private static String selectedId = "";
    static String selectedIdForRefresh(){return selectedId;}
    private RecurringTemplatesScreen() {}

    static void render(FinanceHubActivity h) {
        if (!isChiefOrOwner(h)) { refuseRecorder(h); return; }
        new Thread(() -> {
            List<Template> rows = new ArrayList<>(); boolean failed=false;
            try { com.afrinuts.farmos.data.local.database.AppDatabase db=com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h); for (com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity entity : db.recurringTemplateDao().forFarm(h.farm)) rows.add(fromEntity(entity,db.expenseCategoryDao().get(h.farm,entity.categoryKey))); }
            catch (Exception error) { failed=true; }
            final boolean loadFailed=failed;
            h.runOnUiThread(() -> { if(h.isFinishing()||!h.recurringTemplatesOpen||h.recurringTemplateDetailOpen)return; if(loadFailed){LinearLayout root=h.content;root.removeAllViews();heading(h,root,"Recurring templates","Drafts, never auto-posted");root.addView(h.label("Could not load recurring templates on this device. Nothing was changed — go back and open this screen again.",14,MUTED,false),top(h,16));}else renderList(h,rows); });
        }, "recurring-template-list").start();
    }

    private static void renderList(FinanceHubActivity h, List<Template> templates) {
        LinearLayout root = h.content;
        root.removeAllViews();
        TextView breadcrumb = h.label("‹  Expenses", 15, GREEN, true);
        breadcrumb.setPadding(0, h.dp(2), 0, h.dp(5));
        root.addView(breadcrumb);
        breadcrumb.setOnClickListener(v -> {
            h.recurringTemplatesOpen = false;
            h.recurringTemplateDetailOpen = false;
            h.render();
        });
        LinearLayout heading = heading(h, root, "Recurring templates", "Drafts, never auto-posted");

        LinearLayout summaries = new LinearLayout(h);
        LinearLayout.LayoutParams summariesLp = new LinearLayout.LayoutParams(-1, -2);
        summariesLp.topMargin = h.dp(12);
        root.addView(summaries, summariesLp);
        List<Template> active=byStatus(templates,"ACTIVE"); String activeTitles=active.isEmpty()?"No active templates":joinTitles(active);
        Template nextTemplate=null; LocalDate earliest=null;
        for(Template t:active){LocalDate d;try{d=LocalDate.parse(t.nextIso);}catch(Exception ex){continue;}if(!"None".equals(t.endDate)&&d.isAfter(parseDate(t.endDate)))continue;if(earliest==null||d.isBefore(earliest)){earliest=d;nextTemplate=t;}}
        String nextValue=earliest==null?"—":earliest.format(DateTimeFormatter.ofPattern("d MMM",Locale.ENGLISH));String nextDetail=nextTemplate==null?"No draft scheduled":nextTemplate.title+(earliest.isAfter(LocalDate.now())?" — confirm actual":" — draft due, confirm actual");
        summaries.addView(summary(h,"Active templates",String.valueOf(active.size()),activeTitles,true),new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams nextLp=new LinearLayout.LayoutParams(0,-2,1);nextLp.leftMargin=h.dp(10);summaries.addView(summary(h,"Next draft",nextValue,nextDetail,false),nextLp);

        LinearLayout notice = notice(h, "A template only creates a draft. A human confirms the actual amount every time — nothing auto-posts and nothing auto-approves.");
        LinearLayout.LayoutParams noticeLp = new LinearLayout.LayoutParams(-1, -2);
        noticeLp.topMargin = h.dp(12);
        root.addView(notice, noticeLp);

        TextView add = h.label("＋ New template", 16, 0xff075d36, true);
        add.setGravity(Gravity.CENTER);
        add.setMinHeight(h.dp(52));
        add.setBackground(outline(h, BUTTON_SAND, GREEN, 18));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, h.dp(52));
        addLp.topMargin = h.dp(10);
        root.addView(add, addLp);
        add.setOnClickListener(v -> openEditor(h, null));
        if(templates.isEmpty())root.addView(h.label("No recurring templates yet. Create the first one — for example the seed caretaker's monthly salary.",14,MUTED,false),top(h,12));

        addSection(h, root, "ACTIVE", byStatus(templates, "ACTIVE"));
        addSection(h, root, "PAUSED", byStatus(templates, "PAUSED"));
        addSection(h, root, "ENDED", byStatus(templates, "ENDED"));
        TextView help = h.label("Tap any template to open its detail (Screen 7A) — edit, pause, resume and end live there. ＋ New template opens Screen 7B. Chief only.", 13, MUTED, false);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(-1, -2);
        helpLp.topMargin = h.dp(12);
        root.addView(help, helpLp);
        root.addView(new View(h), new LinearLayout.LayoutParams(1, h.dp(16)));
    }

    static void renderDetail(FinanceHubActivity h) {
        if(!isChiefOrOwner(h)){refuseRecorder(h);return;}
        String id=selectedId;
        new Thread(()->{
            com.afrinuts.farmos.data.local.database.AppDatabase db=com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h);
            com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity row=db.recurringTemplateDao().get(h.farm,id);
            List<ExpenseRecordEntity> drafts=row==null?Collections.emptyList():db.expenseRecordDao().byRecurringTemplate(h.farm,id);
            ExpenseCategoryEntity category=row==null?null:db.expenseCategoryDao().get(h.farm,row.categoryKey);
            h.runOnUiThread(()->{if(h.isFinishing())return;if(row==null){h.recurringTemplateDetailOpen=false;h.render();android.widget.Toast.makeText(h,"That template is not on this device yet.",android.widget.Toast.LENGTH_LONG).show();return;}renderDetailLoaded(h,fromEntity(row,category),drafts);});
        },"recurring-template-detail-load").start();
    }

    static void openDetail(FinanceHubActivity h,String id){
        selectedId=id;h.recurringDetailFromHome=false;h.recurringTemplatesOpen=true;h.recurringTemplateDetailOpen=true;h.render();
    }

    private static void renderDetailLoaded(FinanceHubActivity h,Template t,List<ExpenseRecordEntity> drafts) {
        LinearLayout root = h.content;
        root.removeAllViews();
        LinearLayout sticky = h.findViewById(com.afrinuts.farmos.R.id.recurringTemplateSticky);
        LinearLayout head = new LinearLayout(h);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (sticky != null) sticky.addView(head, new LinearLayout.LayoutParams(-1, h.dp(52)));
        else root.addView(head);
        android.widget.FrameLayout back = new android.widget.FrameLayout(h);
        back.setBackground(outline(h, Color.WHITE, BORDER, 30));
        ImageView arrow = new ImageView(h);
        arrow.setImageResource(com.afrinuts.farmos.R.drawable.ic_finance_back_chevron);
        arrow.setColorFilter(FinanceHubState.INK);
        back.addView(arrow, new android.widget.FrameLayout.LayoutParams(h.dp(18), h.dp(18), Gravity.CENTER));
        head.addView(back, new LinearLayout.LayoutParams(h.dp(44), h.dp(44)));
        back.setOnClickListener(v -> backToList(h));
        FrameLayout centeredTitle = new FrameLayout(h);
        head.addView(centeredTitle, new LinearLayout.LayoutParams(0, -1, 1));
        TextView title = h.label("Template detail", 18, FinanceHubState.INK, true);
        title.setGravity(Gravity.CENTER);
        centeredTitle.addView(title, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        FrameLayout menuButton = new FrameLayout(h);
        menuButton.setBackground(outline(h, Color.WHITE, BORDER, 30));
        ImageView dots = new ImageView(h);
        dots.setImageResource(com.afrinuts.farmos.R.drawable.ic_more_horiz);
        dots.setColorFilter(MUTED);
        dots.setScaleType(ImageView.ScaleType.CENTER);
        menuButton.addView(dots, new FrameLayout.LayoutParams(-1, -1));
        head.addView(menuButton, new LinearLayout.LayoutParams(h.dp(44), h.dp(44)));
        menuButton.setVisibility("ENDED".equals(t.status)?View.GONE:View.VISIBLE);
        menuButton.setOnClickListener(v -> showTemplateMenu(h, menuButton, t));
        addHero(h, root, t);
        if(!t.scopeValid)root.addView(notice(h,"Recorder role no longer in scope for "+t.categoryLabel+" — edit the template or widen the scope on Categories & thresholds."),top(h,10));
        LocalDate dueToday=null;try{LocalDate candidate=LocalDate.parse(t.nextIso);if(!candidate.isAfter(LocalDate.now())&&"ACTIVE".equals(t.status)&&("None".equals(t.endDate)||!candidate.isAfter(parseDate(t.endDate))))dueToday=candidate;}catch(Exception ignored){}
        if(dueToday!=null){String dueCopy="Draft due "+dueToday.format(DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH))+" — waiting for the "+capacityLabel(t.recorderCapacity)+" to record it. Guide "+com.afrinuts.farmos.utils.FinanceDisplay.money(t.guide)+" FCFA.";root.addView(notice(h,dueCopy),top(h,10));}
        addStats(h, root, t);
        root.addView(notice(h, "Edits apply to drafts created from now on. Drafts already created keep what they were created with."), top(h, 12));
        addDetails(h, root, t);
        addDrafts(h, root, t, drafts);
        addHistory(h, root, t);
        if (!"ENDED".equals(t.status)) addActions(h, root, t);
        if ("ENDED".equals(t.status)) root.addView(notice(h, "This template has ended. Its drafts and history stay. Create a new template to start again."), top(h, 12));
        root.addView(new View(h), new LinearLayout.LayoutParams(1, h.dp(14)));
    }

    private static void showTemplateMenu(FinanceHubActivity h, View anchor, Template t) {
        LinearLayout menu = new LinearLayout(h);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(h.dp(6), h.dp(6), h.dp(6), h.dp(6));
        android.graphics.drawable.GradientDrawable surface = outline(h, Color.WHITE, BORDER, 18);
        menu.setBackground(surface);
        android.widget.PopupWindow popup = new android.widget.PopupWindow(menu, h.dp(190), -2, true);
        popup.setBackgroundDrawable(surface);
        popup.setOutsideTouchable(true);
        popup.setElevation(h.dp(8));
        String stateAction = "ACTIVE".equals(t.status) ? "Pause" : "Resume";
        addMenuItem(h, menu, stateAction, () -> {
            popup.dismiss();
            if ("ACTIVE".equals(t.status)) confirmPause(h, t); else confirmResume(h, t);
        });
        if (!"ENDED".equals(t.status)) {
            View rule = new View(h);
            rule.setBackgroundColor(BORDER);
            menu.addView(rule, new LinearLayout.LayoutParams(-1, h.dp(1)));
            addMenuItem(h, menu, "End template", () -> { popup.dismiss(); confirmEnd(h, t); });
        }
        popup.showAsDropDown(anchor, anchor.getWidth() - h.dp(190), h.dp(4));
    }

    private static void addMenuItem(FinanceHubActivity h, LinearLayout menu, String label, Runnable onClick) {
        TextView item = h.label(label, 15, "End template".equals(label) ? 0xffb3402a : FinanceHubState.INK, true);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(h.dp(12), 0, h.dp(12), 0);
        menu.addView(item, new LinearLayout.LayoutParams(-1, h.dp(48)));
        item.setOnClickListener(v -> onClick.run());
    }

    private static void openEditor(FinanceHubActivity h, Template template) {
        h.recurringEditorOpen=true;
        new Thread(() -> {
            List<ExpenseCategoryEntity> categories = new ArrayList<>();
            List<UserEntity> users = new ArrayList<>();
            List<SupplierEntity> suppliers = new ArrayList<>();
            try {
                com.afrinuts.farmos.data.local.database.AppDatabase db = com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h);
                ExpensePolicy.seed(db, h.farm);
                for (ExpenseCategoryEntity c : db.expenseCategoryDao().forFarm(h.farm)) if (c.active) categories.add(c);
                for (UserEntity u : db.userDao().getAllUsers()) if (u.getFarmId() == h.farm && u.isActive()) users.add(u);
                suppliers.addAll(db.supplierDao().getActiveSuppliers(h.farm));
            } catch (Exception ignored) { }
            Collections.sort(categories, (a, b) -> {
                int order = Integer.compare(a.sortOrder, b.sortOrder);
                return order != 0 ? order : a.name.compareToIgnoreCase(b.name);
            });
            h.runOnUiThread(() -> {
                if (h.isFinishing()) return;
                RecurringTemplateEditorDialog.showEditor(h, template, categories, users, suppliers);
            });
        }, "recurring-template-editor-data").start();
    }

    static void contractPicked(FinanceHubActivity h, android.net.Uri uri) { RecurringTemplateEditorDialog.contractPicked(h, uri); }

    static void saveEditor(FinanceHubActivity h, Dialog dialog, RecurringTemplateEditorDialog.EditorState state, Template original) {
        if (state.saving) return;
        String title = state.titleInput.getText().toString().trim();
        if (title.isEmpty()) { RecurringTemplateEditorDialog.validation(state, "Enter a title for this template."); return; }
        ExpenseCategoryEntity category = categoryAt(state, state.category.getSelectedItemPosition());
        if (category == null) { RecurringTemplateEditorDialog.validation(state, "Pick a category."); return; }
        long guide;
        try { guide = Long.parseLong(state.guide.getText().toString().replace(",", "").trim()); }
        catch (Exception e) { guide = 0; }
        if (guide <= 0) { RecurringTemplateEditorDialog.validation(state, "Enter a guide amount above 0 FCFA."); return; }
        String guideNote=state.guideNote.getText().toString().trim();
        if(!guideNote.isEmpty()&&guideNote.matches("[0-9\\s,._-]+")){RecurringTemplateEditorDialog.validation(state,"Guide note is words for the recorder, for example 'confirm the actual FCFA paid' — the guide amount already shows the figure.");return;}
        LocalDate firstDue = parseDate(state.firstDue.getText().toString());
        LocalDate endDue = parseDate(state.endDate.getText().toString());
        if(!firstDue.isAfter(LocalDate.now())&&!state.confirmedDueDate.equals(firstDue.toString())){
            String roleText=recorderPositionForDue(state);
            String time=firstDue.isBefore(LocalDate.now())?"in the past":"today";
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(h).setTitle("First draft due "+displayDate(firstDue))
                    .setMessage("That is "+time+". The "+roleText+" will see it as due as soon as this saves. Save anyway?")
                    .setNegativeButton("Change date",(d,w)->{})
                    .setPositiveButton("Save — due "+displayDate(firstDue),(d,w)->{state.confirmedDueDate=firstDue.toString();saveEditor(h,dialog,state,original);}).show();return;
        }
        if (state.ends && endDue.isBefore(firstDue)) { RecurringTemplateEditorDialog.validation(state, "The last draft date cannot be before the first due date."); return; }
        int recorderPosition = state.recorder.getSelectedItemPosition();
        if (recorderPosition <= 0 || recorderPosition - 1 >= state.eligibleRecorderCapacities.size()) {
            RecurringTemplateEditorDialog.validation(state, "Pick the recorder role that will record each draft."); return;
        }
        String recorderCapacity = state.eligibleRecorderCapacities.get(recorderPosition - 1);
        if (!isChiefCapacity(recorderCapacity) && !eligibleRecorderCapacities(category).contains(recorderCapacity)) {
            RecurringTemplateEditorDialog.validation(state, "The " + capacityLabel(recorderCapacity) + " role cannot record " + category.name + ". Pick a role in scope, or widen the scope on Categories & thresholds."); return;
        }
        String authorisationRef = state.authorisationRef.getText().toString().trim();
        if (guide > 50_000 && authorisationRef.isEmpty()) {
            RecurringTemplateEditorDialog.validation(state, "Guide above 50,000 FCFA needs an authorisation reference — the requisition number or contract that approved this cost."); return;
        }
        boolean roleHasHolder = RecurringRecorderRoles.hasActiveHolder(recorderCapacity, state.users);
        if (!roleHasHolder) {
            state.scopeWarning.setText("No active " + capacityLabel(recorderCapacity) + " account yet — drafts will wait in chief Needs attention until the role is filled.");
            state.scopeWarning.setVisibility(View.VISIBLE);
        }
        String payee;
        int payeePosition = state.payee.getSelectedItemPosition();
        if (payeePosition > 0 && payeePosition <= state.suppliers.size()) payee = state.suppliers.get(payeePosition - 1).getName().trim();
        else payee = state.oneOffPayee.getText().toString().trim();
        if (payee.isEmpty()) { RecurringTemplateEditorDialog.validation(state, "Pick or enter the named supplier / payee."); return; }

        Template target = original == null ? null : copyTemplate(original);
        boolean editing = target != null;
        if (!editing) target = new Template(java.util.UUID.randomUUID().toString());
        String old = snapshot(target);
        target.title = title;
        target.categoryKey = category.key;
        target.category = category.key;
        target.payee = payee;
        target.guide = guide;
        target.guideNote = guideNote;
        target.frequency = String.valueOf(state.frequency.getSelectedItem());
        target.firstDue = state.firstDue.getText().toString();
        if (!editing || !original.firstDue.equals(target.firstDue)) {
            target.nextDate = target.firstDue;
            target.nextIso = firstDue.toString();
            target.nextMonth = firstDue.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH));
            target.next = "NEXT " + firstDue.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)).toUpperCase(Locale.ROOT);
        }
        target.dueDay = ordinal(firstDue.getDayOfMonth());
        target.endDate = state.ends ? state.endDate.getText().toString() : "None";
        target.recorderCapacity = recorderCapacity;
        target.allocation = String.valueOf(state.allocation.getSelectedItem());
        target.evidence = state.evidence;
        if (state.stagedContract != null) target.contract = state.stagedContract;
        target.authorisationRef = authorisationRef;
        target.icon = iconForCategory(category.key);
        target.sandy = isSandyCategory(category.key);
        boolean changed = !editing || !old.equals(snapshot(target));
        if (changed) {
            String actor = capacityLabel(com.afrinuts.farmos.utils.AccessMap.financeCapacity(new com.afrinuts.farmos.utils.SessionManager(h).getUserRole(), new com.afrinuts.farmos.utils.SessionManager(h).getBusinessRoles()));
            String when = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH));
            target.history.add((editing ? "Edited" : "Created") + " · " + actor + " · " + when + " · recorder role " + capacityLabel(target.recorderCapacity));
        }
        if (!roleHasHolder) android.widget.Toast.makeText(h, "No active " + capacityLabel(recorderCapacity) + " account yet — drafts will wait in chief Needs attention until the role is filled.", android.widget.Toast.LENGTH_LONG).show();
        if (!changed) {
            state.saved = true;
            dialog.dismiss();
            return;
        }
        Template saveTarget = target;
        String actorUid = new com.afrinuts.farmos.utils.SessionManager(h).getUserUid();
        long now = System.currentTimeMillis();
        com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity entity = toEntity(saveTarget, h.farm, actorUid, now);
        java.util.Map<String, Object> payload = templatePayload(entity);
        java.util.Map<String, Object> audit = new java.util.HashMap<>();
        String auditId = java.util.UUID.randomUUID().toString();
        audit.put("id", auditId); audit.put("templateId", entity.id); audit.put("farmId", entity.farmId);
        audit.put("changedByUid", actorUid); audit.put("changedAt", now); audit.put("oldValue", editing ? old : "");
        audit.put("newValue", snapshot(saveTarget)); audit.put("recorderCapacityBefore", editing ? original.recorderCapacity : "");
        audit.put("recorderCapacityAfter", saveTarget.recorderCapacity);
        state.saving = true;
        state.saveButton.setEnabled(false);
        state.saveButton.setText("Saving…");
        state.cancelButton.setEnabled(false);
        new Thread(() -> {
            try {
                com.google.firebase.firestore.FirebaseFirestore fs = com.google.firebase.firestore.FirebaseFirestore.getInstance();
                String farm = String.valueOf(h.farm);
                com.google.firebase.firestore.WriteBatch batch = fs.batch();
                batch.set(fs.collection("farms").document(farm).collection("recurring_expenses").document(entity.id), payload);
                batch.set(fs.collection("farms").document(farm).collection("recurring_template_audit").document(auditId), audit);
                com.google.android.gms.tasks.Tasks.await(batch.commit(), 30, java.util.concurrent.TimeUnit.SECONDS);
                com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h).recurringTemplateDao().save(entity);
                h.runOnUiThread(() -> {
                    if (h.isFinishing()) return;
                    selectedId = saveTarget.key;
                    h.recurringTemplateDetailOpen = editing;
                    h.recurringEditorOpen=false;
                    state.saved = true;
                    dialog.dismiss();
                    h.render();
                });
            } catch (Exception error) {
                h.runOnUiThread(() -> {
                    state.saving = false;
                    state.saveButton.setEnabled(true);
                    state.saveButton.setText("Save template");
                    state.cancelButton.setEnabled(true);
                    RecurringTemplateEditorDialog.serverFailure(state, RecurringTemplateEditorDialog.failureMessage(error, false));
                });
            }
        }, "recurring-template-save").start();
    }

    private static String recorderPositionForDue(RecurringTemplateEditorDialog.EditorState state){int pos=state.recorder.getSelectedItemPosition();return pos>0&&pos-1<state.eligibleRecorderCapacities.size()?capacityLabel(state.eligibleRecorderCapacities.get(pos-1)):"selected recorder role";}

    static String templateFailureMessage(Throwable error, boolean change) {
        return RecurringTemplateEditorDialog.failureMessage(error, change);
    }

    static String snapshot(Template t) {
        return t.title + "|" + t.categoryKey + "|" + t.payee + "|" + t.guide + "|" + t.guideNote + "|" + t.frequency + "|" + t.firstDue + "|" + t.endDate + "|" + t.recorderCapacity + "|" + t.allocation + "|" + t.evidence + "|" + t.contract + "|" + t.authorisationRef;
    }

    static com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity toEntity(Template t, long farm, String actorUid, long now) {
        com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity row = new com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity();
        row.id = t.key; row.farmId = farm; row.title = t.title; row.categoryKey = t.categoryKey; row.payeeName = t.payee;
        row.guideAmount = t.guide; row.guideNote = t.guideNote == null ? "" : t.guideNote; row.frequency = t.frequency;
        row.firstDueDate = dateIso(t.firstDue); row.nextDueDate = t.nextIso == null ? "" : t.nextIso;
        row.endDate = "None".equals(t.endDate) ? "" : dateIso(t.endDate); row.recorderCapacity = t.recorderCapacity;
        row.allocation = t.allocation; row.evidenceRequired = t.evidence; row.contractAttachment = t.contract;
        row.authorisationRef = t.authorisationRef; row.status = t.status; row.historyJson = new com.google.gson.Gson().toJson(t.history);
        row.lastDraftDueDate = t.lastDraftDueDate == null ? "" : t.lastDraftDueDate; row.createdAt = t.createdAt == 0 ? now : t.createdAt;
        row.updatedAt = now; row.createdByUid = t.createdByUid == null || t.createdByUid.isEmpty() ? actorUid : t.createdByUid;
        row.updatedByUid = actorUid; row.synced = true; return row;
    }

    static java.util.Map<String, Object> templatePayload(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity row) {
        java.util.Map<String, Object> data = new java.util.HashMap<>();
        data.put("id", row.id); data.put("farmId", row.farmId); data.put("title", row.title); data.put("categoryKey", row.categoryKey);
        data.put("payeeName", row.payeeName); data.put("guideAmount", row.guideAmount); data.put("guideNote", row.guideNote);
        data.put("frequency", row.frequency); data.put("firstDueDate", row.firstDueDate); data.put("nextDueDate", row.nextDueDate);
        data.put("endDate", row.endDate); data.put("recorderCapacity", row.recorderCapacity); data.put("allocation", row.allocation);
        data.put("evidenceRequired", row.evidenceRequired); data.put("contractAttachment", row.contractAttachment);
        data.put("authorisationRef", row.authorisationRef); data.put("status", row.status);
        java.lang.reflect.Type type = new com.google.gson.reflect.TypeToken<List<String>>() {}.getType();
        List<String> history = new com.google.gson.Gson().fromJson(row.historyJson, type);
        data.put("history", history == null ? Collections.emptyList() : history); data.put("lastDraftDueDate", row.lastDraftDueDate);
        data.put("createdAt", row.createdAt); data.put("updatedAt", row.updatedAt); data.put("createdByUid", row.createdByUid);
        data.put("updatedByUid", row.updatedByUid); return data;
    }

    private static Template fromEntity(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity row,ExpenseCategoryEntity category) {
        Template t = new Template(row.id); t.title = row.title; t.categoryKey = row.categoryKey; t.category = row.categoryKey; t.categoryLabel=ExpensePolicy.label(row.categoryKey,category);
        t.payee = row.payeeName; t.recorderCapacity = row.recorderCapacity; t.scopeValid=RecurringRecorderRoles.isChief(row.recorderCapacity)||category!=null&&RecurringRecorderRoles.forCategory(category).contains(row.recorderCapacity); t.guide = row.guideAmount; t.guideNote = row.guideNote;
        t.frequency = row.frequency; t.firstDue = displayDate(LocalDate.parse(row.firstDueDate));
        LocalDate nextDue = RecurringDraftEngine.nextDueDate(row);
        t.nextIso = nextDue == null ? row.nextDueDate : nextDue.toString();
        t.nextDate = t.nextIso.isEmpty() ? "" : displayDate(LocalDate.parse(t.nextIso));
        t.next = t.nextIso.isEmpty() ? "" : (LocalDate.parse(t.nextIso).isAfter(LocalDate.now())?"NEXT ":"DUE ") + LocalDate.parse(t.nextIso).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)).toUpperCase(Locale.ROOT);
        t.dueDay = t.nextIso.isEmpty() ? "" : ordinal(LocalDate.parse(t.nextIso).getDayOfMonth());
        t.nextMonth = t.nextIso.isEmpty() ? "" : LocalDate.parse(t.nextIso).format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH));
        t.endDate = row.endDate.isEmpty() ? "None" : displayDate(LocalDate.parse(row.endDate)); t.authorisationRef = row.authorisationRef;
        t.contract = row.contractAttachment; t.allocation = row.allocation; t.evidence = row.evidenceRequired; t.status = row.status;
        t.createdAt = row.createdAt; t.lastDraftDueDate = row.lastDraftDueDate; t.createdByUid = row.createdByUid; if("ENDED".equals(row.status)&&row.updatedAt>0)t.endedDate=java.time.Instant.ofEpochMilli(row.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH)).toUpperCase(Locale.ROOT);
        try { java.lang.reflect.Type type = new com.google.gson.reflect.TypeToken<List<String>>() {}.getType(); List<String> values = new com.google.gson.Gson().fromJson(row.historyJson, type); if (values != null) t.history.addAll(values); } catch (Exception ignored) { }
        t.icon = iconForCategory(row.categoryKey); t.sandy = isSandyCategory(row.categoryKey); return t;
    }

    private static String dateIso(String value) {
        if (value == null || value.trim().isEmpty()) return "";
        try { return parseDate(value).toString(); } catch (Exception ignored) { return ""; }
    }

    static Template copyTemplate(Template source) {
        Template copy=new Template(source.key);copy.title=source.title;copy.category=source.category;copy.categoryKey=source.categoryKey;copy.categoryLabel=source.categoryLabel;copy.payee=source.payee;copy.recorderCapacity=source.recorderCapacity;copy.guide=source.guide;copy.frequency=source.frequency;copy.next=source.next;copy.nextDate=source.nextDate;copy.dueDay=source.dueDay;copy.firstDue=source.firstDue;copy.endDate=source.endDate;copy.guideNote=source.guideNote;copy.endedDate=source.endedDate;copy.authorisationRef=source.authorisationRef;copy.evidence=source.evidence;copy.sandy=source.sandy;copy.icon=source.icon;copy.status=source.status;copy.nextIso=source.nextIso;copy.nextMonth=source.nextMonth;copy.contract=source.contract;copy.allocation=source.allocation;copy.createdAt=source.createdAt;copy.createdByUid=source.createdByUid;copy.lastDraftDueDate=source.lastDraftDueDate;copy.history.addAll(source.history);return copy;
    }

    static List<String> categoryLabels(List<ExpenseCategoryEntity> categories, String selectedKey) {
        List<String> labels = new ArrayList<>();
        labels.add("Pick a category");
        for (ExpenseCategoryEntity category : categories) labels.add(category.name);
        return labels;
    }

    static ExpenseCategoryEntity categoryAt(RecurringTemplateEditorDialog.EditorState state, int position) {
        int index = position - 1;
        return index >= 0 && index < state.categories.size() ? state.categories.get(index) : null;
    }

    static List<String> eligibleRecorderCapacities(ExpenseCategoryEntity category) {
        return RecurringRecorderRoles.forCategory(category);
    }

    static List<String> recorderLabels(List<String> capacities) {
        List<String> labels = new ArrayList<>();
        labels.add("Pick the recorder role");
        for (String capacity : capacities) labels.add(capacityLabel(capacity));
        return labels;
    }

    static int indexOfCapacity(List<String> capacities, String capacity) { return capacities.indexOf(capacity); }
    static boolean isChiefCapacity(String capacity) { return RecurringRecorderRoles.isChief(capacity); }

    static String recorderHelper(ExpenseCategoryEntity category) {
        return RecurringRecorderRoles.helper(category);
    }

    static String capacityLabel(String capacity) {
        return RecurringRecorderRoles.label(capacity);
    }

    static String selectedRecorderCapacity(RecurringTemplateEditorDialog.EditorState state) {
        int position = state.recorder.getSelectedItemPosition();
        return position > 0 && position - 1 < state.eligibleRecorderCapacities.size() ? state.eligibleRecorderCapacities.get(position - 1) : "";
    }

    static int findSupplierIndex(List<SupplierEntity> suppliers, String name) {
        for (int i = 0; i < suppliers.size(); i++) {
            String supplierName = suppliers.get(i).getName();
            if (supplierName != null && supplierName.equalsIgnoreCase(name)) return i;
        }
        return -1;
    }

    static EditText formInput(FinanceHubActivity h, LinearLayout body, String label, String value, String hint, boolean number) {
        formLabel(h, body, label);
        EditText input = new EditText(h);
        input.setSingleLine(!"Guide note (optional)".equals(label));
        if ("Guide note (optional)".equals(label)) { input.setSingleLine(false); input.setMinLines(2); input.setGravity(Gravity.TOP | Gravity.LEFT); }
        input.setText(value == null ? "" : value);
        input.setHint(hint);
        input.setTextSize(15);
        input.setTextColor(FinanceHubState.INK);
        input.setHintTextColor(0xff8d877d);
        input.setPadding(h.dp(14), h.dp(10), h.dp(14), h.dp(10));
        input.setBackground(outline(h, SAND, BORDER, 18));
        input.setInputType(number ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.addView(input, top(h, 6));
        return input;
    }

    static TextView dateField(FinanceHubActivity h, LinearLayout body, String label, String value) {
        return dateField(h,body,label,value,date->{});
    }
    static TextView dateField(FinanceHubActivity h, LinearLayout body, String label, String value,java.util.function.Consumer<LocalDate> onChanged) {
        formLabel(h, body, label);
        TextView field = h.label(value, 15, FinanceHubState.INK, false);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(h.dp(14), 0, h.dp(14), 0);
        field.setMinHeight(h.dp(56));
        field.setBackground(outline(h, SAND, BORDER, 18));
        body.addView(field, top(h, 6));
        field.setOnClickListener(v -> {
            LocalDate date = parseDate(field.getText().toString());
            new DatePickerDialog(h, (picker, year, month, day) -> {LocalDate selected=LocalDate.of(year,month+1,day);field.setText(displayDate(selected));onChanged.accept(selected);}, date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth()).show();
        });
        return field;
    }

    static LinearLayout toggleRow(FinanceHubActivity h,LinearLayout body,String label,String sub,boolean initial,java.util.function.Consumer<Boolean> onChange){
        FinanceUi.FinanceToggleRow canonical=h.toggleRow(label,sub);canonical.control.setChecked(initial);canonical.control.setOnCheckedChangeListener((button,checked)->{canonical.explanation.setText(label.equals("This template ends")?(checked?"On — last draft on or before the date below":"Off — no end date"):(checked?"On — evidence at any amount":"Off — by the normal receipt threshold"));onChange.accept(checked);});canonical.view.setOnClickListener(v->{if(canonical.control.isEnabled())canonical.control.setChecked(!canonical.control.isChecked());});body.addView(canonical.view,top(h,12));return canonical.view;
    }

    static void setToggle(LinearLayout row,boolean checked){if(row!=null&&row.getChildCount()>0&&row.getChildAt(0) instanceof androidx.appcompat.widget.SwitchCompat)((androidx.appcompat.widget.SwitchCompat)row.getChildAt(0)).setChecked(checked);}

    static void formLabel(FinanceHubActivity h, LinearLayout body, String text) {
        body.addView(h.label(text, 15, FinanceHubState.MUTED, true), top(h, 12));
    }

    static TextView helper(FinanceHubActivity h, LinearLayout body, String text) {
        TextView help = h.label(text, 13, MUTED, false);
        body.addView(help, top(h, 5));
        return help;
    }

    static void formNotice(FinanceHubActivity h, LinearLayout body, String text) {
        TextView note = h.label(text, 14, FinanceHubState.MUTED, true);
        note.setPadding(h.dp(14), h.dp(12), h.dp(14), h.dp(12));
        note.setBackground(outline(h, SAND, BORDER, 20));
        body.addView(note, top(h, 12));
    }

    private static LocalDate parseDate(String value) {
        try { return LocalDate.parse(value, DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH)); }
        catch (Exception ignored) { return LocalDate.now(); }
    }

    static String displayDate(LocalDate date) { return date.format(DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH)); }

    private static String ordinal(int day) {
        if (day % 100 >= 11 && day % 100 <= 13) return day + "th";
        switch (day % 10) { case 1: return day + "st"; case 2: return day + "nd"; case 3: return day + "rd"; default: return day + "th"; }
    }

    static int iconForCategory(String key) {
        if (key.contains("SALAR")) return com.afrinuts.farmos.R.drawable.ic_person;
        if (key.contains("PHONE") || key.contains("INTERNET")) return com.afrinuts.farmos.R.drawable.ic_phone;
        if (key.contains("RENT")) return com.afrinuts.farmos.R.drawable.ic_nav_home;
        if (key.contains("SECURITY")) return com.afrinuts.farmos.R.drawable.ic_shield;
        return com.afrinuts.farmos.R.drawable.ic_photo_expense;
    }

    static boolean isSandyCategory(String key) { return key.contains("PHONE") || key.contains("SECURITY") || key.contains("FUEL"); }

    private static LinearLayout heading(FinanceHubActivity h, LinearLayout root, String title, String subtitle) {
        LinearLayout heading = new LinearLayout(h);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = h.dp(18);
        root.addView(heading, lp);
        TextView headingTitle=h.label(title,19,FinanceHubState.INK,true);headingTitle.setMinWidth(0);headingTitle.setMaxLines(2);LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(0,-2,1);titleLp.rightMargin=h.dp(8);heading.addView(headingTitle,titleLp);
        TextView headingSubtitle=h.label(subtitle,13,MUTED,true);headingSubtitle.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);headingSubtitle.setMaxLines(2);heading.addView(headingSubtitle,new LinearLayout.LayoutParams(-2,-2));
        return heading;
    }

    private static LinearLayout summary(FinanceHubActivity h, String label, String value, String detail, boolean primary) {
        LinearLayout card = new LinearLayout(h);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(h.dp(16), h.dp(16), h.dp(14), h.dp(14));
        card.setBackground(h.bg(primary ? GREEN : Color.WHITE, 24));
        if (!primary) stroke(h, card, BORDER);
        card.addView(h.label(label, 15, primary ? 0xffdcefe4 : MUTED, true));
        TextView number = h.label(value, 30, primary ? Color.WHITE : FinanceHubState.INK, true);
        card.addView(number, top(h, 4));
        TextView sub = h.label(detail, 14, primary ? 0xffdcefe4 : MUTED, false);sub.setMaxLines(2);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(sub, top(h, 3));
        return card;
    }

    private static LinearLayout notice(FinanceHubActivity h, String text) {
        LinearLayout box = new LinearLayout(h);
        box.setGravity(Gravity.TOP);
        box.setPadding(h.dp(16), h.dp(16), h.dp(16), h.dp(16));
        box.setBackground(h.bg(PALE_GREEN, 22));
        stroke(h, box, 0xffb8d9c5);
        TextView check = h.label("✓", 20, GREEN, true);
        box.addView(check, new LinearLayout.LayoutParams(h.dp(28), -2));
        TextView copy = h.label(text, 15, 0xff075d36, true);
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, -2, 1);
        copyLp.leftMargin = h.dp(8);
        box.addView(copy, copyLp);
        return box;
    }

    private static void addSection(FinanceHubActivity h, LinearLayout root, String title, List<Template> templates) {
        if(templates.isEmpty())return;
        boolean endedCollapsed="ENDED".equals(title)&&hasTemplateRows(root);
        TextView label = h.label("ENDED".equals(title)?title+" · "+templates.size()+(endedCollapsed?"  ▸":"  ▾"):title, 13, MUTED, true);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, -2);
        labelLp.topMargin = h.dp(18);
        root.addView(label, labelLp);
        if ("ENDED".equals(title)) {
            label.setTag(Boolean.valueOf(endedCollapsed));
            label.setOnClickListener(v -> {
                boolean collapsed=Boolean.TRUE.equals(label.getTag());
                label.setTag(Boolean.valueOf(!collapsed));
                label.setText("ENDED · "+templates.size()+(collapsed?"  ▾":"  ▸"));
                for (int i = 0; i < root.getChildCount(); i++) {
                    View child = root.getChildAt(i);
                    if (child.getTag() != null && "ended-templates".equals(child.getTag())) child.setVisibility(collapsed ? View.VISIBLE : View.GONE);
                }
            });
        }
        LinearLayout section = new LinearLayout(h);
        section.setOrientation(LinearLayout.VERTICAL);
        if ("ENDED".equals(title)) section.setTag("ended-templates");
        root.addView(section);
        for (Template t : templates) addTemplate(h, section, t);
        if (endedCollapsed) section.setVisibility(View.GONE);
    }

    private static boolean hasTemplateRows(LinearLayout root){for(int i=0;i<root.getChildCount();i++){View child=root.getChildAt(i);if(child instanceof LinearLayout){LinearLayout group=(LinearLayout)child;for(int j=0;j<group.getChildCount();j++)if("template-row".equals(group.getChildAt(j).getTag()))return true;}}return false;}

    private static void addTemplate(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout row = new LinearLayout(h);
        row.setTag("template-row");
        row.setGravity(Gravity.TOP);
        row.setPadding(h.dp(14), h.dp(16), h.dp(12), h.dp(16));
        row.setBackground(h.bg(Color.WHITE, 24));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = h.dp(10);
        root.addView(row, rowLp);

        ImageView icon = new ImageView(h);
        icon.setImageResource(t.icon);
        icon.setColorFilter(t.sandy ? 0xff80601d : GREEN);
        icon.setBackground(h.bg(t.sandy ? 0xfff3ead8 : PALE_GREEN, 18));
        icon.setPadding(h.dp(12), h.dp(12), h.dp(12), h.dp(12));
        row.addView(icon, new LinearLayout.LayoutParams(h.dp(48), h.dp(48)));

        LinearLayout copy = new LinearLayout(h);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, -2, 1);
        copyLp.leftMargin = h.dp(12);
        row.addView(copy, copyLp);
        TextView name = h.label(t.title, 16, "ACTIVE".equals(t.status) ? FinanceHubState.INK : MUTED, true);
        name.setMaxLines(2);
        copy.addView(name);
        TextView desc = h.label(t.frequency + " · " + t.payee + " · recorder " + capacityLabel(t.recorderCapacity), 13, MUTED, false);
        desc.setMaxLines(3);
        LinearLayout.LayoutParams descLp = top(h, 2);
        copy.addView(desc, descLp);

        LinearLayout amount = new LinearLayout(h);
        amount.setOrientation(LinearLayout.VERTICAL);
        amount.setGravity(Gravity.RIGHT | Gravity.TOP);
        LinearLayout.LayoutParams amountLp = new LinearLayout.LayoutParams(-2, -2);
        amountLp.leftMargin = h.dp(6);
        row.addView(amount, amountLp);
        TextView value = h.label(com.afrinuts.farmos.utils.FinanceDisplay.money(t.guide), 17, "ACTIVE".equals(t.status) ? FinanceHubState.INK : MUTED, true);
        value.setGravity(Gravity.RIGHT);
        value.setMaxLines(1);
        value.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM);
        amount.addView(value);
        TextView guide = h.label("guide", 12, MUTED, false);
        guide.setGravity(Gravity.RIGHT);
        amount.addView(guide);
        String pill = "ACTIVE".equals(t.status) ? activeDatePill(t) : "PAUSED".equals(t.status) ? "PAUSED" : "ENDED " + t.endedDate;
        TextView badge = h.label(pill, 11, "ACTIVE".equals(t.status) ? (t.sandy ? 0xff80601d : 0xff6d675d) : 0xff817b71, true);
        badge.setSingleLine(true);
        badge.setMaxLines(1);
        badge.setEllipsize(null);
        badge.setMaxWidth(h.dp(220));
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(h.dp(9), h.dp(4), h.dp(9), h.dp(4));
        badge.setBackground(h.bg("ACTIVE".equals(t.status) && t.sandy ? 0xfff3ead8 : 0xffefebe2, 18));
        LinearLayout.LayoutParams badgeLp = top(h, 4);
        badgeLp.gravity = Gravity.RIGHT;
        amount.addView(badge, badgeLp);

        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> new Thread(()->{com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity entity=com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h).recurringTemplateDao().get(h.farm,t.key);if(entity!=null)h.runOnUiThread(()->openObligation(h,entity));else h.runOnUiThread(()->{selectedId=t.key;h.recurringDetailFromHome=false;h.recurringTemplateDetailOpen=true;h.render();});}).start());
    }

    private static String activeDatePill(Template t){try{LocalDate date=LocalDate.parse(t.nextIso);return (date.isAfter(LocalDate.now())?"NEXT ":"DUE ")+date.format(DateTimeFormatter.ofPattern("d MMM",Locale.ENGLISH)).toUpperCase(Locale.ROOT);}catch(Exception ignored){return t.next;}}

    private static void addHero(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout hero = surface(h, root, 14, 18);
        LinearLayout heroTop = new LinearLayout(h);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(heroTop);
        ImageView icon = new ImageView(h);
        icon.setImageResource(t.icon);
        icon.setColorFilter(t.sandy ? 0xff80601d : GREEN);
        icon.setBackground(h.bg(t.sandy ? 0xfff3ead8 : PALE_GREEN, 30));
        icon.setPadding(h.dp(13), h.dp(13), h.dp(13), h.dp(13));
        heroTop.addView(icon, new LinearLayout.LayoutParams(h.dp(54), h.dp(54)));
        LinearLayout labels = new LinearLayout(h);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(0, -2, 1);
        labelsLp.leftMargin = h.dp(14);
        heroTop.addView(labels, labelsLp);
        labels.addView(h.label(t.title, 20, FinanceHubState.INK, true));
        labels.addView(h.label(categoryName(t) + " · " + t.payee, 14, MUTED, false));
        LinearLayout pills = new LinearLayout(h);
        pills.setGravity(Gravity.LEFT);
        LinearLayout.LayoutParams pillsLp = top(h, 12);
        hero.addView(pills, pillsLp);
        addPill(h, pills, t.status, "ACTIVE".equals(t.status) ? PALE_GREEN : 0xffefebe2, "ACTIVE".equals(t.status) ? 0xff075d36 : MUTED);
        addPill(h, pills, t.frequency, Color.WHITE, FinanceHubState.INK);
        if (t.evidence) {
            LinearLayout evidenceRow = new LinearLayout(h);
            evidenceRow.setGravity(Gravity.LEFT);
            hero.addView(evidenceRow, top(h, 6));
            addPill(h, evidenceRow, "Evidence required", 0xfff3ead8, FinanceHubState.INK);
        }
    }

    private static void addStats(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout row = new LinearLayout(h);
        LinearLayout.LayoutParams rowLp = top(h, 12);
        root.addView(row, rowLp);
        row.addView(stat(h, "Guide · FCFA", com.afrinuts.farmos.utils.FinanceDisplay.money(t.guide), true), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, -2, 1);
        nextLp.leftMargin = h.dp(8);
        row.addView(stat(h, "Next due", "ACTIVE".equals(t.status)?t.nextDate:"—", false), nextLp);
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(0, -2, 1);
        endLp.leftMargin = h.dp(8);
        row.addView(stat(h, "Last draft ≤", t.endDate.equals("None") ? "None" : LocalDate.parse(dateIso(t.endDate)).format(DateTimeFormatter.ofPattern("d MMM yy",Locale.ENGLISH)), false), endLp);
    }

    private static LinearLayout stat(FinanceHubActivity h, String label, String value, boolean primary) {
        LinearLayout box = new LinearLayout(h);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(h.dp(10), h.dp(10), h.dp(8), h.dp(8));
        box.setBackground(h.bg(primary ? GREEN : Color.WHITE, 20));
        if (!primary) stroke(h, box, BORDER);
        box.addView(h.label(label, 12, primary ? 0xffdcefe4 : MUTED, true));
        TextView amount=h.label(value, 15, primary ? Color.WHITE : FinanceHubState.INK, true);amount.setMaxLines(2);amount.setEllipsize(android.text.TextUtils.TruncateAt.END);box.addView(amount, top(h, 3));
        return box;
    }

    private static void addDetails(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout card = surface(h, root, 12, 16);
        card.addView(h.label("Details", 18, FinanceHubState.INK, true));
        detailRow(h, card, "Category", categoryName(t), true);
        detailRow(h, card, "Payee", t.payee, true);
        detailRow(h, card, "Guide amount", com.afrinuts.farmos.utils.FinanceDisplay.money(t.guide) + " FCFA guide", true);
        detailRow(h, card, "Guide note", t.guideNote, true);
        detailRow(h, card, "Frequency", t.frequency + " · due on the " + t.dueDay, true);
        detailRow(h, card, "First due (anchor)", t.firstDue, true);
        detailRow(h, card, "Ends", "None".equals(t.endDate) ? "No end date — runs until paused or ended" : "Last draft on or before " + t.endDate, true);
        detailRow(h, card, "Next due date", t.nextDate, true);
        detailRow(h, card, "Recorder role", capacityLabel(t.recorderCapacity), true);
        detailRow(h, card, "Allocation", t.allocation, true);
        detailRow(h, card, "Evidence required", t.evidence ? "Yes — at any amount" : "By the normal receipt threshold", true);
        detailRow(h, card, "Contract", t.contract.isEmpty() ? "No contract attached" : "Contract filename noted: " + t.contract + " — file not stored yet", true);
        detailRow(h, card, "Authorisation reference", t.authorisationRef.isEmpty() ? "No authorisation reference" : t.authorisationRef, false);
    }

    private static void addDrafts(FinanceHubActivity h,LinearLayout root,Template t,List<ExpenseRecordEntity> drafts){
        LinearLayout card=surface(h,root,12,16);LinearLayout header=new LinearLayout(h);header.setGravity(Gravity.CENTER_VERTICAL);card.addView(header);header.addView(h.label("Drafts created",17,FinanceHubState.INK,true),new LinearLayout.LayoutParams(0,-2,1));header.addView(h.label("Tap opens the expense",12,MUTED,true));
        if(drafts.isEmpty()){LocalDate due=null;try{due=LocalDate.parse(t.nextIso);}catch(Exception ignored){}String emptyCopy=due!=null&&!due.isAfter(LocalDate.now())?"No draft created yet — the "+RecurringRecorderRoles.label(t.recorderCapacity)+" opens the due draft from their Expenses home.":"No draft created yet. The next draft is due "+(due==null?t.nextDate:due.format(DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH)))+".";card.addView(h.label(emptyCopy,14,MUTED,false),top(h,10));return;}
        for(int i=0;i<drafts.size();i++){ExpenseRecordEntity draft=drafts.get(i);LinearLayout line=new LinearLayout(h);line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(0,h.dp(10),0,h.dp(10));card.addView(line);LinearLayout left=new LinearLayout(h);left.setOrientation(LinearLayout.VERTICAL);line.addView(left,new LinearLayout.LayoutParams(0,-2,1));left.addView(h.label(formatStoredDate(draft.incurredDate),14,MUTED,true));String state="DRAFT".equals(draft.state)?"Draft":"SUBMITTED".equals(draft.state)?"Waiting chief":"APPROVED".equals(draft.state)?(!draft.paymentValueDate.isEmpty()?"Paid":"Approved · unpaid"):"RETURNED".equals(draft.state)?"Returned":"REJECTED".equals(draft.state)?"Rejected":draft.state.substring(0,1)+draft.state.substring(1).toLowerCase(Locale.ROOT);TextView pill=h.label(state,11,"Paid".equals(state)?GREEN:0xff80601d,true);pill.setBackground(h.bg("Paid".equals(state)?PALE_GREEN:0xfff3ead8,16));pill.setPadding(h.dp(8),h.dp(4),h.dp(8),h.dp(4));left.addView(pill,top(h,4));TextView amount=h.label(com.afrinuts.farmos.utils.FinanceDisplay.money(draft.amountTtc)+" FCFA",15,FinanceHubState.INK,true);amount.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);line.addView(amount,new LinearLayout.LayoutParams(-2,-2));line.setOnClickListener(v->ExpensesScreen.openDetail(h,draft));if(i<drafts.size()-1){View divider=new View(h);divider.setBackgroundColor(BORDER);card.addView(divider,new LinearLayout.LayoutParams(-1,h.dp(1)));}}
    }

    private static String formatStoredDate(String value){try{return LocalDate.parse(value).format(DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH));}catch(Exception ignored){return value==null?"":value;}}

    private static void addHistory(FinanceHubActivity h,LinearLayout root,Template t){LinearLayout card=surface(h,root,12,16);card.addView(h.label("History",17,FinanceHubState.INK,true));if(t.history.isEmpty()){card.addView(h.label("No history recorded yet.",14,MUTED,false),top(h,8));return;}for(int i=t.history.size()-1;i>=0;i--)detailRow(h,card,t.history.get(i),"",i>0);}

    private static void addActions(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout first=new LinearLayout(h);root.addView(first,top(h,12));
        boolean canCreate=false;try{LocalDate next=LocalDate.parse(t.nextIso);canCreate=!"OWNER".equals(h.capacity)&&h.capacity.equals(t.recorderCapacity)&&"ACTIVE".equals(t.status)&&!next.isAfter(LocalDate.now())&&("None".equals(t.endDate)||!next.isAfter(parseDate(t.endDate)));}catch(Exception ignored){}
        if("ACTIVE".equals(t.status)&&canCreate)buttonPair(h,first,"Create draft now",false,()->createDraft(h,t),"Edit template",true,()->openEditor(h,t));
        else if("ACTIVE".equals(t.status))buttonPair(h,first,"Edit template",true,()->openEditor(h,t),"",false,()->{});
        else buttonPair(h,first,"Edit template",true,()->openEditor(h,t),"",false,()->{});
    }

    private static void createDraft(FinanceHubActivity h, Template t) {
        com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity entity = new com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity();
        entity.id = t.key; entity.farmId = h.farm; entity.recorderCapacity = t.recorderCapacity;
        RecurringDraftEngine.open(h, entity, true);
    }

    static void openObligation(FinanceHubActivity h, com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity entity) {
        boolean holder=!"OWNER".equals(h.capacity)&&h.capacity.equals(entity.recorderCapacity);
        boolean due=RecurringDraftEngine.dueDate(entity,LocalDate.now())!=null;
        if(holder&&!due){selectedId=entity.id;h.recurringDetailFromHome=false;h.recurringTemplatesOpen=true;h.recurringTemplateDetailOpen=true;h.render();return;}
        if (!holder && isChiefOrOwner(h)) {
            selectedId = entity.id;
            h.recurringDetailFromHome=true;
            h.recurringTemplatesOpen = true;
            h.recurringTemplateDetailOpen = true;
            h.render();
        } else if(holder) {
            RecurringDraftEngine.open(h, entity, true);
        } else {
            android.widget.Toast.makeText(h,"This recurring obligation belongs to the "+RecurringRecorderRoles.label(entity.recorderCapacity)+" role. It is not available in this session.",android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private static void confirmPause(FinanceHubActivity h, Template t) {
        confirm(h, "Pause " + t.title + "? No new drafts will be created while it is paused. Drafts already created stay until submitted or discarded.", "Pause template", () -> setTemplateStatus(h, t, "PAUSED", "Paused"));
    }

    private static void confirmResume(FinanceHubActivity h, Template t) {
        confirm(h, "Resume " + t.title + "? Drafts restart from the next due date after today. Due dates missed while paused are not created.", "Resume template", () -> setTemplateStatus(h, t, "ACTIVE", "Resumed"));
    }

    private static void confirmEnd(FinanceHubActivity h, Template t) {
        AlertDialog dialog = new AlertDialog.Builder(h).create();
        LinearLayout sheet = new LinearLayout(h);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(h.dp(22), h.dp(22), h.dp(22), h.dp(18));
        sheet.setBackground(outline(h, Color.WHITE, BORDER, 28));
        sheet.addView(h.label("End template", 22, FinanceHubState.INK, true));
        TextView copy = h.label("End " + t.title + "? No draft will ever be created from it again. Its drafts, expenses and history stay. This cannot be undone — create a new template to start again.", 16, MUTED, false);
        sheet.addView(copy, top(h, 12));
        EditText reason = new EditText(h);
        reason.setHint("Reason for ending");
        reason.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        reason.setTextSize(15);
        reason.setMinLines(2);
        reason.setMaxLines(4);
        reason.setGravity(Gravity.TOP | Gravity.START);
        reason.setPadding(h.dp(14), h.dp(12), h.dp(14), h.dp(12));
        reason.setBackground(outline(h, SAND, BORDER, 16));
        sheet.addView(reason, top(h, 16));
        LinearLayout actions = new LinearLayout(h);
        sheet.addView(actions, top(h, 18));
        TextView cancel = dialogAction(h, "Cancel", BUTTON_SAND, FinanceHubState.INK);
        actions.addView(cancel, new LinearLayout.LayoutParams(0, h.dp(56), 1));
        TextView end = dialogAction(h, "End template", 0xfff5dfd9, 0xffb3402a);
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(0, h.dp(56), 1);
        endLp.leftMargin = h.dp(12);
        actions.addView(end, endLp);
        dialog.setView(sheet, 0, 0, 0, 0);
        cancel.setOnClickListener(v -> dialog.dismiss());
        end.setOnClickListener(v -> {
            String value = reason.getText().toString().trim();
            if (value.isEmpty()) { reason.setError("Enter a reason for ending this template."); reason.requestFocus(); return; }
            dialog.dismiss();
            setTemplateStatus(h, t, "ENDED", "Ended · " + value);
        });
        dialog.setOnShowListener(d -> {
            android.view.Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.setDimAmount(0.48f);
                window.setLayout(h.getResources().getDisplayMetrics().widthPixels - h.dp(40), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
    }

    private static void setTemplateStatus(FinanceHubActivity h, Template original, String status, String event) {
        Template target = copyTemplate(original);
        target.status = status;
        LocalDate today = LocalDate.now();
        String actorUid = new com.afrinuts.farmos.utils.SessionManager(h).getUserUid();
        String actor = capacityLabel(h.capacity);
        String when = today.format(DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH));
        if ("ENDED".equals(status)) target.endedDate = today.format(DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH)).toUpperCase(Locale.ROOT);
        if ("ACTIVE".equals(status)) {
            try {
                LocalDate next = LocalDate.parse(target.nextIso);
                while (!next.isAfter(today)) next = advanceDue(next, target.frequency);
                target.nextIso = next.toString(); target.nextDate = displayDate(next);
                target.next = "NEXT " + next.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)).toUpperCase(Locale.ROOT);
                target.nextMonth = next.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH));
            } catch (Exception ignored) { }
        }
        target.history.add(event.split(" · ", 2)[0] + " · " + actor + " · " + when + (event.contains(" · ") ? " · " + event.substring(event.indexOf(" · ") + 3) : ""));
        if (target.createdAt <= 0) {
            replaceTemplate(target);
            h.recurringTemplatesOpen=true;h.recurringTemplateDetailOpen=true;h.render();
            return;
        }
        long now = System.currentTimeMillis();
        com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity entity = toEntity(target, h.farm, actorUid, now);
        String auditId = java.util.UUID.randomUUID().toString();
        java.util.Map<String,Object> audit = new java.util.HashMap<>();
        audit.put("id", auditId); audit.put("templateId", target.key); audit.put("farmId", h.farm);
        audit.put("changedByUid", actorUid); audit.put("changedAt", now); audit.put("oldValue", snapshot(original));
        audit.put("newValue", snapshot(target)); audit.put("recorderCapacityBefore", original.recorderCapacity);
        audit.put("recorderCapacityAfter", target.recorderCapacity);
        new Thread(() -> {
            try {
                com.google.firebase.firestore.FirebaseFirestore fs = com.google.firebase.firestore.FirebaseFirestore.getInstance();
                String farm = String.valueOf(h.farm);
                com.google.firebase.firestore.WriteBatch batch = fs.batch();
                batch.set(fs.collection("farms").document(farm).collection("recurring_expenses").document(target.key), templatePayload(entity));
                batch.set(fs.collection("farms").document(farm).collection("recurring_template_audit").document(auditId), audit);
                com.google.android.gms.tasks.Tasks.await(batch.commit(), 30, java.util.concurrent.TimeUnit.SECONDS);
                com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h).recurringTemplateDao().save(entity);
                h.runOnUiThread(() -> { if (!h.isFinishing()) { replaceTemplate(target);h.recurringTemplatesOpen=true;h.recurringTemplateDetailOpen=true;h.render(); } });
            } catch (Exception error) {
                h.runOnUiThread(() -> android.widget.Toast.makeText(h, templateFailureMessage(error, true), android.widget.Toast.LENGTH_LONG).show());
            }
        }, "recurring-template-status").start();
    }

    private static void replaceTemplate(Template target) { selectedId=target.key; }

    private static LocalDate advanceDue(LocalDate due, String frequency) {
        switch (frequency) {
            case "Weekly": return due.plusWeeks(1);
            case "Every 2 weeks": return due.plusWeeks(2);
            case "Every 2 months": return due.plusMonths(2);
            case "Quarterly": return due.plusMonths(3);
            case "Every 6 months": return due.plusMonths(6);
            case "Yearly": return due.plusYears(1);
            default: return due.plusMonths(1);
        }
    }

    private static void confirm(FinanceHubActivity h, String message, String action, Runnable onConfirm) {
        AlertDialog dialog = new AlertDialog.Builder(h).create();
        LinearLayout sheet = new LinearLayout(h);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(h.dp(22), h.dp(22), h.dp(22), h.dp(18));
        sheet.setBackground(outline(h, Color.WHITE, BORDER, 28));
        TextView title = h.label(action, 22, FinanceHubState.INK, true);
        sheet.addView(title);
        TextView copy = h.label(message, 16, MUTED, false);
        LinearLayout.LayoutParams copyLp = top(h, 12);
        sheet.addView(copy, copyLp);

        LinearLayout actions = new LinearLayout(h);
        LinearLayout.LayoutParams actionsLp = top(h, 20);
        sheet.addView(actions, actionsLp);
        TextView cancel = dialogAction(h, "Cancel", BUTTON_SAND, FinanceHubState.INK);
        actions.addView(cancel, new LinearLayout.LayoutParams(0, h.dp(56), 1));
        TextView confirm = dialogAction(h, action, "End template".equals(action) ? 0xfff5dfd9 : GREEN,
                "End template".equals(action) ? 0xffb3402a : Color.WHITE);
        LinearLayout.LayoutParams confirmLp = new LinearLayout.LayoutParams(0, h.dp(56), 1);
        confirmLp.leftMargin = h.dp(12);
        actions.addView(confirm, confirmLp);
        dialog.setView(sheet, 0, 0, 0, 0);
        cancel.setOnClickListener(v -> dialog.dismiss());
        confirm.setOnClickListener(v -> { dialog.dismiss(); onConfirm.run(); });
        dialog.setOnShowListener(d -> {
            android.view.Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.setDimAmount(0.48f);
                window.setLayout(h.getResources().getDisplayMetrics().widthPixels - h.dp(40), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
    }

    static void showDueChoice(FinanceHubActivity h,com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity template,ExpenseRecordEntity existing){
        LocalDate due=existing==null?RecurringDraftEngine.dueDate(template,LocalDate.now()):parseDate(existing.incurredDate);if(due==null)due=LocalDate.now();AlertDialog dialog=new AlertDialog.Builder(h).create();LinearLayout sheet=new LinearLayout(h);sheet.setOrientation(LinearLayout.VERTICAL);sheet.setPadding(h.dp(22),h.dp(22),h.dp(22),h.dp(18));sheet.setBackground(outline(h,Color.WHITE,BORDER,28));sheet.addView(h.label("A recurring draft is due",21,FinanceHubState.INK,true));sheet.addView(h.label(template.title+" — due "+formatStoredDate(due.toString())+", guide "+com.afrinuts.farmos.utils.FinanceDisplay.money(template.guideAmount)+" FCFA",15,MUTED,false),top(h,10));LinearLayout actions=new LinearLayout(h);actions.setOrientation(LinearLayout.VERTICAL);sheet.addView(actions,top(h,18));TextView open=dialogAction(h,"Open due draft",GREEN,Color.WHITE);actions.addView(open,new LinearLayout.LayoutParams(-1,h.dp(54)));TextView other=dialogAction(h,"Record a different expense",BUTTON_SAND,FinanceHubState.INK);LinearLayout.LayoutParams otherLp=new LinearLayout.LayoutParams(-1,h.dp(54));otherLp.topMargin=h.dp(10);actions.addView(other,otherLp);open.setOnClickListener(v->{dialog.dismiss();if(existing!=null)RecordExpenseDialog.show(h,existing);else RecurringDraftEngine.open(h,template,true);});other.setOnClickListener(v->{dialog.dismiss();RecordExpenseDialog.show(h);});dialog.setView(sheet,0,0,0,0);dialog.setOnShowListener(d->{if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));dialog.getWindow().setLayout(Math.min(h.getResources().getDisplayMetrics().widthPixels-h.dp(32),h.dp(560)),-2);}});dialog.show();
    }

    private static TextView dialogAction(FinanceHubActivity h, String text, int fill, int foreground) {
        TextView button = h.label(text, 15, foreground, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(h.bg(fill, 28));
        return button;
    }


    private static void detailRow(FinanceHubActivity h, LinearLayout card, String label, String value) {
        detailRow(h, card, label, value, true);
    }

    private static void detailRow(FinanceHubActivity h, LinearLayout card, String label, String value, boolean dividerAfter) {
        LinearLayout row = new LinearLayout(h);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, h.dp(10), 0, h.dp(10));
        card.addView(row);
        TextView key = h.label(label, 13, MUTED, false);
        key.setMaxWidth(h.dp(140));
        row.addView(key, new LinearLayout.LayoutParams(h.dp(116), -2));
        TextView val = h.label(value, 14, FinanceHubState.INK, true);
        val.setGravity(Gravity.RIGHT);
        row.addView(val, new LinearLayout.LayoutParams(0, -2, 1));
        if (dividerAfter) {
            View divider = new View(h);
            divider.setBackgroundColor(BORDER);
            card.addView(divider, new LinearLayout.LayoutParams(-1, h.dp(1)));
        }
    }

    static void addPill(FinanceHubActivity h, LinearLayout root, String text, int color, int textColor) {
        TextView pill = h.label(text, 11, textColor, true);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(h.dp(10), h.dp(5), h.dp(10), h.dp(5));
        pill.setBackground(h.bg(color, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = h.dp(7);
        root.addView(pill, lp);
    }

    private static String categoryName(Template template) { return template.categoryLabel==null||template.categoryLabel.trim().isEmpty()?ExpensePolicy.label(template.category):template.categoryLabel; }

    private static LinearLayout surface(FinanceHubActivity h, LinearLayout root, int topMargin, int padding) {
        LinearLayout card = new LinearLayout(h);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(h.dp(padding), h.dp(padding), h.dp(padding), h.dp(padding));
        card.setBackground(h.bg(Color.WHITE, 24));
        stroke(h, card, BORDER);
        root.addView(card, top(h, topMargin));
        return card;
    }

    static android.graphics.drawable.GradientDrawable outline(FinanceHubActivity h, int fill, int border, int radius) {
        android.graphics.drawable.GradientDrawable bg = h.bg(fill, radius);
        bg.setStroke(h.dp(1), border);
        return bg;
    }

    private static void stroke(FinanceHubActivity h, View view, int color) {
        if (view.getBackground() instanceof android.graphics.drawable.GradientDrawable) ((android.graphics.drawable.GradientDrawable) view.getBackground()).setStroke(h.dp(1), color);
    }

    static LinearLayout.LayoutParams top(FinanceHubActivity h, int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = h.dp(dp);
        return lp;
    }

    private static void buttonPair(FinanceHubActivity h, LinearLayout row, String left, boolean leftGreen, Runnable leftAction, String right, boolean rightGreen, Runnable rightAction) {
        if (left.isEmpty()) return;
        row.addView(action(h, left, leftGreen, leftAction), new LinearLayout.LayoutParams(0, h.dp(56), 1));
        if (right.isEmpty()) return;
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, h.dp(56), 1);
        rightLp.leftMargin = h.dp(12);
        row.addView(action(h, right, rightGreen, rightAction), rightLp);
    }

    private static TextView action(FinanceHubActivity h, String text, boolean green, Runnable onClick) {
        TextView button = h.label(text, 16, green ? Color.WHITE : FinanceHubState.INK, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(h.bg(green ? GREEN : BUTTON_SAND, 28));
        button.setOnClickListener(v -> onClick.run());
        return button;
    }

    private static TextView destructiveAction(FinanceHubActivity h, String text, Runnable onClick) {
        TextView button = h.label(text, 16, 0xffb3402a, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(h.bg(0xfff5dfd9, 28));
        button.setOnClickListener(v -> onClick.run());
        return button;
    }

    private static void backToList(FinanceHubActivity h) {
        h.recurringTemplateDetailOpen = false;
        if(h.recurringDetailFromHome){h.recurringDetailFromHome=false;h.recurringTemplatesOpen=false;}
        h.render();
    }

    private static void refuseRecorder(FinanceHubActivity h) {
        h.recurringTemplatesOpen = false;
        h.recurringTemplateDetailOpen = false;
        h.render();
        android.widget.Toast.makeText(h, "Recurring templates are managed by a chief. Your drafts appear in your expense list.", android.widget.Toast.LENGTH_LONG).show();
    }
    private static boolean isChiefOrOwner(FinanceHubActivity h){return h.chief()||"OWNER".equals(h.capacity);}

    private static String joinTitles(List<Template> rows){StringBuilder value=new StringBuilder();for(Template t:rows){if(value.length()>0)value.append(", ");value.append(t.title);}return value.toString();}

    private static List<Template> byStatus(List<Template> source, String status) {
        List<Template> rows = new ArrayList<>();
        for (Template template : source) if (status.equals(template.status)) rows.add(template);
        return rows;
    }

    static final class Template {
        final String key;
        String title, categoryKey, category, categoryLabel, payee, recorderCapacity, frequency, nextDate, dueDay, firstDue, endDate, guideNote, authorisationRef, nextIso, nextMonth;
        String contract = "";
        String endedDate;
        long guide;
        boolean evidence, sandy, scopeValid=true;
        int icon;
        String allocation = "None";
        final List<String> history = new ArrayList<>();
        String status, next;
        long createdAt;
        String createdByUid = "", lastDraftDueDate = "";
        Template(String key) {
            this.key=key; this.title=""; this.categoryKey=""; this.category=""; this.categoryLabel=""; this.payee=""; this.recorderCapacity="";
            this.guide=0; this.frequency="Monthly"; this.next=""; this.nextDate=""; this.dueDay=""; this.firstDue=""; this.endDate="None";
            this.guideNote=""; this.endedDate=""; this.authorisationRef=""; this.evidence=false; this.sandy=false;
            this.icon=com.afrinuts.farmos.R.drawable.ic_photo_expense; this.status="ACTIVE"; this.nextIso=""; this.nextMonth="";
        }

    }


}
