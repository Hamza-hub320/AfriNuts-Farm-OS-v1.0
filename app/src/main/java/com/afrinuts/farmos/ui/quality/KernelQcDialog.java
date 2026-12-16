package com.afrinuts.farmos.ui.quality;

import android.app.Dialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.repository.QualityBatchRepository;
import com.afrinuts.farmos.data.repository.StageRecordRepository;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.QualityGradeCalculator;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Measurement-driven Kernel QC panel for Plant and legacy kernel lots. */
public class KernelQcDialog extends FarmDialogFragment {
    private static final String ARG_FARM = "farm_id";
    private static final String ARG_BATCH = "batch_id";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private QualityBatchEntity batch;
    private String businessRoles = "";
    private View dialogView;
    private TextView preview;
    private Button saveButton;
    private TextInputEditText moisture, broken, nutCount, defective, aflatoxin, b1, cadmium, pesticide, substance, lead;
    private TextInputLayout moistureLayout, brokenLayout, nutLayout, defectiveLayout, aflatoxinLayout, b1Layout, cadmiumLayout, pesticideLayout, leadLayout;
    private OnKernelQcRecorded listener;
    private int failedCorrectionCount;
    private boolean correctiveActionRecorded;
    private boolean metalDetectionFailed;
    private String finalOverrideReason = "";

    public interface OnKernelQcRecorded { void onKernelQcRecorded(); }

    public static KernelQcDialog newInstance(long farmId, long batchId) {
        KernelQcDialog dialog = new KernelQcDialog();
        Bundle args = new Bundle(); args.putLong(ARG_FARM, farmId); args.putLong(ARG_BATCH, batchId);
        dialog.setArguments(args); return dialog;
    }
    public void setOnKernelQcRecorded(OnKernelQcRecorded callback) { listener = callback; }

    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_kernel_qc, null, false);
        bindFields();
        Button cancel = dialogView.findViewById(R.id.btnCancel);
        saveButton = dialogView.findViewById(R.id.btnSave);
        cancel.setOnClickListener(v -> dismiss());
        saveButton.setOnClickListener(v -> savePanel());
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updatePreview(); }
            @Override public void afterTextChanged(Editable s) { }
        };
        for (TextInputEditText field : new TextInputEditText[]{moisture, broken, nutCount, defective, aflatoxin, b1, cadmium, pesticide, lead}) field.addTextChangedListener(watcher);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext()).setView(dialogView);
        AlertDialog dialog = builder.create();
        loadBatch();
        return dialog;
    }

    private void bindFields() {
        moisture = input(R.id.etKernelMoisture); broken = input(R.id.etBroken); nutCount = input(R.id.etNutCount);
        defective = input(R.id.etDefective); aflatoxin = input(R.id.etAflatoxin); b1 = input(R.id.etAflatoxinB1);
        cadmium = input(R.id.etCadmium); pesticide = input(R.id.etPesticide); substance = input(R.id.etSubstance); lead = input(R.id.etLead);
        moistureLayout = layout(R.id.tilKernelMoisture); brokenLayout = layout(R.id.tilBroken); nutLayout = layout(R.id.tilNutCount);
        defectiveLayout = layout(R.id.tilDefective); aflatoxinLayout = layout(R.id.tilAflatoxin); b1Layout = layout(R.id.tilAflatoxinB1);
        cadmiumLayout = layout(R.id.tilCadmium); pesticideLayout = layout(R.id.tilPesticide); leadLayout = layout(R.id.tilLead);
        preview = dialogView.findViewById(R.id.tvDerivedPreview);
    }
    private TextInputEditText input(int id) { return dialogView.findViewById(id); }
    private TextInputLayout layout(int id) { return dialogView.findViewById(id); }

    private void loadBatch() {
        long batchId = getArguments() == null ? -1 : getArguments().getLong(ARG_BATCH, -1);
        long farmId = getArguments() == null ? -1 : getArguments().getLong(ARG_FARM, -1);
        SessionManager session = new SessionManager(requireContext());
        String uid = session.getUserUid();
        android.content.Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(app);
                QualityBatchEntity loaded = db.qualityBatchDao().getBatchById(batchId);
                StageRecordEntity packed = null;
                if (loaded != null) for (StageRecordEntity record : db.stageRecordDao().getByBatchId(String.valueOf(batchId))) if (record.getStage()==9) { packed=record; break; }
                int failedRechecks=0; boolean metalFailed=false; boolean correctiveRecorded=false;
                if(packed!=null) try { JsonArray events=JsonParser.parseString(packed.getCorrectionsJson()).getAsJsonArray(); for(int i=0;i<events.size();i++){JsonObject event=events.get(i).getAsJsonObject();if(event.has("event")&&"QC_RECHECK".equals(event.get("event").getAsString())&&event.has("verdict")){String verdict=event.get("verdict").getAsString();if("PASS".equals(verdict))failedRechecks=0;else if("FAIL".equals(verdict))failedRechecks++;}if(event.has("event")&&"CORRECTIVE_ACTION".equals(event.get("event").getAsString())&&loaded!=null&&event.has("when")&&event.get("when").getAsLong()>loaded.getKernelQcDate())correctiveRecorded=true;}JsonObject data=JsonParser.parseString(packed.getStageDataJson()).getAsJsonObject();if(data.has("Metal detection result"))metalFailed=data.get("Metal detection result").getAsString().toLowerCase(Locale.ROOT).contains("fail"); }catch(Exception ignored){}
                int correctionCount=failedRechecks; boolean metalFail=metalFailed; boolean actionRecorded=correctiveRecorded;
                UserEntity user = db.userDao().getUserByUid(uid);
                String roles = user == null ? "" : user.getBusinessRoles();
                String context = loaded == null ? "" : buildContext(db, loaded, batchId);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (!AccessMap.canRecordKernelQc(session.getUserRole(), roles)) {
                        Toast.makeText(requireContext(), "Only QC Officers, Owners, the CEO, and CFO/COO Managers can record Kernel QC.", Toast.LENGTH_LONG).show();
                        dismiss(); return;
                    }
                    if (loaded == null || loaded.getFarmId() != farmId) {
                        Toast.makeText(requireContext(), "Kernel lot not found.", Toast.LENGTH_LONG).show(); dismiss(); return;
                    }
                    batch = loaded; businessRoles = roles; failedCorrectionCount=correctionCount;correctiveActionRecorded=actionRecorded;metalDetectionFailed=metalFail;
                    prefill();
                    ((TextView) dialogView.findViewById(R.id.tvKernelQcContext)).setText(context);
                    updatePreview();
                    saveButton.setText(batch.getKernelQcDate() > 0 ? "Re-record QC" : "Record QC");
                });
            } catch (Exception e) {
                if (isAdded()) requireActivity().runOnUiThread(() -> { Toast.makeText(requireContext(), "Unable to load Kernel QC lot.", Toast.LENGTH_LONG).show(); dismiss(); });
            }
        });
    }

    private String buildContext(AppDatabase db, QualityBatchEntity loaded, long batchId) {
        String supplier = "";
        if (loaded.getSupplierId() != null) {
            SupplierEntity found = db.supplierDao().getSupplierById(loaded.getSupplierId());
            if (found != null) supplier = " · " + found.getName();
        }
        double output = loaded.getKernelOutputKg();
        if (!loaded.isKernel()) {
            for (StageRecordEntity row : db.stageRecordDao().getByBatchId(String.valueOf(batchId))) if (row.getStage() == 9) output = row.getOutputWeightKg();
        }
        String weight = output > 0 ? String.format(Locale.getDefault(), "%.0f kg", output) : "—";
        String ratio = output > 0 && loaded.getWeightKg() > 0 ? String.format(Locale.getDefault(), " · %.1f%% kernel ratio", output / loaded.getWeightKg() * 100d) : "";
        return loaded.getBatchNumber() + supplier + "\nOutput " + weight + ratio;
    }

    private void prefill() {
        boolean panel = batch.getKernelQcDate() > 0 && batch.getKernelMoistureContent() > 0;
        set(moisture, batch.getKernelMoistureContent(), panel);
        set(broken, batch.getBrokenKernels(), panel);
        set(nutCount, batch.getKernelNutCountPerKg(), panel);
        set(defective, batch.getKernelDefectiveRate(), panel);
        set(aflatoxin, batch.getAflatoxinPpb(), panel);
        set(b1, batch.getAflatoxinB1Ppb(), panel);
        set(cadmium, batch.getHeavyMetalsPpb(), panel);
        set(pesticide, batch.getPesticideResiduePpb(), panel);
        QualityBatchEntity.TestResults results = QualityBatchEntity.TestResults.fromJson(batch.getTestResults());
        set(substance, results.getPesticideSubstance());
        set(lead, results.getLead(), panel);
    }
    private void set(TextInputEditText view, double value, boolean panel) { if (panel || value != 0) view.setText(Double.toString(value)); }
    private void set(TextInputEditText view, int value, boolean panel) { if (panel || value != 0) view.setText(Integer.toString(value)); }
    private void set(TextInputEditText view, String value) { if (value != null && !value.trim().isEmpty()) view.setText(value); }

    private void updatePreview() {
        if (preview == null) return;
        if (!complete()) { preview.setText("Enter all required measurements — verdict is derived, never chosen"); return; }
        try {
            QualityBatchEntity copy = new Gson().fromJson(new Gson().toJson(batch), QualityBatchEntity.class);
            applyFields(copy);
            QualityGradeCalculator.Grade grade = QualityGradeCalculator.gradeKernel(copy);
            String verdict = grade == QualityGradeCalculator.Grade.REJECT ? "FAIL" : "PASS";
            String gradeLabel = grade == QualityGradeCalculator.Grade.PREMIUM ? "Premium" : grade == QualityGradeCalculator.Grade.STANDARD ? "Standard" : "Reject";
            preview.setText("Derived verdict: " + verdict + " · " + gradeLabel + " kernel grade · score " + String.format(Locale.getDefault(), "%.0f", QualityGradeCalculator.kernelScore(copy)));
        } catch (Exception ignored) { preview.setText("Enter all required measurements — verdict is derived, never chosen"); }
    }

    private boolean complete() {
        return validRequired(moisture, 0, 100, true)
                && validRequired(broken, 0, 100, false)
                && validRequired(aflatoxin, 0, Double.MAX_VALUE, false)
                && validRequired(b1, 0, Double.MAX_VALUE, false)
                && validRequired(cadmium, 0, Double.MAX_VALUE, false)
                && validRequired(pesticide, 0, Double.MAX_VALUE, false);
    }
    private boolean validRequired(TextInputEditText field, double min, double max, boolean exclusiveMin) {
        String s = value(field);
        if (s.isEmpty()) return false;
        try {
            double n = Double.parseDouble(s);
            return !Double.isNaN(n) && !Double.isInfinite(n)
                    && (exclusiveMin ? n > min : n >= min) && n <= max;
        } catch (Exception e) { return false; }
    }
    private String value(TextInputEditText field) { return field.getText() == null ? "" : field.getText().toString().trim(); }

    private void savePanel() {
        if (batch == null) return;
        SessionManager session = new SessionManager(requireContext());
        if (!AccessMap.canRecordKernelQc(session.getUserRole(), businessRoles)) {
            Toast.makeText(requireContext(), "You cannot record Kernel QC.", Toast.LENGTH_LONG).show(); dismiss(); return;
        }
        if (batch.getKernelQcDate()>0 && "FAIL".equalsIgnoreCase(batch.getKernelQcVerdict()) && failedCorrectionCount>=2 && finalOverrideReason.trim().isEmpty()) {
            if (session.getUserRole()!=UserEntity.UserRole.CEO && session.getUserRole()!=UserEntity.UserRole.OWNER) { Toast.makeText(requireContext(),"This lot is final after two failed corrections. Owner or CEO override required.",Toast.LENGTH_LONG).show();return; }
            TextInputEditText reason=new TextInputEditText(requireContext());reason.setHint("Owner or CEO override reason (required)");
            new MaterialAlertDialogBuilder(requireContext()).setTitle("Owner or CEO override").setMessage("This lot has failed two corrective QC attempts.").setView(reason).setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,w)->{String value=reason.getText()==null?"":reason.getText().toString().trim();if(value.isEmpty()){Toast.makeText(requireContext(),"A typed reason is required",Toast.LENGTH_LONG).show();return;}finalOverrideReason=value;savePanel();}).show();return;
        }
        clearErrors();
        if (!validateRequired(moisture, moistureLayout, "Required measurement", 0, 100, true)
                | !validateRequired(broken, brokenLayout, "Required measurement", 0, 100, false)
                | !validateRequired(aflatoxin, aflatoxinLayout, "Required measurement", 0, Double.MAX_VALUE, false)
                | !validateRequired(b1, b1Layout, "Required measurement", 0, Double.MAX_VALUE, false)
                | !validateRequired(cadmium, cadmiumLayout, "Required measurement", 0, Double.MAX_VALUE, false)
                | !validateRequired(pesticide, pesticideLayout, "Required measurement", 0, Double.MAX_VALUE, false)) return;
        if (!optionalRange(defective, defectiveLayout, 0, 100)) return;
        if (!optionalRange(cadmium, cadmiumLayout, 0, Double.MAX_VALUE) || !optionalRange(lead, leadLayout, 0, Double.MAX_VALUE)) return;
        if (!value(nutCount).isEmpty()) {
            try { if (Integer.parseInt(value(nutCount)) <= 0) throw new NumberFormatException(); }
            catch (Exception e) { nutLayout.setError("Enter a positive whole number"); return; }
        }
        QualityBatchEntity updated = new Gson().fromJson(new Gson().toJson(batch), QualityBatchEntity.class);
        applyFields(updated);
        updated.setKernelQualityScore(QualityGradeCalculator.kernelScore(updated));
        QualityGradeCalculator.Grade grade = QualityGradeCalculator.gradeKernel(updated);
        updated.setKernelQcVerdict(grade == QualityGradeCalculator.Grade.REJECT || metalDetectionFailed ? "FAIL" : "PASS");
        updated.setKernelQcDate(System.currentTimeMillis()); updated.setKernelQcBy(session.getUserName());
        if (updated.isKernel()) {
            updated.setQualityGrade(QualityGradeCalculator.toEntityGrade(grade));
            updated.setQualityScore(updated.getKernelQualityScore());
        }
        saveButton.setEnabled(false);
        new QualityBatchRepository(requireContext(), updated.getFarmId()).updateKernelQc(updated, new QualityBatchRepository.RepositoryCallback<Boolean>() {
            @Override public void onSuccess(Boolean result) {
                if (!isAdded()) return;
                Toast.makeText(requireContext(), "Kernel QC recorded — " + updated.getKernelQcVerdict() + " derived from measurements", Toast.LENGTH_LONG).show();
                if(batch.getKernelQcDate()>0)appendRecheckAudit(updated);
                if (listener != null) listener.onKernelQcRecorded(); dismiss();
            }
            @Override public void onError(String error) {
                if (!isAdded()) return; saveButton.setEnabled(true);
                Toast.makeText(requireContext(), "Unable to save Kernel QC: " + error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void appendRecheckAudit(QualityBatchEntity updated){
        long id=updated.getId(),farmId=updated.getFarmId();String uid=new SessionManager(requireContext()).getUserUid(),name=new SessionManager(requireContext()).getUserName();android.content.Context app=requireContext().getApplicationContext();
        executor.execute(()->{try{AppDatabase db=AppDatabase.getInstance(app);StageRecordEntity packed=null;for(StageRecordEntity record:db.stageRecordDao().getByBatchId(String.valueOf(id)))if(record.getStage()==9){packed=record;break;}if(packed==null)return;JsonArray events;try{events=JsonParser.parseString(packed.getCorrectionsJson()).getAsJsonArray();}catch(Exception ignored){events=new JsonArray();}JsonObject event=new JsonObject();event.addProperty("event","QC_RECHECK");event.addProperty("verdict",updated.getKernelQcVerdict());event.addProperty("date",updated.getKernelQcDate());event.addProperty("operator",name);event.addProperty("operatorId",uid);event.addProperty("overrideReason",finalOverrideReason);event.addProperty("when",System.currentTimeMillis());events.add(event);packed.setCorrectionsJson(events.toString());new StageRecordRepository(app,farmId).updateStageRecord(packed,new StageRecordRepository.Callback(){public void onSuccess(){}public void onError(String ignored){}});}catch(Exception ignored){}});
    }

    private void applyFields(QualityBatchEntity entity) {
        entity.setKernelMoistureContent(Double.parseDouble(value(moisture)));
        entity.setBrokenKernels(Double.parseDouble(value(broken)));
        entity.setKernelNutCountPerKg(value(nutCount).isEmpty() ? 0 : Integer.parseInt(value(nutCount)));
        entity.setKernelDefectiveRate(value(defective).isEmpty() ? 0 : Double.parseDouble(value(defective)));
        entity.setAflatoxinPpb(Double.parseDouble(value(aflatoxin))); entity.setAflatoxinB1Ppb(Double.parseDouble(value(b1)));
        entity.setHeavyMetalsPpb(Double.parseDouble(value(cadmium))); entity.setPesticideResiduePpb(Double.parseDouble(value(pesticide)));
        QualityBatchEntity.TestResults results = new QualityBatchEntity.TestResults();
        results.setAflatoxin(entity.getAflatoxinPpb()); results.setAflatoxinB1(entity.getAflatoxinB1Ppb());
        results.setPesticideResidue(entity.getPesticideResiduePpb()); results.setHeavyMetals(entity.getHeavyMetalsPpb());
        results.setLead(value(lead).isEmpty() ? 0 : Double.parseDouble(value(lead))); results.setPesticideSubstance(value(substance));
        entity.setTestResults(results.toJson());
    }

    private void clearErrors() { for (TextInputLayout l : new TextInputLayout[]{moistureLayout,brokenLayout,nutLayout,defectiveLayout,aflatoxinLayout,b1Layout,cadmiumLayout,pesticideLayout,leadLayout}) l.setError(null); }
    private boolean validateRequired(TextInputEditText field, TextInputLayout layout, String missing, double min, double max, boolean exclusiveMin) {
        String s = value(field); if (s.isEmpty()) { layout.setError(missing); return false; }
        try { double n = Double.parseDouble(s); if (n < min || (exclusiveMin ? n <= min : false) || n > max) throw new NumberFormatException(); }
        catch (Exception e) { layout.setError(exclusiveMin ? "Must be greater than 0 and at most 100" : "Enter a valid non-negative value"); return false; }
        return true;
    }
    private boolean optionalRange(TextInputEditText field, TextInputLayout layout, double min, double max) {
        String s=value(field); if(s.isEmpty())return true; try{double n=Double.parseDouble(s);if(n<min||n>max)throw new NumberFormatException();return true;}catch(Exception e){layout.setError("Enter a valid value in range");return false;}
    }
}
