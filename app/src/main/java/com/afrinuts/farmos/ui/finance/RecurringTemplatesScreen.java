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

/** Screens 7 and 7A. The visible templates are wireframe examples, not stored or seeded records. */
public final class RecurringTemplatesScreen {
    private static final int GREEN = 0xff0d7542;
    private static final int PALE_GREEN = 0xffe2f0e8;
    private static final int SAND = 0xfff4efe4;
    private static final int BUTTON_SAND = 0xfff3ead8;
    private static final int BORDER = 0xffeee4d3;
    private static final int MUTED = 0xff5f5a52;

    // Screen-review examples only. Screen 7B will provide stored templates.
    private static final List<Template> EXAMPLES = examples();
    private static Template selected = EXAMPLES.get(0);
    private static EditorState activeEditor;
    private RecurringTemplatesScreen() {}

    static void render(FinanceHubActivity h) {
        if (!h.chief()) { refuseRecorder(h); return; }
        new Thread(() -> {
            List<Template> rows = new ArrayList<>(EXAMPLES);
            try {
                for (com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity entity :
                        com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h).recurringTemplateDao().forFarm(h.farm)) {
                    int found = -1;
                    for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(entity.id)) { found = i; break; }
                    Template mapped = fromEntity(entity);
                    if (found >= 0) rows.set(found, mapped); else rows.add(mapped);
                }
            } catch (Exception ignored) { }
            h.runOnUiThread(() -> { if (!h.isFinishing() && h.recurringTemplatesOpen && !h.recurringTemplateDetailOpen) renderList(h, rows); });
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
        summaries.addView(summary(h, "Active templates", "4", "Salary, phone, rent, security", true), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, -2, 1);
        nextLp.leftMargin = h.dp(10);
        summaries.addView(summary(h, "Next draft", "31 Jan", "Seed caretaker salary — confirm actual", false), nextLp);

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
        if (!h.chief()) { refuseRecorder(h); return; }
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
        menuButton.setOnClickListener(v -> showTemplateMenu(h, menuButton, selected));

        Template t = selected;
        addHero(h, root, t);
        addStats(h, root, t);
        root.addView(notice(h, "Edits apply to drafts created from now on. Drafts already created keep what they were created with."), top(h, 12));
        addDetails(h, root, t);
        addDrafts(h, root, t);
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
                showEditor(h, template, categories, users, suppliers);
            });
        }, "recurring-template-editor-data").start();
    }

    private static void showEditor(FinanceHubActivity h, Template template, List<ExpenseCategoryEntity> categories,
                                   List<UserEntity> users, List<SupplierEntity> suppliers) {
        boolean editing = template != null;
        EditorState state = new EditorState(template, categories, users, suppliers);
        activeEditor = state;
        LinearLayout body = new LinearLayout(h);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(h.dp(2), 0, h.dp(2), 0);

        LinearLayout header = new LinearLayout(h);
        header.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(header);
        TextView title = h.label(editing ? "Edit template" : "New template", 22, FinanceHubState.INK, true);
        title.setPadding(0, 0, h.dp(48), 0);
        header.addView(title, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout badges = new LinearLayout(h);
        LinearLayout.LayoutParams badgesLp = top(h, 12);
        body.addView(badges, badgesLp);
        addPill(h, badges, "CHIEF ONLY", 0xfff6ecd2, 0xff785300);
        addPill(h, badges, "FUTURE DRAFTS ONLY", PALE_GREEN, 0xff075d36);
        formNotice(h, body, "Chief only — scoped recorders never see this sheet; they only receive the drafts it creates.");

        state.titleInput = formInput(h, body, "Title", editing ? template.title : "", "e.g. Seed caretaker salary", false);

        state.category = formPicker(h, body, "Category", categoryLabels(categories, editing ? template.categoryKey : ""));
        if (editing) {
            for (int i = 0; i < categories.size(); i++) if (template.categoryKey.equals(categories.get(i).key)) { state.category.setSelection(i + 1); break; }
        }
        TextView categoryHelper = helper(h, body, "Active categories only — the plain word the draft will carry.");
        state.categoryHelper = categoryHelper;

        List<String> payeeLabels = new ArrayList<>();
        payeeLabels.add("Pick a supplier / payee");
        for (SupplierEntity supplier : suppliers) if (supplier.getName() != null && !supplier.getName().trim().isEmpty()) payeeLabels.add(supplier.getName().trim());
        payeeLabels.add("Type a one-off payee…");
        state.payee = formPicker(h, body, "Supplier / payee", payeeLabels);
        state.oneOffPayee = formInput(h, body, "One-off payee", editing ? template.payee : "", "Type the named payee", false);
        state.oneOffPayee.setVisibility(View.GONE);

        state.guide = formInput(h, body, "Guide amount (FCFA)", editing ? String.valueOf(template.guide) : "", "0", true);
        helper(h, body, "Guide only — the recorder confirms the actual amount every time. Changing the guide changes no posted figure.");
        state.guideNote = formInput(h, body, "Guide note (optional)", editing ? template.guideNote : "", "e.g. confirm the actual FCFA paid", false);

        state.frequency = formPicker(h, body, "Frequency", Arrays.asList("Weekly", "Every 2 weeks", "Monthly", "Every 2 months", "Quarterly", "Every 6 months", "Yearly"));
        if (editing) setSpinnerValue(state.frequency, template.frequency);
        helper(h, body, "Weekly · Every 2 weeks · Monthly · Every 2 months · Quarterly · Every 6 months · Yearly");

        LocalDate today = LocalDate.now();
        state.firstDue = dateField(h, body, "First due date", editing ? template.firstDue : displayDate(today));
        LinearLayout endsRow = toggleRow(h, body, "This template ends", "Off — no end date", editing && !"None".equals(template.endDate), checked -> {
            state.ends = checked;
            state.endDate.setVisibility(checked ? View.VISIBLE : View.GONE);
            state.endDateHint.setVisibility(checked ? View.VISIBLE : View.GONE);
        });
        state.ends = editing && !"None".equals(template.endDate);
        state.endDate = dateField(h, body, "Last draft on or before", editing && !"None".equals(template.endDate) ? template.endDate : displayDate(today));
        state.endDateHint = helper(h, body, "For costs that cease — for example the seed caretaker after planting. After this date no draft is created.");
        state.endDate.setVisibility(state.ends ? View.VISIBLE : View.GONE);
        state.endDateHint.setVisibility(state.ends ? View.VISIBLE : View.GONE);

        state.recorder = formPicker(h, body, "Recorder role", Collections.singletonList("Pick the recorder role"));
        state.recorderHelper = helper(h, body, "Chief roles, plus scoped roles whose category scope includes the selected category. Whoever holds the role when a draft falls due records it.");
        state.scopeWarning = helper(h, body, "");
        state.scopeWarning.setVisibility(View.GONE);

        state.allocation = formPicker(h, body, "Allocation", Arrays.asList("None", "Farm-wide", "One block"));
        if (editing) setSpinnerValue(state.allocation, template.allocation);

        state.evidenceRow = toggleRow(h, body, "Evidence required", "Initialised from category; can be overridden for this template.", editing && template.evidence, checked -> { state.evidence = checked; state.evidenceTouched = true; });
        state.evidence = editing && template.evidence;
        state.evidenceTouched = editing;

        formLabel(h, body, "Contract attachment");
        LinearLayout contractRow = new LinearLayout(h);
        contractRow.setGravity(Gravity.CENTER_VERTICAL);
        contractRow.setMinimumHeight(h.dp(60));
        contractRow.setPadding(h.dp(16), 0, h.dp(16), 0);
        TextView contractLabel = h.label(editing && !template.contract.isEmpty() ? template.contract : "Attach PDF or photo", 15,
                editing && !template.contract.isEmpty() ? FinanceHubState.INK : MUTED, true);
        contractLabel.setGravity(Gravity.CENTER_VERTICAL);
        contractLabel.setSingleLine(true);
        contractLabel.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        android.graphics.drawable.Drawable paperclip = androidx.core.content.ContextCompat.getDrawable(h, com.afrinuts.farmos.R.drawable.ic_attach_file);
        if (paperclip != null) {
            paperclip = paperclip.mutate();
            paperclip.setTint(0xff805d11);
            paperclip.setBounds(0, 0, h.dp(22), h.dp(22));
            contractLabel.setCompoundDrawablesRelative(paperclip, null, null, null);
            contractLabel.setCompoundDrawablePadding(h.dp(10));
        }
        contractRow.addView(contractLabel, new LinearLayout.LayoutParams(0, -2, 1));
        TextView contractStatus = h.label(editing && !template.contract.isEmpty() ? "ATTACHED" : "OPTIONAL", 12,
                editing && !template.contract.isEmpty() ? GREEN : 0xff817c72, true);
        contractStatus.setTag("contract_attachment_status");
        contractRow.addView(contractStatus);
        android.graphics.drawable.GradientDrawable dashedContract = h.bg(0xfff6f1e7, 16);
        dashedContract.setStroke(h.dp(1), 0xffd8c7a6, h.dp(5), h.dp(4));
        FrameLayout contractSurface = new FrameLayout(h);
        contractSurface.setBackground(dashedContract);
        contractSurface.addView(contractRow, new FrameLayout.LayoutParams(-1, -2));
        body.addView(contractSurface, top(h, 6));
        state.contractStatus = contractStatus;
        contractSurface.setOnClickListener(v -> {
            try {
                android.content.Intent pick = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*");
                pick.putExtra(android.content.Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
                h.startActivityForResult(pick, 4722);
                state.contractLabel = contractLabel;
            } catch (Exception ignored) { }
        });

        state.authorisationRef = formInput(h, body, "Authorisation reference", editing ? template.authorisationRef : "", "Requisition number or contract, e.g. PR-2027-001", false);
        helper(h, body, "Required above 50,000 FCFA — recurring authorisation stays valid until this template ends.");

        LinearLayout onSave = new LinearLayout(h);
        onSave.setOrientation(LinearLayout.VERTICAL);
        onSave.setTag("preserve_dialog_surface");
        onSave.setPadding(h.dp(14), h.dp(12), h.dp(14), h.dp(12));
        onSave.setBackground(outline(h, 0xfffcf9f2, BORDER, 20));
        LinearLayout.LayoutParams onSaveLp = top(h, 14);
        body.addView(onSave, onSaveLp);
        onSave.addView(h.label("ON SAVE", 12, MUTED, true));
        onSave.addView(h.label("Edits apply to drafts created from now on.", 15, FinanceHubState.INK, true), top(h, 5));
        onSave.addView(h.label("Drafts already created keep what they were created with.", 14, MUTED, false), top(h, 3));

        state.validation = h.label("", 13, 0xffb3402a, true);
        state.validation.setVisibility(View.GONE);
        body.addView(state.validation, top(h, 10));
        LinearLayout buttons = new LinearLayout(h);
        LinearLayout.LayoutParams buttonsLp = top(h, 14);
        body.addView(buttons, buttonsLp);
        TextView cancel = dialogAction(h, "Cancel", BUTTON_SAND, FinanceHubState.INK);
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, h.dp(56), 1));
        TextView save = dialogAction(h, "Save template", GREEN, Color.WHITE);
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(0, h.dp(56), 1);
        saveLp.leftMargin = h.dp(12);
        buttons.addView(save, saveLp);
        final boolean[] categoryInitialized = {false};
        final String[] lastCategoryKey = {editing ? template.categoryKey : ""};
        state.category.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                ExpenseCategoryEntity chosen = categoryAt(state, position);
                List<String> eligible = eligibleRecorderCapacities(chosen);
                String previousCapacity = selectedRecorderCapacity(state);
                boolean categoryChanged = categoryInitialized[0] && chosen != null && !chosen.key.equals(lastCategoryKey[0]);
                boolean grandfathered = editing && chosen != null && chosen.key.equals(template.categoryKey)
                        && !isChiefCapacity(template.recorderCapacity) && !eligible.contains(template.recorderCapacity);
                if (grandfathered && !eligible.contains(template.recorderCapacity)) eligible.add(template.recorderCapacity);
                String desiredCapacity = categoryChanged ? previousCapacity : editing ? template.recorderCapacity : previousCapacity;
                boolean desiredAllowed = desiredCapacity.isEmpty() || isChiefCapacity(desiredCapacity) || eligible.contains(desiredCapacity);
                if (categoryChanged && !desiredCapacity.isEmpty() && !desiredAllowed) {
                    state.scopeWarning.setText("The " + capacityLabel(desiredCapacity) + " role cannot record " + (chosen == null ? "this category" : chosen.name) + " — pick the recorder role again.");
                    state.scopeWarning.setVisibility(View.VISIBLE);
                    desiredCapacity = "";
                } else if (grandfathered && template.recorderCapacity.equals(desiredCapacity)) {
                    state.scopeWarning.setText("The " + capacityLabel(desiredCapacity) + " role is no longer in scope for " + chosen.name + ". Saving keeps it; pick another role to change.");
                    state.scopeWarning.setVisibility(View.VISIBLE);
                } else state.scopeWarning.setVisibility(View.GONE);
                state.eligibleRecorderCapacities = eligible;
                setSpinnerItems(state.recorder, recorderLabels(eligible), indexOfCapacity(eligible, desiredCapacity) + 1);
                state.recorderHelper.setText(recorderHelper(chosen));
                if (chosen != null && !state.evidenceTouched) {
                    state.evidence = chosen.evidenceRequired;
                    setToggle(state.evidenceRow, state.evidence);
                }
                categoryInitialized[0] = true;
                if (chosen != null) lastCategoryKey[0] = chosen.key;
            }
        });

        state.payee.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                boolean oneOff = position == state.suppliers.size() + 1;
                state.oneOffPayee.setVisibility(oneOff ? View.VISIBLE : View.GONE);
                if (oneOff && template != null && state.oneOffPayee.getText().length() == 0) state.oneOffPayee.setText(template.payee);
            }
        });
        int existingPayee = findSupplierIndex(suppliers, editing ? template.payee : "");
        state.payee.setSelection(existingPayee >= 0 ? existingPayee + 1 : suppliers.size() + 1);
        state.oneOffPayee.setVisibility(existingPayee >= 0 ? View.GONE : View.VISIBLE);

        RecurringEditorDialog dialog = new RecurringEditorDialog();
        dialog.setContent(body);
        cancel.setOnClickListener(v -> dialog.dismiss());
        save.setOnClickListener(v -> {
            Dialog current = dialog.getDialog();
            if (current != null) saveEditor(h, current, state, template);
        });
        dialog.onClosed = () -> {
            if (activeEditor == state) activeEditor = null;
            if (!state.saved) {
                h.recurringTemplateDetailOpen = false;
                h.render();
            }
        };
        dialog.show(h.getSupportFragmentManager(), "RecurringTemplateEditor");
    }

    static void contractPicked(FinanceHubActivity h, android.net.Uri uri) {
        EditorState state = activeEditor;
        if (state == null || uri == null || state.contractLabel == null) return;
        String name = "Attached contract";
        try (android.database.Cursor cursor = h.getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String value = cursor.getString(0);
                if (value != null && !value.trim().isEmpty()) name = value.trim();
            }
        } catch (Exception ignored) { }
        state.contractLabel.setText(name);
        state.contractLabel.setTextColor(FinanceHubState.INK);
        if (state.contractStatus != null) {
            state.contractStatus.setText("ATTACHED");
            state.contractStatus.setTextColor(GREEN);
        }
        state.stagedContract = name;
    }

    private static void saveEditor(FinanceHubActivity h, Dialog dialog, EditorState state, Template original) {
        String title = state.titleInput.getText().toString().trim();
        if (title.isEmpty()) { validation(state, "Enter a title for this template."); return; }
        ExpenseCategoryEntity category = categoryAt(state, state.category.getSelectedItemPosition());
        if (category == null) { validation(state, "Pick a category."); return; }
        long guide;
        try { guide = Long.parseLong(state.guide.getText().toString().replace(",", "").trim()); }
        catch (Exception e) { guide = 0; }
        if (guide <= 0) { validation(state, "Enter a guide amount above 0 FCFA."); return; }
        LocalDate firstDue = parseDate(state.firstDue.getText().toString());
        LocalDate endDue = parseDate(state.endDate.getText().toString());
        if (state.ends && endDue.isBefore(firstDue)) { validation(state, "The last draft date cannot be before the first due date."); return; }
        int recorderPosition = state.recorder.getSelectedItemPosition();
        if (recorderPosition <= 0 || recorderPosition - 1 >= state.eligibleRecorderCapacities.size()) {
            validation(state, "Pick the recorder role that will record each draft."); return;
        }
        String recorderCapacity = state.eligibleRecorderCapacities.get(recorderPosition - 1);
        boolean grandfatheredSameRole = original != null && original.categoryKey.equals(category.key)
                && original.recorderCapacity.equals(recorderCapacity) && !isChiefCapacity(recorderCapacity)
                && !eligibleRecorderCapacities(category).contains(recorderCapacity);
        if (!isChiefCapacity(recorderCapacity) && !eligibleRecorderCapacities(category).contains(recorderCapacity) && !grandfatheredSameRole) {
            validation(state, "The " + capacityLabel(recorderCapacity) + " role cannot record " + category.name + ". Pick a role in scope, or widen the scope on Categories & thresholds."); return;
        }
        String authorisationRef = state.authorisationRef.getText().toString().trim();
        if (guide > 50_000 && authorisationRef.isEmpty()) {
            validation(state, "Guide above 50,000 FCFA needs an authorisation reference — the requisition number or contract that approved this cost."); return;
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
        if (payee.isEmpty()) { validation(state, "Pick or enter the named supplier / payee."); return; }

        Template target = original == null ? null : copyTemplate(original);
        boolean editing = target != null;
        if (!editing) target = new Template(java.util.UUID.randomUUID().toString());
        String old = snapshot(target);
        target.title = title;
        target.categoryKey = category.key;
        target.category = category.key;
        target.payee = payee;
        target.guide = guide;
        target.guideNote = state.guideNote.getText().toString().trim();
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
                    int index = -1;
                    for (int i = 0; i < EXAMPLES.size(); i++) if (EXAMPLES.get(i).key.equals(saveTarget.key)) { index = i; break; }
                    if (index >= 0) EXAMPLES.set(index, saveTarget); else EXAMPLES.add(saveTarget);
                    selected = saveTarget;
                    h.recurringTemplateDetailOpen = editing;
                    state.saved = true;
                    dialog.dismiss();
                    h.render();
                });
            } catch (Exception error) {
                h.runOnUiThread(() -> validation(state, "Could not save the template. Nothing was changed — check the connection and save again."));
            }
        }, "recurring-template-save").start();
    }

    private static String snapshot(Template t) {
        return t.title + "|" + t.categoryKey + "|" + t.payee + "|" + t.guide + "|" + t.guideNote + "|" + t.frequency + "|" + t.firstDue + "|" + t.endDate + "|" + t.recorderCapacity + "|" + t.allocation + "|" + t.evidence + "|" + t.contract + "|" + t.authorisationRef;
    }

    private static com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity toEntity(Template t, long farm, String actorUid, long now) {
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

    private static java.util.Map<String, Object> templatePayload(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity row) {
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

    private static Template fromEntity(com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity row) {
        Template t = new Template(row.id); t.title = row.title; t.categoryKey = row.categoryKey; t.category = row.categoryKey;
        t.payee = row.payeeName; t.recorderCapacity = row.recorderCapacity; t.guide = row.guideAmount; t.guideNote = row.guideNote;
        t.frequency = row.frequency; t.firstDue = displayDate(LocalDate.parse(row.firstDueDate)); t.nextIso = row.nextDueDate;
        t.nextDate = row.nextDueDate.isEmpty() ? "" : displayDate(LocalDate.parse(row.nextDueDate));
        t.next = row.nextDueDate.isEmpty() ? "" : "NEXT " + LocalDate.parse(row.nextDueDate).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)).toUpperCase(Locale.ROOT);
        t.dueDay = row.nextDueDate.isEmpty() ? "" : ordinal(LocalDate.parse(row.nextDueDate).getDayOfMonth());
        t.nextMonth = row.nextDueDate.isEmpty() ? "" : LocalDate.parse(row.nextDueDate).format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH));
        t.endDate = row.endDate.isEmpty() ? "None" : displayDate(LocalDate.parse(row.endDate)); t.authorisationRef = row.authorisationRef;
        t.contract = row.contractAttachment; t.allocation = row.allocation; t.evidence = row.evidenceRequired; t.status = row.status;
        t.createdAt = row.createdAt; t.lastDraftDueDate = row.lastDraftDueDate; t.createdByUid = row.createdByUid;
        try { java.lang.reflect.Type type = new com.google.gson.reflect.TypeToken<List<String>>() {}.getType(); List<String> values = new com.google.gson.Gson().fromJson(row.historyJson, type); if (values != null) t.history.addAll(values); } catch (Exception ignored) { }
        t.icon = iconForCategory(row.categoryKey); t.sandy = isSandyCategory(row.categoryKey); return t;
    }

    private static String dateIso(String value) {
        if (value == null || value.trim().isEmpty()) return "";
        try { return parseDate(value).toString(); } catch (Exception ignored) { return ""; }
    }

    private static Template copyTemplate(Template source) {
        Template copy = new Template(source.key, source.title, source.category, source.payee, source.recorderCapacity,
                source.guide, source.frequency, source.next, source.nextDate, source.dueDay, source.firstDue,
                source.endDate, source.guideNote, source.endedDate, source.authorisationRef, source.evidence,
                source.sandy, source.icon, source.status, source.nextIso, source.nextMonth, source.drafts);
        copy.categoryKey = source.categoryKey; copy.contract = source.contract; copy.allocation = source.allocation;
        copy.createdAt = source.createdAt; copy.createdByUid = source.createdByUid; copy.lastDraftDueDate = source.lastDraftDueDate;
        copy.history.clear(); copy.history.addAll(source.history);
        return copy;
    }

    private static void validation(EditorState state, String message) {
        state.validation.setText(message);
        state.validation.setVisibility(View.VISIBLE);
    }

    private static List<String> categoryLabels(List<ExpenseCategoryEntity> categories, String selectedKey) {
        List<String> labels = new ArrayList<>();
        labels.add("Pick a category");
        for (ExpenseCategoryEntity category : categories) labels.add(category.name);
        return labels;
    }

    private static ExpenseCategoryEntity categoryAt(EditorState state, int position) {
        int index = position - 1;
        return index >= 0 && index < state.categories.size() ? state.categories.get(index) : null;
    }

    private static List<String> eligibleRecorderCapacities(ExpenseCategoryEntity category) {
        return RecurringRecorderRoles.forCategory(category);
    }

    private static List<String> recorderLabels(List<String> capacities) {
        List<String> labels = new ArrayList<>();
        labels.add("Pick the recorder role");
        for (String capacity : capacities) labels.add(capacityLabel(capacity));
        return labels;
    }

    private static int indexOfCapacity(List<String> capacities, String capacity) { return capacities.indexOf(capacity); }
    private static boolean isChiefCapacity(String capacity) { return RecurringRecorderRoles.isChief(capacity); }

    private static String recorderHelper(ExpenseCategoryEntity category) {
        return RecurringRecorderRoles.helper(category);
    }

    private static String capacityLabel(String capacity) {
        return RecurringRecorderRoles.label(capacity);
    }

    private static String selectedRecorderCapacity(EditorState state) {
        int position = state.recorder.getSelectedItemPosition();
        return position > 0 && position - 1 < state.eligibleRecorderCapacities.size() ? state.eligibleRecorderCapacities.get(position - 1) : "";
    }

    private static int findSupplierIndex(List<SupplierEntity> suppliers, String name) {
        for (int i = 0; i < suppliers.size(); i++) {
            String supplierName = suppliers.get(i).getName();
            if (supplierName != null && supplierName.equalsIgnoreCase(name)) return i;
        }
        return -1;
    }

    private static Spinner formPicker(FinanceHubActivity h, LinearLayout body, String label, List<String> options) {
        formLabel(h, body, label);
        Spinner picker = new Spinner(h, Spinner.MODE_DROPDOWN);
        picker.setAdapter(new ArrayAdapter<String>(h, android.R.layout.simple_spinner_item, options) {
            private TextView row(int position, boolean dropdown) {
                TextView text = h.label(String.valueOf(getItem(position)), 15, FinanceHubState.INK, false);
                text.setGravity(Gravity.CENTER_VERTICAL);
                text.setSingleLine(!dropdown);
                text.setMaxLines(dropdown ? 2 : 1);
                text.setEllipsize(dropdown ? null : android.text.TextUtils.TruncateAt.END);
                text.setPadding(h.dp(16), h.dp(dropdown ? 9 : 0), h.dp(16), h.dp(dropdown ? 9 : 0));
                text.setMinHeight(h.dp(dropdown ? 52 : 56));
                if (dropdown && position == picker.getSelectedItemPosition()) {
                    text.setTextColor(GREEN);
                    text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                }
                if (dropdown) {
                    text.setBackground(position == picker.getSelectedItemPosition()
                            ? h.bg(PALE_GREEN, 14) : h.bg(Color.WHITE, 14));
                    text.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2));
                }
                return text;
            }
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                return row(position, false);
            }
            @Override public View getDropDownView(int position, View convertView, android.view.ViewGroup parent) {
                return row(position, true);
            }
        });
        android.graphics.drawable.GradientDrawable popup = outline(h, Color.WHITE, BORDER, 20);
        picker.setPopupBackgroundDrawable(popup);
        android.graphics.drawable.Drawable arrow = androidx.core.content.ContextCompat.getDrawable(h, com.afrinuts.farmos.R.drawable.ic_chevron_down);
        if (arrow != null) {
            arrow = arrow.mutate();
            arrow.setTint(MUTED);
            android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{outline(h, SAND, BORDER, 18), arrow});
            layers.setLayerSize(1, h.dp(20), h.dp(20));
            layers.setLayerGravity(1, Gravity.END | Gravity.CENTER_VERTICAL);
            layers.setLayerInsetRight(1, h.dp(16));
            picker.setBackground(layers);
        } else {
            picker.setBackground(outline(h, SAND, BORDER, 18));
        }
        picker.setPadding(h.dp(2), 0, h.dp(2), 0);
        picker.setMinimumHeight(h.dp(56));
        picker.setDropDownHorizontalOffset(h.dp(4));
        body.addView(picker, top(h, 6));
        return picker;
    }

    private static void setSpinnerItems(Spinner picker, List<String> labels, int selection) {
        picker.setAdapter(new ArrayAdapter<>(picker.getContext(), android.R.layout.simple_spinner_dropdown_item, labels));
        picker.setSelection(Math.max(0, Math.min(selection, labels.size() - 1)));
    }

    private static void setSpinnerValue(Spinner picker, String value) {
        if (value == null) return;
        for (int i = 0; i < picker.getCount(); i++) if (value.equalsIgnoreCase(String.valueOf(picker.getItemAtPosition(i)))) { picker.setSelection(i); return; }
    }

    private static EditText formInput(FinanceHubActivity h, LinearLayout body, String label, String value, String hint, boolean number) {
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

    private static TextView dateField(FinanceHubActivity h, LinearLayout body, String label, String value) {
        formLabel(h, body, label);
        TextView field = h.label(value, 15, FinanceHubState.INK, false);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(h.dp(14), 0, h.dp(14), 0);
        field.setMinHeight(h.dp(56));
        field.setBackground(outline(h, SAND, BORDER, 18));
        body.addView(field, top(h, 6));
        field.setOnClickListener(v -> {
            LocalDate date = parseDate(field.getText().toString());
            new DatePickerDialog(h, (picker, year, month, day) -> field.setText(displayDate(LocalDate.of(year, month + 1, day))), date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth()).show();
        });
        return field;
    }

    private static LinearLayout toggleRow(FinanceHubActivity h, LinearLayout body, String label, String sub, boolean initial, java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = new LinearLayout(h);
        row.setTag("preserve_dialog_surface");
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(h.dp(12), h.dp(10), h.dp(12), h.dp(10));
        row.setBackground(outline(h, SAND, BORDER, 18));
        LinearLayout.LayoutParams lp = top(h, 12);
        body.addView(row, lp);
        ToggleControl toggle = new ToggleControl(h, initial);
        row.addView(toggle, new LinearLayout.LayoutParams(h.dp(48), h.dp(28)));
        LinearLayout text = new LinearLayout(h);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, -2, 1);
        textLp.leftMargin = h.dp(12);
        row.addView(text, textLp);
        text.addView(h.label(label, 16, FinanceHubState.INK, true));
        text.addView(h.label(sub, 13, MUTED, false), top(h, 2));
        toggle.setOnClickListener(v -> { toggle.setChecked(!toggle.isChecked()); onChange.accept(toggle.isChecked()); });
        row.setOnClickListener(v -> { toggle.setChecked(!toggle.isChecked()); onChange.accept(toggle.isChecked()); });
        return row;
    }

    private static void setToggle(LinearLayout row, boolean checked) {
        if (row != null && row.getChildCount() > 0 && row.getChildAt(0) instanceof ToggleControl)
            ((ToggleControl) row.getChildAt(0)).setChecked(checked);
    }

    private static void formLabel(FinanceHubActivity h, LinearLayout body, String text) {
        body.addView(h.label(text, 15, FinanceHubState.MUTED, true), top(h, 12));
    }

    private static TextView helper(FinanceHubActivity h, LinearLayout body, String text) {
        TextView help = h.label(text, 13, 0xff075d36, true);
        body.addView(help, top(h, 5));
        return help;
    }

    private static void formNotice(FinanceHubActivity h, LinearLayout body, String text) {
        TextView note = h.label(text, 14, FinanceHubState.MUTED, true);
        note.setPadding(h.dp(14), h.dp(12), h.dp(14), h.dp(12));
        note.setBackground(outline(h, SAND, BORDER, 20));
        body.addView(note, top(h, 12));
    }

    private static LocalDate parseDate(String value) {
        try { return LocalDate.parse(value, DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH)); }
        catch (Exception ignored) { return LocalDate.now(); }
    }

    private static String displayDate(LocalDate date) { return date.format(DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH)); }

    private static String ordinal(int day) {
        if (day % 100 >= 11 && day % 100 <= 13) return day + "th";
        switch (day % 10) { case 1: return day + "st"; case 2: return day + "nd"; case 3: return day + "rd"; default: return day + "th"; }
    }

    private static String categoryKey(String title) {
        String normalized = Normalizer.normalize(title, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT);
        return normalized.replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
    }

    private static boolean keyExists(String key) { for (Template t : EXAMPLES) if (t.key.equals(key)) return true; return false; }

    private static int iconForCategory(String key) {
        if (key.contains("SALAR")) return com.afrinuts.farmos.R.drawable.ic_person;
        if (key.contains("PHONE") || key.contains("INTERNET")) return com.afrinuts.farmos.R.drawable.ic_phone;
        if (key.contains("RENT")) return com.afrinuts.farmos.R.drawable.ic_nav_home;
        if (key.contains("SECURITY")) return com.afrinuts.farmos.R.drawable.ic_shield;
        return com.afrinuts.farmos.R.drawable.ic_photo_expense;
    }

    private static boolean isSandyCategory(String key) { return key.contains("PHONE") || key.contains("SECURITY") || key.contains("FUEL"); }

    private static final class EditorState {
        final Template template;
        final List<ExpenseCategoryEntity> categories;
        final List<UserEntity> users;
        final List<SupplierEntity> suppliers;
        List<String> eligibleRecorderCapacities = new ArrayList<>();
        EditText titleInput, oneOffPayee, guide, guideNote, authorisationRef;
        Spinner category, payee, frequency, recorder, allocation;
        TextView categoryHelper, firstDue, endDate, endDateHint, recorderHelper, scopeWarning, contractLabel, contractStatus, validation;
        LinearLayout evidenceRow;
        boolean ends, evidence;
        boolean evidenceTouched, saved;
        String stagedContract;
        EditorState(Template template, List<ExpenseCategoryEntity> categories, List<UserEntity> users, List<SupplierEntity> suppliers) {
            this.template = template; this.categories = categories; this.users = users; this.suppliers = suppliers;
        }
    }

    public static final class RecurringEditorDialog extends FarmDialogFragment {
        private View content;
        Runnable onClosed;

        public RecurringEditorDialog() {
        }

        void setContent(View content) {
            this.content = content;
        }

        @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
            View sheetContent = content == null ? new LinearLayout(requireContext()) : content;
            return new MaterialAlertDialogBuilder(requireContext()).setView(sheetContent).create();
        }

        @Override protected int maxSheetBodyHeightDp() { return 640; }

        @Override public void onDismiss(@NonNull DialogInterface dialog) {
            super.onDismiss(dialog);
            if (onClosed != null) onClosed.run();
        }
    }

    private static final class ToggleControl extends FrameLayout {
        private boolean checked;
        private final View thumb;
        private final FinanceHubActivity activity;
        ToggleControl(FinanceHubActivity h, boolean checked) {
            super(h); activity = h; this.checked = checked;
            thumb = new View(h);
            addView(thumb, new FrameLayout.LayoutParams(h.dp(22), h.dp(22), Gravity.CENTER_VERTICAL | (checked ? Gravity.RIGHT : Gravity.LEFT)));
            setChecked(checked);
        }
        boolean isChecked() { return checked; }
        void setChecked(boolean value) {
            checked = value;
            setBackground(activity.bg(value ? GREEN : 0xffe5dcc7, 18));
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) thumb.getLayoutParams();
            params.gravity = Gravity.CENTER_VERTICAL | (value ? Gravity.RIGHT : Gravity.LEFT);
            params.leftMargin = value ? 0 : activity.dp(3);
            params.rightMargin = value ? activity.dp(3) : 0;
            thumb.setLayoutParams(params);
            thumb.setBackground(activity.bg(Color.WHITE, 20));
        }
    }

    private static LinearLayout heading(FinanceHubActivity h, LinearLayout root, String title, String subtitle) {
        LinearLayout heading = new LinearLayout(h);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = h.dp(18);
        root.addView(heading, lp);
        heading.addView(h.label(title, 19, FinanceHubState.INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(h.label(subtitle, 13, MUTED, true));
        return heading;
    }

    private static LinearLayout summary(FinanceHubActivity h, String label, String value, String detail, boolean primary) {
        LinearLayout card = new LinearLayout(h);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setMinimumHeight(h.dp(165));
        card.setPadding(h.dp(16), h.dp(16), h.dp(14), h.dp(14));
        card.setBackground(h.bg(primary ? GREEN : Color.WHITE, 24));
        if (!primary) stroke(h, card, BORDER);
        card.addView(h.label(label, 15, primary ? 0xffdcefe4 : MUTED, true));
        TextView number = h.label(value, 30, primary ? Color.WHITE : FinanceHubState.INK, true);
        card.addView(number, top(h, 4));
        TextView sub = h.label(detail, 14, primary ? 0xffdcefe4 : MUTED, false);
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
        TextView label = h.label(title, 13, MUTED, true);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, -2);
        labelLp.topMargin = h.dp(18);
        root.addView(label, labelLp);
        if ("ENDED".equals(title)) {
            label.setOnClickListener(v -> {
                for (int i = 0; i < root.getChildCount(); i++) {
                    View child = root.getChildAt(i);
                    if (child.getTag() != null && "ended-templates".equals(child.getTag())) child.setVisibility(child.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);
                }
            });
        }
        LinearLayout section = new LinearLayout(h);
        section.setOrientation(LinearLayout.VERTICAL);
        if ("ENDED".equals(title)) section.setTag("ended-templates");
        root.addView(section);
        for (Template t : templates) addTemplate(h, section, t);
        if (templates.isEmpty()) section.setVisibility(View.GONE);
    }

    private static void addTemplate(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout row = new LinearLayout(h);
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
        LinearLayout.LayoutParams amountLp = new LinearLayout.LayoutParams(h.dp(94), -2);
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
        String pill = "ACTIVE".equals(t.status) ? "NEXT " + t.next : "PAUSED".equals(t.status) ? "PAUSED" : "ENDED " + t.endedDate;
        TextView badge = h.label(pill, 11, "ACTIVE".equals(t.status) ? (t.sandy ? 0xff80601d : 0xff6d675d) : 0xff817b71, true);
        badge.setSingleLine(true);
        badge.setMaxLines(1);
        badge.setEllipsize(null);
        badge.setAutoSizeTextTypeUniformWithConfiguration(8, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(h.dp(9), h.dp(4), h.dp(9), h.dp(4));
        badge.setBackground(h.bg("ACTIVE".equals(t.status) && t.sandy ? 0xfff3ead8 : 0xffefebe2, 18));
        LinearLayout.LayoutParams badgeLp = top(h, 4);
        badgeLp.gravity = Gravity.RIGHT;
        amount.addView(badge, badgeLp);

        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> { selected = t; h.recurringTemplateDetailOpen = true; h.render(); });
    }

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
        labels.addView(h.label(categoryName(t.category) + " · " + t.payee, 14, MUTED, false));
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
        row.addView(stat(h, "Guide · FCFA", com.afrinuts.farmos.utils.FinanceDisplay.money(t.guide), true), new LinearLayout.LayoutParams(0, h.dp(84), 1));
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, h.dp(84), 1);
        nextLp.leftMargin = h.dp(8);
        row.addView(stat(h, "Next due", t.next, false), nextLp);
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(0, h.dp(84), 1);
        endLp.leftMargin = h.dp(8);
        row.addView(stat(h, "Last draft ≤", t.endDate.equals("None") ? "None" : "31 Mar 27", false), endLp);
    }

    private static LinearLayout stat(FinanceHubActivity h, String label, String value, boolean primary) {
        LinearLayout box = new LinearLayout(h);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(h.dp(10), h.dp(10), h.dp(8), h.dp(8));
        box.setBackground(h.bg(primary ? GREEN : Color.WHITE, 20));
        if (!primary) stroke(h, box, BORDER);
        box.addView(h.label(label, 12, primary ? 0xffdcefe4 : MUTED, true));
        box.addView(h.label(value, 15, primary ? Color.WHITE : FinanceHubState.INK, true), top(h, 3));
        return box;
    }

    private static void addDetails(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout card = surface(h, root, 12, 16);
        card.addView(h.label("Details", 18, FinanceHubState.INK, true));
        detailRow(h, card, "Category", categoryName(t.category), true);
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
        detailRow(h, card, "Contract", t.contract.isEmpty() ? "No contract attached" : t.contract, true);
        detailRow(h, card, "Authorisation reference", t.authorisationRef.isEmpty() ? "No authorisation reference" : t.authorisationRef, false);
    }

    private static void addDrafts(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout card = surface(h, root, 12, 16);
        LinearLayout header = new LinearLayout(h);
        header.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(header);
        header.addView(h.label("Drafts created", 17, FinanceHubState.INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(h.label("Tap opens the expense", 12, MUTED, true));
        for (Draft draft : t.drafts) {
            LinearLayout line = new LinearLayout(h);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, h.dp(10), 0, h.dp(10));
            card.addView(line);
            LinearLayout left = new LinearLayout(h);
            left.setOrientation(LinearLayout.VERTICAL);
            line.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
            left.addView(h.label(draft.date, 14, MUTED, true));
            TextView state = h.label(draft.state, 11, draft.paid ? 0xff075d36 : 0xff80601d, true);
            state.setBackground(h.bg(draft.paid ? PALE_GREEN : 0xfff3ead8, 16));
            state.setPadding(h.dp(8), h.dp(4), h.dp(8), h.dp(4));
            LinearLayout.LayoutParams stateLp = top(h, 4);
            stateLp.width = -2;
            left.addView(state, stateLp);
            line.addView(h.label(com.afrinuts.farmos.utils.FinanceDisplay.money(draft.amount) + " FCFA", 15, FinanceHubState.INK, true));
            line.setOnClickListener(v -> openExpenseForDraft(h, t, draft));
            if (draft != t.drafts[t.drafts.length - 1]) {
                View divider = new View(h);
                divider.setBackgroundColor(BORDER);
                card.addView(divider, new LinearLayout.LayoutParams(-1, h.dp(1)));
            }
        }
    }

    private static void addHistory(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout card = surface(h, root, 12, 16);
        card.addView(h.label("History", 17, FinanceHubState.INK, true));
        detailRow(h, card, "Edited · CEO · 15 Dec 2026", "Guide 25,000 → 27,000 FCFA · recorder role Compliance / HR", true);
        detailRow(h, card, "Created · CEO · 24 Oct 2026", "Monthly · guide 25,000 FCFA · recorder role Compliance / HR", false);
    }

    private static void addActions(FinanceHubActivity h, LinearLayout root, Template t) {
        LinearLayout first = new LinearLayout(h);
        LinearLayout.LayoutParams firstLp = top(h, 12);
        root.addView(first, firstLp);
        buttonPair(h, first, "Create draft now", false, () -> createDraft(h, t), "Edit template", true, () -> openEditor(h, t));
    }

    private static void createDraft(FinanceHubActivity h, Template t) {
        com.afrinuts.farmos.utils.SessionManager session = new com.afrinuts.farmos.utils.SessionManager(h);
        if (session.getUserRole() == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OWNER
                || !h.capacity.equals(t.recorderCapacity)) {
            android.widget.Toast.makeText(h, "This draft belongs to the " + capacityLabel(t.recorderCapacity)
                    + " role. Open it in that role holder’s own session.", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        try {
            if (java.time.LocalDate.parse(t.nextIso).isAfter(java.time.LocalDate.now())) {
                android.widget.Toast.makeText(h, "There is no missed due date to create yet.", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
        } catch (Exception ignored) { }
        ExpenseRecordEntity draft = new ExpenseRecordEntity();
        draft.id = java.util.UUID.nameUUIDFromBytes(("recurring:" + t.key + ":" + t.nextIso)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        draft.categoryKey = t.categoryKey;
        draft.payeeName = t.payee;
        draft.amountTtc = t.guide;
        draft.amountHt = t.guide;
        draft.incurredDate = t.nextIso;
        draft.dueDate = t.nextIso;
        String guideNote = t.guideNote == null || t.guideNote.trim().isEmpty() ? "" : " · " + t.guideNote.trim();
        draft.description = t.title + " — " + t.nextMonth + (t.authorisationRef.isEmpty() ? "" : " · " + t.authorisationRef)
                + " · Guide: " + com.afrinuts.farmos.utils.FinanceDisplay.money(t.guide) + " FCFA" + guideNote + " — confirm the actual amount";
        draft.state = "DRAFT";
        draft.recurringTemplateId = t.key;
        new Thread(() -> {
            ExpenseRecordEntity existing = com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h)
                    .expenseRecordDao().get(h.farm, draft.id);
            h.runOnUiThread(() -> {
                if (h.isFinishing()) return;
                if (existing != null && !session.getUserUid().equals(existing.recorderUid)) {
                    android.widget.Toast.makeText(h, "This due draft has already been opened by its recorder.", android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                RecordExpenseDialog.show(h, existing == null ? draft : existing);
            });
        }, "recurring-draft-open").start();
    }

    private static void confirmPause(FinanceHubActivity h, Template t) {
        confirm(h, "Pause " + t.title + "? No new drafts will be created while it is paused. Drafts already created stay until submitted or discarded.", "Pause template", () -> setTemplateStatus(h, t, "PAUSED", "Paused"));
    }

    private static void confirmResume(FinanceHubActivity h, Template t) {
        confirm(h, "Resume " + t.title + "? Drafts restart from the next due date after today. Due dates missed while paused are not created.", "Resume template", () -> setTemplateStatus(h, t, "ACTIVE", "Resumed"));
    }

    private static void confirmEnd(FinanceHubActivity h, Template t) {
        EditText reason = new EditText(h);
        reason.setHint("Reason for ending");
        reason.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        new AlertDialog.Builder(h).setTitle("End " + t.title + "?")
                .setMessage("No draft will ever be created from it again. Its drafts, expenses and history stay. This cannot be undone — create a new template to start again.")
                .setView(reason).setNegativeButton("Cancel", null)
                .setPositiveButton("End template", (d, w) -> {
                    String value = reason.getText().toString().trim();
                    if (value.isEmpty()) { confirmEnd(h, t); return; }
                    setTemplateStatus(h, t, "ENDED", "Ended · " + value);
                }).show();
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
            backToList(h);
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
                h.runOnUiThread(() -> { if (!h.isFinishing()) { replaceTemplate(target); backToList(h); } });
            } catch (Exception error) {
                h.runOnUiThread(() -> android.widget.Toast.makeText(h, "Could not update the template. Nothing was changed — check the connection and try again.", android.widget.Toast.LENGTH_LONG).show());
            }
        }, "recurring-template-status").start();
    }

    private static void replaceTemplate(Template target) {
        for (int i = 0; i < EXAMPLES.size(); i++) if (EXAMPLES.get(i).key.equals(target.key)) { EXAMPLES.set(i, target); selected = target; return; }
        EXAMPLES.add(target); selected = target;
    }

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

    private static TextView dialogAction(FinanceHubActivity h, String text, int fill, int foreground) {
        TextView button = h.label(text, 15, foreground, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(h.bg(fill, 28));
        return button;
    }

    private static void openExpenseForDraft(FinanceHubActivity h, Template t, Draft draft) {
        new Thread(() -> {
            com.afrinuts.farmos.data.local.database.AppDatabase db = com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(h);
            List<ExpenseRecordEntity> rows = db.expenseRecordDao().byFarm(h.farm);
            ExpenseRecordEntity match = null;
            for (ExpenseRecordEntity e : rows) if (t.key.equals(e.recurringTemplateId) && draft.dateIso.equals(e.incurredDate)) { match = e; break; }
            ExpenseRecordEntity found = match;
            h.runOnUiThread(() -> {
                if (found != null) ExpensesScreen.openDetail(h, found);
                else android.widget.Toast.makeText(h, "That example draft is not a saved expense on this device.", android.widget.Toast.LENGTH_LONG).show();
            });
        }).start();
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

    private static void addPill(FinanceHubActivity h, LinearLayout root, String text, int color, int textColor) {
        TextView pill = h.label(text, 11, textColor, true);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(h.dp(10), h.dp(5), h.dp(10), h.dp(5));
        pill.setBackground(h.bg(color, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = h.dp(7);
        root.addView(pill, lp);
    }

    private static String categoryName(String key) {
        switch (key) {
            case "SALARIES": return "Salaries";
            case "PHONE_INTERNET": return "Phone & internet";
            case "RENT": return "Rent";
            case "SECURITY": return "Security";
            case "UTILITIES": return "Utilities";
            case "CASUAL_LABOUR": return "Casual labour";
            default: return key;
        }
    }

    private static LinearLayout surface(FinanceHubActivity h, LinearLayout root, int topMargin, int padding) {
        LinearLayout card = new LinearLayout(h);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(h.dp(padding), h.dp(padding), h.dp(padding), h.dp(padding));
        card.setBackground(h.bg(Color.WHITE, 24));
        stroke(h, card, BORDER);
        root.addView(card, top(h, topMargin));
        return card;
    }

    private static android.graphics.drawable.GradientDrawable outline(FinanceHubActivity h, int fill, int border, int radius) {
        android.graphics.drawable.GradientDrawable bg = h.bg(fill, radius);
        bg.setStroke(h.dp(1), border);
        return bg;
    }

    private static void stroke(FinanceHubActivity h, View view, int color) {
        if (view.getBackground() instanceof android.graphics.drawable.GradientDrawable) ((android.graphics.drawable.GradientDrawable) view.getBackground()).setStroke(h.dp(1), color);
    }

    private static LinearLayout.LayoutParams top(FinanceHubActivity h, int dp) {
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
        h.render();
    }

    private static void refuseRecorder(FinanceHubActivity h) {
        h.recurringTemplatesOpen = false;
        h.recurringTemplateDetailOpen = false;
        h.render();
        android.widget.Toast.makeText(h, "Recurring templates are managed by a chief. Your drafts appear in your expense list.", android.widget.Toast.LENGTH_LONG).show();
    }

    private static List<Template> examples() {
        List<Template> out = new ArrayList<>();
        out.add(new Template("salary", "Seed caretaker salary", "SALARIES", "Seed caretaker", "COMPLIANCE_HR", 27_000, "Monthly", "31 JAN", "31 Jan 2027", "31st", "31 Oct 2026", "31 Mar 2027", "about $45 — confirm the FCFA actually paid", "", "", true, false, com.afrinuts.farmos.R.drawable.ic_person, "ACTIVE", "2027-01-31", "January 2027", new Draft[]{new Draft("31 Dec 2026", "2026-12-31", 27_000, "APPROVED · UNPAID", false), new Draft("30 Nov 2026", "2026-11-30", 26_800, "PAID", true), new Draft("31 Oct 2026", "2026-10-31", 27_000, "PAID", true)}));
        out.add(new Template("phone", "Phone & internet", "PHONE_INTERNET", "Telecom provider", "CEO", 15_000, "Monthly", "1 FEB", "1 Feb 2027", "1st", "1 Nov 2026", "None", "Actual from the invoice", "", "", false, true, com.afrinuts.farmos.R.drawable.ic_phone, "ACTIVE", "2027-02-01", "February 2027", new Draft[]{}));
        out.add(new Template("rent", "Rent", "RENT", "Landlord", "CFO", 100_000, "Quarterly", "1 FEB", "1 Feb 2027", "1st", "1 Nov 2026", "None", "Lease amount — confirm any change", "", "PR-2027-001", false, false, com.afrinuts.farmos.R.drawable.ic_nav_home, "ACTIVE", "2027-02-01", "February 2027", new Draft[]{}));
        out.add(new Template("security", "Security", "SECURITY", "Security provider", "NDC_MANAGER", 60_000, "Monthly", "31 JAN", "31 Jan 2027", "31st", "31 Oct 2026", "None", "Monthly contracted amount", "", "PR-2027-002", true, true, com.afrinuts.farmos.R.drawable.ic_shield, "ACTIVE", "2027-01-31", "January 2027", new Draft[]{}));
        out.add(new Template("water", "Water delivery", "UTILITIES", "Water supplier", "FARM_DIRECTOR", 8_000, "Weekly", "PAUSED", "7 Jan 2027", "Thursday", "7 Oct 2026", "None", "", "", "", false, true, com.afrinuts.farmos.R.drawable.ic_water_drop, "PAUSED", "2027-01-07", "week of 7 Jan", new Draft[]{}));
        out.add(new Template("nursery", "Nursery setup labour", "CASUAL_LABOUR", "Casual crew", "FARM_DIRECTOR", 40_000, "Monthly", "ENDED 31 DEC 2026", "", "31st", "31 Oct 2026", "31 Dec 2026", "", "31 DEC 2026", "", false, false, com.afrinuts.farmos.R.drawable.ic_nav_sprout, "ENDED", "", "", new Draft[]{}));
        return out;
    }

    private static List<Template> byStatus(List<Template> source, String status) {
        List<Template> rows = new ArrayList<>();
        for (Template template : source) if (status.equals(template.status)) rows.add(template);
        return rows;
    }

    static final class Template {
        final String key;
        String title, categoryKey, category, payee, recorderCapacity, frequency, nextDate, dueDay, firstDue, endDate, guideNote, authorisationRef, nextIso, nextMonth;
        String contract = "";
        String endedDate;
        long guide;
        boolean evidence, sandy;
        int icon;
        final Draft[] drafts;
        String allocation = "None";
        final List<String> history = new ArrayList<>();
        String status, next;
        long createdAt;
        String createdByUid = "", lastDraftDueDate = "";
        Template(String key) {
            this.key=key; this.title=""; this.categoryKey=""; this.category=""; this.payee=""; this.recorderCapacity="";
            this.guide=0; this.frequency="Monthly"; this.next=""; this.nextDate=""; this.dueDay=""; this.firstDue=""; this.endDate="None";
            this.guideNote=""; this.endedDate=""; this.authorisationRef=""; this.evidence=false; this.sandy=false;
            this.icon=com.afrinuts.farmos.R.drawable.ic_photo_expense; this.status="ACTIVE"; this.nextIso=""; this.nextMonth=""; this.drafts=new Draft[0];
        }
        Template(String key, String title, String category, String payee, String recorderCapacity, long guide, String frequency, String next, String nextDate, String dueDay, String firstDue, String endDate, String guideNote, String endedDate, String authorisationRef, boolean evidence, boolean sandy, int icon, String status, String nextIso, String nextMonth, Draft[] drafts) {
            this.key=key; this.title=title; this.category=category; this.categoryKey=category; this.payee=payee; this.recorderCapacity=recorderCapacity; this.guide=guide; this.frequency=frequency; this.next=next; this.nextDate=nextDate; this.dueDay=dueDay; this.firstDue=firstDue; this.endDate=endDate; this.guideNote=guideNote; this.endedDate=endedDate; this.authorisationRef=authorisationRef; this.evidence=evidence; this.sandy=sandy; this.icon=icon; this.status=status; this.nextIso=nextIso; this.nextMonth=nextMonth; this.drafts=drafts;
            history.add("Edited · Chief role · 15 Dec 2026"); history.add("Created · Chief role · 24 Oct 2026");
        }
    }
    private static final class Draft {
        final String date, dateIso, state; final long amount; final boolean paid;
        Draft(String date, String dateIso, long amount, String state, boolean paid) { this.date=date; this.dateIso=dateIso; this.amount=amount; this.state=state; this.paid=paid; }
    }

}
