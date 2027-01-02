package com.afrinuts.farmos.ui.finance;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static com.afrinuts.farmos.ui.finance.RecurringTemplatesScreen.*;

/** New/Edit template sheet for Screen 7B. */
public final class RecurringTemplateEditorDialog {
    static EditorState activeEditor;
    private RecurringTemplateEditorDialog() {}

    static void showEditor(FinanceHubActivity h, Template template, List<ExpenseCategoryEntity> categories,
                                   List<UserEntity> users, List<SupplierEntity> suppliers) {
        boolean editing = template != null;
        EditorState state = new EditorState(h, template, categories, users, suppliers);
        activeEditor = state;
        LinearLayout body = new LinearLayout(h);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(h.dp(2), 0, h.dp(2), 0);

        LinearLayout headerTitle = new LinearLayout(h);
        headerTitle.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(headerTitle);
        TextView title = h.label(editing ? "Edit template" : "New template", 22, FinanceHubState.INK, true);
        title.setPadding(0, 0, h.dp(48), 0);
        headerTitle.addView(title, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout intro = new LinearLayout(h);
        intro.setOrientation(LinearLayout.VERTICAL);
        body.addView(intro);
        LinearLayout badges = new LinearLayout(h);
        LinearLayout.LayoutParams badgesLp = top(h, 12);
        intro.addView(badges, badgesLp);
        addPill(h, badges, "CHIEF ONLY", 0xfff6ecd2, 0xff785300);
        addPill(h, badges, "FUTURE DRAFTS ONLY", PALE_GREEN, 0xff075d36);
        formNotice(h, intro, "Chief only — scoped recorders never see this sheet; they only receive the drafts it creates.");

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
        int oneOffGroup=body.getChildCount();state.oneOffPayee = formInput(h, body, "One-off payee", editing ? template.payee : "", "Type the named payee", false);state.oneOffPayeeLabel=(TextView)body.getChildAt(oneOffGroup);
        state.oneOffPayeeLabel.setVisibility(View.GONE);state.oneOffPayee.setVisibility(View.GONE);

        state.guide = formInput(h, body, "Guide amount (FCFA)", editing ? String.valueOf(template.guide) : "", "0", true);
        helper(h, body, "Guide only — the recorder confirms the actual amount every time. Changing the guide changes no posted figure.");
        state.guideNote = formInput(h, body, "Guide note (optional)", editing ? template.guideNote : "", "e.g. confirm the actual FCFA paid", false);

        state.frequency = formPicker(h, body, "Frequency", Arrays.asList("Weekly", "Every 2 weeks", "Monthly", "Every 2 months", "Quarterly", "Every 6 months", "Yearly"));
        if (editing) setSpinnerValue(state.frequency, template.frequency); else setSpinnerValue(state.frequency,"Monthly");
        helper(h, body, "Weekly · Every 2 weeks · Monthly · Every 2 months · Quarterly · Every 6 months · Yearly");

        LocalDate today = LocalDate.now();
        state.firstDue = RecurringTemplatesScreen.dateField(h, body, "First due date", editing ? template.firstDue : displayDate(today),date->{state.confirmedDueDate="";if(state.updateDueCopy!=null)state.updateDueCopy.run();});
        LinearLayout endsRow = toggleRow(h, body, "This template ends", "Off — no end date", editing && !"None".equals(template.endDate), checked -> {
            state.ends = checked;
            state.endDateLabel.setVisibility(checked ? View.VISIBLE : View.GONE);
            state.endDate.setVisibility(checked ? View.VISIBLE : View.GONE);
            state.endDateHint.setVisibility(checked ? View.VISIBLE : View.GONE);
        });
        state.ends = editing && !"None".equals(template.endDate);
        int endGroup=body.getChildCount();state.endDate = dateField(h, body, "Last draft on or before", editing && !"None".equals(template.endDate) ? template.endDate : displayDate(today));state.endDateLabel=(TextView)body.getChildAt(endGroup);
        state.endDateHint = helper(h, body, "For costs that cease — for example the seed caretaker after planting. After this date no draft is created.");
        state.endDateLabel.setVisibility(state.ends ? View.VISIBLE : View.GONE);
        state.endDate.setVisibility(state.ends ? View.VISIBLE : View.GONE);
        state.endDateHint.setVisibility(state.ends ? View.VISIBLE : View.GONE);

        state.recorder = formPicker(h, body, "Recorder role", Collections.singletonList("Pick the recorder role"));
        state.recorderHelper = helper(h, body, "Chief roles, plus scoped roles whose category scope includes the selected category. Whoever holds the role when a draft falls due records it.");
        state.scopeWarning = helper(h, body, "");
        state.scopeWarning.setVisibility(View.GONE);

        state.allocation = formPicker(h, body, "Allocation", editing && "One block".equals(template.allocation) ? Arrays.asList("None","Farm-wide","One block (not yet carried to drafts)") : Arrays.asList("None","Farm-wide"));helper(h,body,"Block, lot, NDC-wide and programme allocation arrive with the allocation round — choose None or Farm-wide for now.");
        if (editing) setSpinnerValue(state.allocation, "One block".equals(template.allocation)?"One block (not yet carried to drafts)":template.allocation);

        state.evidenceRow = toggleRow(h, body, "Evidence required", "Off — by the normal receipt threshold", editing && template.evidence, checked -> { state.evidence = checked; if(!state.syncingEvidence)state.evidenceTouched = true; updateEvidenceCopy(state,categoryAt(state,state.category.getSelectedItemPosition())); });
        state.evidence = editing && template.evidence;
        state.evidenceTouched = editing;

        formLabel(h, body, "Contract attachment");
        LinearLayout contractRow = new LinearLayout(h);
        contractRow.setGravity(Gravity.CENTER_VERTICAL);
        contractRow.setMinimumHeight(h.dp(60));
        contractRow.setPadding(h.dp(16), 0, h.dp(16), 0);
        TextView contractLabel = h.label(editing && !template.contract.isEmpty() ? template.contract : "Note contract filename", 15,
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
        TextView contractStatus = h.label("NOT STORED YET", 12,
                MUTED, true);
        contractStatus.setTag("contract_attachment_status");
        contractRow.addView(contractStatus);
        android.graphics.drawable.GradientDrawable dashedContract = h.bg(0xfff6f1e7, 16);
        dashedContract.setStroke(h.dp(1), 0xffd8c7a6, h.dp(5), h.dp(4));
        FrameLayout contractSurface = new FrameLayout(h);
        contractSurface.setBackground(dashedContract);
        contractSurface.addView(contractRow, new FrameLayout.LayoutParams(-1, -2));
        body.addView(contractSurface, top(h, 6));helper(h,body,"You can note the contract filename here. The file itself is not uploaded yet — keep the signed copy with the company records.");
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

        state.authorisationRef = formInput(h, body, "Authorisation reference", editing ? template.authorisationRef : "", "e.g. PR-2027-001", false);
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
        state.onSaveDue=h.label("",14,MUTED,false);onSave.addView(state.onSaveDue,top(h,5));
        Runnable updateDueCopy=()->{String role="the selected recorder role";int pos=state.recorder.getSelectedItemPosition();if(pos>0&&pos-1<state.eligibleRecorderCapacities.size())role=RecurringTemplatesScreen.capacityLabel(state.eligibleRecorderCapacities.get(pos-1));state.onSaveDue.setText("First draft due "+state.firstDue.getText()+" for the "+role+".");};state.updateDueCopy=updateDueCopy;
        state.recorder.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> parent){}public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long id){updateDueCopy.run();}});
        state.recorder.setOnTouchListener((v,event)->{if(event.getAction()==android.view.MotionEvent.ACTION_UP)state.scopeSelectionTouched=true;return false;});
        updateDueCopy.run();
        onSave.addView(h.label("Drafts already created keep what they were created with.", 14, MUTED, false), top(h, 3));

        state.validation = h.label("", 13, 0xffb3402a, true);
        state.validation.setVisibility(View.GONE);
        body.addView(state.validation, top(h, 10));
        LinearLayout buttons = new LinearLayout(h);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.Button cancel = sheetAction(h, "Cancel", BUTTON_SAND, FinanceHubState.INK);
        state.cancelButton = cancel;
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, h.dp(56), 1));
        android.widget.Button save = sheetAction(h, "Save template", GREEN, Color.WHITE);
        state.saveButton = save;
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(0, h.dp(56), 1);
        saveLp.leftMargin = h.dp(12);
        buttons.addView(save, saveLp);
        body.addView(buttons, top(h, 14));
        final boolean[] categoryInitialized = {false};
        final String[] lastCategoryKey = {editing ? template.categoryKey : ""};
        state.category.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (categoryInitialized[0]) clearErrorFor(state, state.category);
                ExpenseCategoryEntity chosen = categoryAt(state, position);
                List<String> eligible = eligibleRecorderCapacities(chosen);
                String previousCapacity = selectedRecorderCapacity(state);
                boolean categoryChanged = categoryInitialized[0] && chosen != null && !chosen.key.equals(lastCategoryKey[0]);
                String desiredCapacity = categoryChanged ? previousCapacity : editing ? template.recorderCapacity : previousCapacity;
                boolean desiredAllowed = desiredCapacity.isEmpty() || isChiefCapacity(desiredCapacity) || eligible.contains(desiredCapacity);
                if (!desiredCapacity.isEmpty() && !desiredAllowed) {
                    state.scopeWarning.setText("The " + capacityLabel(desiredCapacity) + " role is no longer in scope for " + (chosen == null ? "this category" : chosen.name) + " — pick a role in scope or widen the scope on Categories & thresholds.");
                    state.scopeWarning.setVisibility(View.VISIBLE);
                    state.scopeNeedsExplicitSelection=true;
                    state.scopeSelectionTouched=false;
                    desiredCapacity = "";
                } else { state.scopeWarning.setVisibility(View.GONE); state.scopeNeedsExplicitSelection=false; }
                state.eligibleRecorderCapacities = eligible;
                setSpinnerItems(state.recorder, recorderLabels(eligible), indexOfCapacity(eligible, desiredCapacity) + 1);
                state.recorderHelper.setText(recorderHelper(chosen));
                if (chosen != null && !state.evidenceTouched) {
                    state.evidence = chosen.evidenceRequired;
                    state.syncingEvidence = true;
                    setToggle(state.evidenceRow, state.evidence);
                    state.syncingEvidence = false;
                }
                updateEvidenceCopy(state, chosen);
                categoryInitialized[0] = true;
                if (chosen != null) lastCategoryKey[0] = chosen.key;
            }
        });

        state.payee.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                clearErrorFor(state, state.payee);
                clearErrorFor(state, state.oneOffPayee);
                boolean oneOff = position == state.suppliers.size() + 1;
                state.oneOffPayeeLabel.setVisibility(oneOff ? View.VISIBLE : View.GONE);state.oneOffPayee.setVisibility(oneOff ? View.VISIBLE : View.GONE);
                if (oneOff && template != null && state.oneOffPayee.getText().length() == 0) state.oneOffPayee.setText(template.payee);
            }
        });
        bindErrorClear(state, state.titleInput, state.guide, state.guideNote, state.oneOffPayee, state.authorisationRef);
        bindErrorClear(state, state.firstDue, state.endDate);
        bindSpinnerErrorClear(state, state.frequency, state.recorder, state.allocation);
        int existingPayee = findSupplierIndex(suppliers, editing ? template.payee : "");
        state.payee.setSelection(existingPayee>=0?existingPayee+1:(editing?suppliers.size()+1:0));boolean showOneOff=editing&&existingPayee<0;state.oneOffPayeeLabel.setVisibility(showOneOff?View.VISIBLE:View.GONE);state.oneOffPayee.setVisibility(showOneOff?View.VISIBLE:View.GONE);

        RecurringEditorDialog dialog = new RecurringEditorDialog();
        dialog.setContent(body);
        cancel.setOnClickListener(v -> { if (!state.saving) dialog.dismiss(); });
        save.setOnClickListener(v -> {
            Dialog current = dialog.getDialog();
            if(state.scopeNeedsExplicitSelection&&!state.scopeSelectionTouched){
                ExpenseCategoryEntity chosen=categoryAt(state,state.category.getSelectedItemPosition());
                state.scopeWarning.setText("The stored " + capacityLabel(template.recorderCapacity) + " role is no longer in scope for " + (chosen==null?"this category":chosen.name) + " — pick a role in scope or widen the scope on Categories & thresholds.");
                state.scopeWarning.setVisibility(View.VISIBLE);
                return;
            }
            if (current != null) RecurringTemplatesScreen.saveEditor(h, current, state, template);
        });
        dialog.onClosed = () -> {
            h.recurringEditorOpen=false;
            if (activeEditor == state) activeEditor = null;
            if (!state.saved) {
                h.recurringTemplatesOpen=true;
                h.recurringTemplateDetailOpen = template!=null;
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
            state.contractStatus.setText("NOT STORED YET");
            state.contractStatus.setTextColor(MUTED);
        }
        state.stagedContract = name;
    }
    private static Spinner formPicker(FinanceHubActivity h, LinearLayout body, String label, List<String> options) {
        formLabel(h, body, label);
        Spinner picker = new Spinner(h, Spinner.MODE_DROPDOWN);
        picker.setAdapter(pickerAdapter(h, picker, options));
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
        picker.setDropDownHorizontalOffset(h.dp(8));
        picker.setDropDownWidth(-1);
        picker.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            if (width > h.dp(16)) picker.setDropDownWidth(width - h.dp(16));
        });
        body.addView(picker, top(h, 6));
        return picker;
    }

    private static void setSpinnerItems(Spinner picker, List<String> labels, int selection) {
        FinanceHubActivity h = (FinanceHubActivity) picker.getContext();
        picker.setAdapter(pickerAdapter(h, picker, labels));
        picker.setSelection(Math.max(0, Math.min(selection, labels.size() - 1)));
    }

    private static ArrayAdapter<String> pickerAdapter(FinanceHubActivity h, Spinner picker, List<String> options) {
        return new ArrayAdapter<String>(h, android.R.layout.simple_spinner_item, options) {
            private TextView row(int position, boolean dropdown) {
                TextView text = h.label(String.valueOf(getItem(position)), 15,
                        dropdown && position == picker.getSelectedItemPosition() ? GREEN : FinanceHubState.INK, dropdown && position == picker.getSelectedItemPosition());
                text.setGravity(Gravity.CENTER_VERTICAL);
                text.setSingleLine(!dropdown);
                text.setMaxLines(dropdown ? 2 : 1);
                text.setEllipsize(dropdown ? android.text.TextUtils.TruncateAt.END : android.text.TextUtils.TruncateAt.END);
                text.setPadding(h.dp(16), h.dp(dropdown ? 9 : 0), h.dp(16), h.dp(dropdown ? 9 : 0));
                text.setMinHeight(h.dp(dropdown ? 52 : 56));
                if (dropdown) {
                    text.setBackgroundColor(Color.TRANSPARENT);
                    if (position == picker.getSelectedItemPosition()) {
                        text.setBackground(h.bg(PALE_GREEN, 10));
                    }
                    text.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2));
                }
                return text;
            }
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) { return row(position, false); }
            @Override public View getDropDownView(int position, View convertView, android.view.ViewGroup parent) { return row(position, true); }
        };
    }

    private static void setSpinnerValue(Spinner picker, String value) {
        if (value == null) return;
        for (int i = 0; i < picker.getCount(); i++) if (value.equalsIgnoreCase(String.valueOf(picker.getItemAtPosition(i)))) { picker.setSelection(i); return; }
    }

    static void validation(EditorState state, String message) {
        clearInlineErrors(state);
        state.validation.setText(message);
        state.validation.setVisibility(View.VISIBLE);
        View target = null;
        if (message.startsWith("Enter a title")) target = state.titleInput;
        else if (message.startsWith("Pick a category")) target = state.category;
        else if (message.startsWith("Enter a guide")) target = state.guide;
        else if (message.startsWith("The last draft")) target = state.endDate;
        else if (message.startsWith("Pick the recorder") || message.startsWith("The ")) target = state.recorder;
        else if (message.startsWith("Guide above")) target = state.authorisationRef;
        else if (message.startsWith("Pick or enter")) target = state.payee.getSelectedItemPosition() == state.suppliers.size() + 1 ? state.oneOffPayee : state.payee;
        if (target != null) {
            TextView inline = state.inlineErrors.get(target);
            if (inline == null && target.getParent() instanceof LinearLayout) {
                inline = state.h.label(message, 13, 0xffb3402a, true);
                ((LinearLayout)target.getParent()).addView(inline, ((LinearLayout)target.getParent()).indexOfChild(target) + 1, top(state.h, 5));
                state.inlineErrors.put(target, inline);
            }
            if (inline != null) { inline.setText(message); inline.setVisibility(View.VISIBLE); }
            target.requestFocus();
            final View field = target;
            android.widget.ScrollView scroll = findScroll(field.getParent() instanceof View ? (View)field.getParent() : null);
            if (scroll != null) field.post(() -> scroll.smoothScrollTo(0, Math.max(0, field.getTop() - 24)));
        }
        state.currentErrorTarget = target;
    }

    static void serverFailure(EditorState state, String message) {
        clearInlineErrors(state);
        state.currentErrorTarget = null;
        state.validation.setText(message);
        state.validation.setVisibility(View.VISIBLE);
    }

    static String failureMessage(Throwable error, boolean change) {
        Throwable cause = error;
        com.google.firebase.firestore.FirebaseFirestoreException firestore = null;
        while (cause != null) {
            if (cause instanceof com.google.firebase.firestore.FirebaseFirestoreException) {
                firestore = (com.google.firebase.firestore.FirebaseFirestoreException) cause;
                break;
            }
            if (cause.getCause() == cause) break;
            cause = cause.getCause();
        }
        String code = firestore == null ? "OTHER" : firestore.getCode().name();
        android.util.Log.e("RecurringTemplateSave", "operation=" + (change ? "templateChange" : "templateSave") + " code=" + code, error);
        if (firestore != null && firestore.getCode() == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            return change
                    ? "The server refused this change. Nothing was changed — the template rules may not be deployed yet. Tell the builder: PERMISSION_DENIED on recurring template change."
                    : "The server refused this save. Nothing was changed — the template rules may not be deployed yet. Tell the builder: PERMISSION_DENIED on recurring template save.";
        }
        if ((firestore != null && (firestore.getCode() == com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE
                || firestore.getCode() == com.google.firebase.firestore.FirebaseFirestoreException.Code.DEADLINE_EXCEEDED))
                || cause instanceof java.util.concurrent.TimeoutException) {
            return change
                    ? "Could not reach the server. Nothing was changed — check the connection and try this change again."
                    : "Could not reach the server. Nothing was changed — check the connection and save again.";
        }
        return change
                ? "Could not save this change. Nothing was changed — save again, and tell the builder if it repeats."
                : "Could not save the template. Nothing was changed — save again, and tell the builder if it repeats.";
    }

    private static void clearInlineErrors(EditorState state) {
        for (TextView error : state.inlineErrors.values()) error.setVisibility(View.GONE);
    }

    private static void clearErrorFor(EditorState state, View field) {
        if (field == null) return;
        TextView inline = state.inlineErrors.get(field);
        if (inline != null) inline.setVisibility(View.GONE);
        if (state.currentErrorTarget == field) {
            state.currentErrorTarget = null;
            state.validation.setText("");
            state.validation.setVisibility(View.GONE);
        }
    }

    private static void bindErrorClear(EditorState state, View... fields) {
        for (View field : fields) {
            if (field instanceof EditText) {
                ((EditText) field).addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) { clearErrorFor(state, field); }
                    @Override public void afterTextChanged(android.text.Editable s) { }
                });
            } else if (field != null) {
                field.setOnTouchListener((v, event) -> {
                    if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) clearErrorFor(state, field);
                    return false;
                });
            }
        }
    }

    private static void bindSpinnerErrorClear(EditorState state, Spinner... fields) {
        for (Spinner field : fields) field.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            int previous = -1;
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (previous != position) clearErrorFor(state, field);
                previous = position;
            }
        });
    }

    private static android.widget.ScrollView findScroll(View view) { while (view != null) { if (view instanceof android.widget.ScrollView) return (android.widget.ScrollView)view; if (!(view.getParent() instanceof View)) break; view=(View)view.getParent(); } return null; }

    private static void updateEvidenceCopy(EditorState state, ExpenseCategoryEntity category) {
        if (state.evidenceRow == null || state.evidenceRow.getChildCount() < 2) return;
        View copy=state.evidenceRow.getChildAt(1);
        if (!(copy instanceof LinearLayout) || ((LinearLayout)copy).getChildCount() < 2) return;
        View explanationView=((LinearLayout)copy).getChildAt(1);
        if (!(explanationView instanceof TextView)) return;
        TextView explanation=(TextView)explanationView;
        if (!state.evidence) explanation.setText("Off — by the normal receipt threshold");
        else if (state.evidenceTouched) explanation.setText("On — evidence at any amount, set for this template");
        else explanation.setText("On — evidence at any amount, initialised from " + (category == null ? "category" : category.name) + "; a chief may override it for this template");
    }

    static final class EditorState {
        final FinanceHubActivity h;
        final Template template;
        final List<ExpenseCategoryEntity> categories;
        final List<UserEntity> users;
        final List<SupplierEntity> suppliers;
        List<String> eligibleRecorderCapacities = new ArrayList<>();
        boolean scopeNeedsExplicitSelection, scopeSelectionTouched;
        EditText titleInput, oneOffPayee, guide, guideNote, authorisationRef;
        Spinner category, payee, frequency, recorder, allocation;
        TextView categoryHelper, firstDue, endDate, endDateHint, endDateLabel, oneOffPayeeLabel, recorderHelper, scopeWarning, contractLabel, contractStatus, validation, onSaveDue;
        View currentErrorTarget;
        android.widget.Button saveButton, cancelButton;
        LinearLayout evidenceRow;
        boolean ends, evidence, saving;
        String confirmedDueDate="";
        Runnable updateDueCopy;
        boolean evidenceTouched, saved;
        boolean syncingEvidence;
        String stagedContract;
        final java.util.Map<View,TextView> inlineErrors = new java.util.IdentityHashMap<>();
        EditorState(FinanceHubActivity h, Template template, List<ExpenseCategoryEntity> categories, List<UserEntity> users, List<SupplierEntity> suppliers) {
            this.h=h; this.template = template; this.categories = categories; this.users = users; this.suppliers = suppliers;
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

        @Override protected int pinnedHeaderChildCount() { return 1; }
        @Override protected boolean shouldSeparateSheetActions() { return false; }
        @Override protected int maxSheetBodyHeightDp() { return 720; }
        @Override protected int sheetBottomInsetDp() { return 24; }

        @Override public void onDismiss(@NonNull DialogInterface dialog) {
            super.onDismiss(dialog);
            if (onClosed != null) onClosed.run();
        }
    }

    private static android.widget.Button sheetAction(FinanceHubActivity h, String text, int background, int foreground) {
        android.widget.Button button = new android.widget.Button(h);
        button.setText(text); button.setTextSize(15); button.setTextColor(foreground); button.setAllCaps(false);
        button.setTypeface(button.getTypeface(), android.graphics.Typeface.BOLD);
        button.setMinHeight(h.dp(56)); button.setPadding(h.dp(10), 0, h.dp(10), 0);
        button.setBackground(outline(h, background, background, 30));
        return button;
    }


}
