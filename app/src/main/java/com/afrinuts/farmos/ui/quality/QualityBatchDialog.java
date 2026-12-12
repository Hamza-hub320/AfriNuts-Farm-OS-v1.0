package com.afrinuts.farmos.ui.quality;

import static android.content.ContentValues.TAG;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.repository.QualityBatchRepository;
import com.afrinuts.farmos.data.repository.SupplierRepository;
import com.afrinuts.farmos.utils.BatchNumberGenerator;
import com.afrinuts.farmos.utils.QualityGradeCalculator;
import com.afrinuts.farmos.utils.TraceabilityAutoCreator;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import androidx.appcompat.widget.SwitchCompat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class QualityBatchDialog extends com.afrinuts.farmos.ui.farm.FarmDialogFragment {

    private static final String ARG_FARM_ID = "farm_id";
    private static final String ARG_EDIT_MODE = "edit_mode";
    private static final String ARG_BATCH_ID = "batch_id";

    private long farmId;
    private boolean isEditMode = false;
    private long batchId = -1;
    private QualityBatchEntity existingBatch;
    private String businessRoles = "";
    private boolean businessRolesLoaded;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private QualityBatchRepository qualityBatchRepository;
    private SupplierRepository supplierRepository;

    // UI Elements
    private TextInputEditText etBatchNumber;
    private TextInputEditText etProcessingDate;
    private TextInputEditText etMoistureContent;
    private TextInputEditText etNutCount;
    private TextInputEditText etDefectiveRate;
    private TextInputEditText etKernelRatio;
    private TextInputEditText etKernelOutputKg;
    private TextInputEditText etWeightKg;
    private TextInputEditText etAflatoxin;
    private TextInputEditText etAflatoxinB1;
    private TextInputEditText etBrokenKernels;
    private TextInputEditText etLead;
    private TextInputEditText etPesticideSubstance;
    private TextInputEditText etPesticideResidue;
    private TextInputEditText etHeavyMetals;
    private TextInputEditText etComputedGrade;
    private TextInputEditText etComputedScore;
    private TextInputEditText etNotes;

    // Selection fields
    private MaterialAutoCompleteTextView etSupplier;
    private MaterialAutoCompleteTextView etDeliveryBatch;

    // Auto-populated fields (read-only)
    private TextInputEditText etBatchNumberDisplay;
    private TextInputEditText etProcessingDateDisplay;
    private TextInputEditText etHarvestDateDisplay;
    private TextInputEditText etWeightKgDisplay;
    private MaterialAutoCompleteTextView etSourceTypeDisplay;
    private MaterialAutoCompleteTextView etBatchTypeDisplay;

    private List<SupplierEntity> supplierList;
    private List<QualityBatchEntity> deliveryBatches = new ArrayList<>();

    private Calendar selectedDate = Calendar.getInstance();
    private Calendar selectedHarvestDate;
    private QualityBatchEntity selectedDeliveryBatch;

    public interface OnBatchAddedListener {
        void onBatchAdded();
    }

    private OnBatchAddedListener listener;

    public static QualityBatchDialog newInstance(long farmId) {
        QualityBatchDialog dialog = new QualityBatchDialog();
        Bundle args = new Bundle();
        args.putLong(ARG_FARM_ID, farmId);
        args.putBoolean(ARG_EDIT_MODE, false);
        dialog.setArguments(args);
        return dialog;
    }

    public static QualityBatchDialog newEditInstance(long farmId, long batchId) {
        QualityBatchDialog dialog = new QualityBatchDialog();
        Bundle args = new Bundle();
        args.putLong(ARG_FARM_ID, farmId);
        args.putBoolean(ARG_EDIT_MODE, true);
        args.putLong(ARG_BATCH_ID, batchId);
        dialog.setArguments(args);
        return dialog;
    }

    public void setOnBatchAddedListener(OnBatchAddedListener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (getArguments() != null) {
            farmId = getArguments().getLong(ARG_FARM_ID);
            isEditMode = getArguments().getBoolean(ARG_EDIT_MODE, false);
            if (isEditMode) {
                batchId = getArguments().getLong(ARG_BATCH_ID, -1);
            }
        }

        qualityBatchRepository = new QualityBatchRepository(requireContext(), farmId);
        supplierRepository = new SupplierRepository(requireContext(), farmId);
        com.afrinuts.farmos.utils.SessionManager currentSession = new com.afrinuts.farmos.utils.SessionManager(requireContext());
        android.content.Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            try {
                com.afrinuts.farmos.data.local.entity.UserEntity user = com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(appContext).userDao().getUserByUid(currentSession.getUserUid());
                businessRoles = user == null ? "" : user.getBusinessRoles();
            } catch (Exception ignored) { businessRoles = ""; }
            businessRolesLoaded = true;
        });

        if (isEditMode && batchId != -1) {
            executor.execute(() -> {
                existingBatch = qualityBatchRepository.getBatchByIdSync(batchId);
                if (existingBatch != null && existingBatch.getKorPercent() > 0) {
                    requireActivity().runOnUiThread(() -> {
                        Toast.makeText(getContext(),
                                "This batch already has RCN quality data. Use the RCN edit dialog.",
                                Toast.LENGTH_LONG).show();
                        dismiss();
                    });
                    return;
                }
                if (existingBatch != null) {
                    selectedDate.setTimeInMillis(existingBatch.getProcessingDate());
                    if (existingBatch.getHarvestDate() > 0) {
                        selectedHarvestDate = Calendar.getInstance();
                        selectedHarvestDate.setTimeInMillis(existingBatch.getHarvestDate());
                    }
                    requireActivity().runOnUiThread(() -> {
                        if (etBatchNumberDisplay != null) loadExistingData();
                    });
                }
            });
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View view = LayoutInflater.from(getContext()).inflate(R.layout.dialog_quality_batch, null);

        initViews(view);
        setupDatePicker();
        setupSourceTypeDropdown();
        setupBatchTypeDropdown();
        loadSuppliersForDropdown();

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(isEditMode ? "Correct QC" : "Quality check")
                .setView(view)
                .setCancelable(false);

        return builder.create();
    }

    private void initViews(View view) {
        // Selection fields
        etSupplier = view.findViewById(R.id.etSupplier);
        etDeliveryBatch = view.findViewById(R.id.etDeliveryBatch);

        // Read-only display fields (from delivery)
        etBatchNumberDisplay = view.findViewById(R.id.etBatchNumberDisplay);
        etProcessingDateDisplay = view.findViewById(R.id.etProcessingDateDisplay);
        etHarvestDateDisplay = view.findViewById(R.id.etHarvestDateDisplay);
        etWeightKgDisplay = view.findViewById(R.id.etWeightKgDisplay);
        etSourceTypeDisplay = view.findViewById(R.id.etSourceTypeDisplay);
        etBatchTypeDisplay = view.findViewById(R.id.etBatchTypeDisplay);

        // Editable quality fields
        etMoistureContent = view.findViewById(R.id.etMoistureContent);
        etNutCount = view.findViewById(R.id.etNutCount);
        etDefectiveRate = view.findViewById(R.id.etDefectiveRate);
        etKernelRatio = view.findViewById(R.id.etKernelRatio);
        etKernelOutputKg = view.findViewById(R.id.etKernelOutputKg);
        etBrokenKernels = view.findViewById(R.id.etBrokenKernels);
        etAflatoxin = view.findViewById(R.id.etAflatoxin);
        etAflatoxinB1 = view.findViewById(R.id.etAflatoxinB1);
        etLead = view.findViewById(R.id.etLead);
        etPesticideSubstance = view.findViewById(R.id.etPesticideSubstance);
        etPesticideResidue = view.findViewById(R.id.etPesticideResidue);
        etHeavyMetals = view.findViewById(R.id.etHeavyMetals);
        etComputedGrade = view.findViewById(R.id.etComputedGrade);
        etComputedScore = view.findViewById(R.id.etComputedScore);
        etNotes = view.findViewById(R.id.etNotes);
        etComputedGrade.setEnabled(false);
        etComputedGrade.setFocusable(false);
        etComputedScore.setEnabled(false);
        etComputedScore.setFocusable(false);
        etKernelRatio.setEnabled(false);
        etKernelRatio.setFocusable(false);
        TextWatcher previewWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { recomputePreview(); }
            @Override public void afterTextChanged(Editable s) {}
        };
        etMoistureContent.addTextChangedListener(previewWatcher);
        etBrokenKernels.addTextChangedListener(previewWatcher);
        etAflatoxin.addTextChangedListener(previewWatcher);
        etAflatoxinB1.addTextChangedListener(previewWatcher);
        etHeavyMetals.addTextChangedListener(previewWatcher);
        etPesticideResidue.addTextChangedListener(previewWatcher);
        etKernelOutputKg.addTextChangedListener(previewWatcher);


        Button btnCancel = view.findViewById(R.id.btnCancel);
        Button btnSave = view.findViewById(R.id.btnSave);

        btnCancel.setOnClickListener(v -> dismiss());

        if (isEditMode) {
            btnSave.setText("Update Batch");
            btnSave.setOnClickListener(v -> updateBatch());
            loadExistingData();
        } else {
            btnSave.setOnClickListener(v -> saveBatch());
        }

        // Load deliveries when supplier is selected
        etSupplier.setOnItemClickListener((parent, view1, position, id) -> {
            String selectedSupplier = (String) parent.getItemAtPosition(position);
            if (supplierList != null) {
                for (SupplierEntity supplier : supplierList) {
                    String displayName = supplier.getName() + " (" +
                            supplier.getType().getDisplayName() + ")";
                    if (displayName.equals(selectedSupplier)) {
                        loadDeliveryBatchesForSupplier(supplier.getId());
                        break;
                    }
                }
            }
        });

        updateDateLabel();
    }

    private void loadDeliveryBatchesForSupplier(long supplierId) {
        executor.execute(() -> {
            if (qualityBatchRepository != null) {
                deliveryBatches = qualityBatchRepository.getBatchesBySupplierIdSync(supplierId);

                if (getActivity() != null) {
                    final List<QualityBatchEntity> finalBatches = deliveryBatches;

                    getActivity().runOnUiThread(() -> {
                        List<String> batchDisplayNames = new ArrayList<>();
                        for (QualityBatchEntity batch : finalBatches) {
                            batchDisplayNames.add(batch.getBatchNumber() + " - " +
                                    batch.getFormattedDate() + " (" + batch.getWeightKg() + "kg)");
                        }

                        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                                requireContext(),
                                android.R.layout.simple_dropdown_item_1line,
                                batchDisplayNames
                        );
                        etDeliveryBatch.setAdapter(adapter);

                        etDeliveryBatch.setOnItemClickListener((parent, view, position, id) -> {
                            QualityBatchEntity selectedBatch = finalBatches.get(position);
                            if (selectedBatch != null) {
                                selectedDeliveryBatch = selectedBatch;
                                preFillFromDelivery(selectedBatch);
                                recomputePreview();
                            }
                        });
                    });
                }
            }
        });
    }

    private void preFillFromDelivery(QualityBatchEntity deliveryBatch) {
        // Auto-populate read-only fields from delivery
        etBatchNumberDisplay.setText(deliveryBatch.getBatchNumber());
        etProcessingDateDisplay.setText(deliveryBatch.getFormattedDate());
        etWeightKgDisplay.setText(String.valueOf(deliveryBatch.getWeightKg()));
        setHarvestDate(deliveryBatch.getHarvestDate());

        // ✅ FIXED: Removed getIcon() call
        if (deliveryBatch.getSourceType() != null) {
            etSourceTypeDisplay.setText(deliveryBatch.getSourceType().getDisplayName(), false);
        }

        // Set batch type from batch number
        String batchNumber = deliveryBatch.getBatchNumber();
        if (batchNumber.contains("-ORG-")) {
            etBatchTypeDisplay.setText("Organic", false);
        } else if (batchNumber.contains("-CONV-")) {
            etBatchTypeDisplay.setText("Conventional", false);
        }

        // Set notes from delivery
        etNotes.setText(deliveryBatch.getNotes());

        Toast.makeText(getContext(), "Loaded delivery: " + deliveryBatch.getBatchNumber(), Toast.LENGTH_SHORT).show();
    }

    private void setupBatchTypeDropdown() {
        String[] types = {"Organic", "Conventional"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                types
        );
        etBatchTypeDisplay.setAdapter(adapter);
    }

    private void setupSourceTypeDropdown() {
        QualityBatchEntity.SourceType[] types = QualityBatchEntity.SourceType.values();
        String[] typeNames = new String[types.length];

        for (int i = 0; i < types.length; i++) {
            typeNames[i] = types[i].getDisplayName();
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                typeNames
        );

        etSourceTypeDisplay.setAdapter(adapter);
    }

    private void loadSuppliersForDropdown() {
        executor.execute(() -> {
            if (supplierRepository != null) {
                supplierList = supplierRepository.getSuppliersSync();

                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        List<String> supplierNames = new ArrayList<>();
                        for (SupplierEntity supplier : supplierList) {
                            supplierNames.add(supplier.getName() + " (" +
                                    supplier.getType().getDisplayName() + ")");
                        }

                        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                                requireContext(),
                                android.R.layout.simple_dropdown_item_1line,
                                supplierNames
                        );
                        etSupplier.setAdapter(adapter);
                    });
                }
            }
        });
    }

    private void loadExistingData() {
        if (existingBatch == null) return;

        // For edit mode, populate all fields
        etBatchNumberDisplay.setText(existingBatch.getBatchNumber());
        etProcessingDateDisplay.setText(existingBatch.getFormattedDate());
        setHarvestDate(existingBatch.getHarvestDate());
        etWeightKgDisplay.setText(String.valueOf(existingBatch.getWeightKg()));

        if (existingBatch.isKernel()) {
            etMoistureContent.setText(String.valueOf(existingBatch.getKernelMoistureContent()));
            etNutCount.setText(String.valueOf(existingBatch.getKernelNutCountPerKg()));
            etDefectiveRate.setText(String.valueOf(existingBatch.getKernelDefectiveRate()));
        } else {
            etMoistureContent.setText(String.valueOf(existingBatch.getMoistureContent()));
            etNutCount.setText(String.valueOf(existingBatch.getNutCountPerKg()));
            etDefectiveRate.setText(String.valueOf(existingBatch.getDefectiveRate()));
        }
        etKernelRatio.setText(String.valueOf(existingBatch.getKernelRatio()));
        etKernelOutputKg.setText(existingBatch.getKernelOutputKg() > 0
                ? String.valueOf(existingBatch.getKernelOutputKg()) : "");
        etBrokenKernels.setText(String.valueOf(existingBatch.getBrokenKernels()));
        etAflatoxin.setText(String.valueOf(existingBatch.getAflatoxinPpb()));
        etAflatoxinB1.setText(String.valueOf(existingBatch.getAflatoxinB1Ppb()));
        etHeavyMetals.setText(String.valueOf(existingBatch.getHeavyMetalsPpb()));
        etPesticideResidue.setText(String.valueOf(existingBatch.getPesticideResiduePpb()));
        etNotes.setText(existingBatch.getNotes());

        // ✅ FIXED: Removed getIcon() call
        if (existingBatch.getSourceType() != null) {
            etSourceTypeDisplay.setText(existingBatch.getSourceType().getDisplayName(), false);
        }

        String batchNumber = existingBatch.getBatchNumber();
        if (batchNumber.contains("-ORG-")) {
            etBatchTypeDisplay.setText("Organic", false);
        } else if (batchNumber.contains("-CONV-")) {
            etBatchTypeDisplay.setText("Conventional", false);
        }

        QualityBatchEntity.TestResults results =
                QualityBatchEntity.TestResults.fromJson(existingBatch.getTestResults());
        etAflatoxinB1.setText(String.valueOf(results.getAflatoxinB1()));
        etLead.setText(String.valueOf(results.getLead()));
        etPesticideSubstance.setText(results.getPesticideSubstance());
        recomputePreview();
    }

    private double d(TextInputEditText field) {
        if (field == null || TextUtils.isEmpty(field.getText())) return 0;
        try { return Double.parseDouble(field.getText().toString().trim()); }
        catch (NumberFormatException ignored) { return 0; }
    }

    private void recomputePreview() {
        QualityBatchEntity source = isEditMode ? existingBatch : selectedDeliveryBatch;
        if (source == null || etComputedGrade == null) return;
        QualityBatchEntity preview = new QualityBatchEntity(
                source.getFarmId(), source.getBlockId(), source.getSupplierId(), source.getSourceType(),
                source.getBatchNumber(), source.getProcessingDate(), d(etMoistureContent),
                source.getNutCountPerKg(), source.getDefectiveRate(), source.getKernelRatio(),
                source.getWeightKg(), QualityBatchEntity.QualityGrade.STANDARD, source.getNotes());
        preview.setProductType("KERNEL");
        preview.setKernelMoistureContent(d(etMoistureContent));
        int kernelNutCount = 0;
        try {
            kernelNutCount = Integer.parseInt(etNutCount.getText().toString().trim());
        } catch (NumberFormatException ignored) {
        }
        preview.setKernelNutCountPerKg(kernelNutCount);
        preview.setKernelDefectiveRate(d(etDefectiveRate));
        preview.setBrokenKernels(d(etBrokenKernels));
        preview.setAflatoxinPpb(d(etAflatoxin));
        preview.setAflatoxinB1Ppb(d(etAflatoxinB1));
        preview.setHeavyMetalsPpb(d(etHeavyMetals));
        preview.setPesticideResiduePpb(d(etPesticideResidue));
        QualityGradeCalculator.Grade grade = QualityGradeCalculator.grade(preview);
        etComputedGrade.setText(QualityGradeCalculator.toEntityGrade(grade).getDisplayName());
        etComputedScore.setText(String.format(Locale.getDefault(), "%.0f%%", QualityGradeCalculator.kernelScore(preview)));
        double inputKg = source.getWeightKg();
        double outputKg = d(etKernelOutputKg);
        if (inputKg > 0 && outputKg > 0) {
            etKernelRatio.setText(String.format(Locale.getDefault(), "%.1f", outputKg / inputKg * 100));
        }
    }

    private void setupDatePicker() {
        etProcessingDateDisplay.setOnClickListener(v -> showDatePicker());
        etProcessingDateDisplay.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) showDatePicker();
        });
        etHarvestDateDisplay.setOnClickListener(v -> showHarvestDatePicker());
        etHarvestDateDisplay.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) showHarvestDatePicker();
        });
    }

    private void showDatePicker() {
        DatePickerDialog datePickerDialog = new DatePickerDialog(
                requireContext(),
                (view, year, month, dayOfMonth) -> {
                    selectedDate.set(Calendar.YEAR, year);
                    selectedDate.set(Calendar.MONTH, month);
                    selectedDate.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                    updateDateLabel();
                },
                selectedDate.get(Calendar.YEAR),
                selectedDate.get(Calendar.MONTH),
                selectedDate.get(Calendar.DAY_OF_MONTH)
        );
        datePickerDialog.show();
    }

    private void updateDateLabel() {
        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
        etProcessingDateDisplay.setText(sdf.format(selectedDate.getTime()));
    }

    private void showHarvestDatePicker() {
        Calendar initial = selectedHarvestDate == null ? Calendar.getInstance() : selectedHarvestDate;
        new DatePickerDialog(requireContext(), (picker, year, month, dayOfMonth) -> {
            selectedHarvestDate = Calendar.getInstance();
            selectedHarvestDate.set(year, month, dayOfMonth, 12, 0, 0);
            selectedHarvestDate.set(Calendar.MILLISECOND, 0);
            updateHarvestDateLabel();
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void setHarvestDate(long timestamp) {
        if (timestamp > 0) {
            selectedHarvestDate = Calendar.getInstance();
            selectedHarvestDate.setTimeInMillis(timestamp);
        } else {
            selectedHarvestDate = null;
        }
        updateHarvestDateLabel();
    }

    private void updateHarvestDateLabel() {
        if (etHarvestDateDisplay == null) return;
        if (selectedHarvestDate == null) {
            etHarvestDateDisplay.setText("");
        } else {
            etHarvestDateDisplay.setText(new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
                    .format(selectedHarvestDate.getTime()));
        }
    }

    private void saveBatch() {
        if (!canRecordKernelQc()) { showKernelQcBlocked(); return; }
        if (!validateInputs()) return;

        try {
            double moisture = Double.parseDouble(etMoistureContent.getText().toString().trim());
            int nutCount = Integer.parseInt(etNutCount.getText().toString().trim());
            double defective = Double.parseDouble(etDefectiveRate.getText().toString().trim());
            String batchNumber = etBatchNumberDisplay.getText().toString().trim();
            double weight = Double.parseDouble(etWeightKgDisplay.getText().toString().trim());
            double outputKg = d(etKernelOutputKg);
            double kernel = (weight > 0 && outputKg > 0) ? outputKg / weight * 100 : 0;

            long verifiedAt = System.currentTimeMillis();

            final String finalBatchNumber = batchNumber;
            final double broken = d(etBrokenKernels);
            final double aflatoxin = d(etAflatoxin);
            final double aflatoxinB1 = d(etAflatoxinB1);
            final double cadmium = d(etHeavyMetals);
            final double pesticide = d(etPesticideResidue);
            final double lead = d(etLead);
            final String pesticideSubstance = etPesticideSubstance.getText().toString().trim();
            final double finalMoisture = moisture;
            final int finalNutCount = nutCount;
            final double finalDefective = defective;
            final double finalKernel = kernel;
            final double finalOutputKg = outputKg;
            final double finalWeight = weight;
            final String finalNotes = etNotes.getText().toString().trim();
            final long finalHarvestDate = selectedHarvestDate == null ? 0L : selectedHarvestDate.getTimeInMillis();

            QualityBatchEntity.TestResults results = new QualityBatchEntity.TestResults();
            results.setAflatoxin(aflatoxin);
            results.setAflatoxinB1(aflatoxinB1);
            results.setPesticideResidue(pesticide);
            results.setHeavyMetals(cadmium);
            results.setLead(lead);
            results.setPesticideSubstance(pesticideSubstance);
            final String finalTestResults = results.toJson();

            executor.execute(() -> {
                QualityBatchEntity existingBatch = qualityBatchRepository.getBatchByNumberSync(finalBatchNumber);

                if (existingBatch != null) {
                    existingBatch.setKernelMoistureContent(finalMoisture);
                    existingBatch.setKernelNutCountPerKg(finalNutCount);
                    existingBatch.setKernelDefectiveRate(finalDefective);
                    if (finalKernel > 0) existingBatch.setKernelRatio(finalKernel);
                    existingBatch.setKernelOutputKg(finalOutputKg);
                    existingBatch.setProductType("KERNEL");
                    existingBatch.setBrokenKernels(broken);
                    existingBatch.setAflatoxinPpb(aflatoxin);
                    existingBatch.setAflatoxinB1Ppb(aflatoxinB1);
                    existingBatch.setHeavyMetalsPpb(cadmium);
                    existingBatch.setPesticideResiduePpb(pesticide);
                    existingBatch.setInspectionDate(System.currentTimeMillis());
                    existingBatch.setTestResults(finalTestResults);
                    existingBatch.setNotes(finalNotes);
                    existingBatch.setHarvestDate(finalHarvestDate);
                    existingBatch.setUpdatedAt(System.currentTimeMillis());
                    stampKernelQc(existingBatch);

                    qualityBatchRepository.updateBatch(existingBatch, new QualityBatchRepository.RepositoryCallback<Boolean>() {
                        @Override
                        public void onSuccess(Boolean result) {
                            if (getActivity() != null) {
                                getActivity().runOnUiThread(() -> {

                                    TraceabilityAutoCreator autoCreator = new TraceabilityAutoCreator(
                                            getContext(), farmId);
                                    autoCreator.createMissingTraceabilities();

                                    Toast.makeText(getContext(), "Quality metrics updated!", Toast.LENGTH_SHORT).show();
                                    if (listener != null) listener.onBatchAdded();
                                    dismiss();
                                });
                            }
                        }

                        @Override
                        public void onError(String error) {
                            if (getActivity() != null) {
                                getActivity().runOnUiThread(() -> {
                                    Toast.makeText(getContext(), "Error: " + error, Toast.LENGTH_LONG).show();
                                });
                            }
                        }
                    });
                } else {
                    Toast.makeText(getContext(), "Error: Batch not found. Please select a delivery.", Toast.LENGTH_LONG).show();
                }
            });

        } catch (NumberFormatException e) {
            Toast.makeText(getContext(), "Please enter valid numbers", Toast.LENGTH_SHORT).show();
        }
    }

    private void stampKernelQc(QualityBatchEntity batch) {
        if (batch == null || !batch.isKernel()) return;
        com.afrinuts.farmos.utils.SessionManager session = new com.afrinuts.farmos.utils.SessionManager(requireContext());
        batch.setKernelQcDate(System.currentTimeMillis());
        batch.setKernelQcBy(session.getUserName());
        batch.setKernelQcVerdict(com.afrinuts.farmos.utils.QualityGradeCalculator.gradeKernel(batch)
                == com.afrinuts.farmos.utils.QualityGradeCalculator.Grade.REJECT ? "FAIL" : "PASS");
    }

    private void updateBatch() {
        if (!canRecordKernelQc()) { showKernelQcBlocked(); return; }
        if (!validateInputs()) return;

        try {
            double moisture = Double.parseDouble(etMoistureContent.getText().toString().trim());
            int nutCount = Integer.parseInt(etNutCount.getText().toString().trim());
            double defective = Double.parseDouble(etDefectiveRate.getText().toString().trim());
            double weight = Double.parseDouble(etWeightKgDisplay.getText().toString().trim());
            double outputKg = d(etKernelOutputKg);
            double kernel = (weight > 0 && outputKg > 0) ? outputKg / weight * 100 : 0;

            // Placeholder: QualityBatchRepository.applyComputedGrade() derives the saved grade.
            QualityBatchEntity.QualityGrade grade = QualityBatchEntity.QualityGrade.STANDARD;

            QualityBatchEntity.TestResults results = new QualityBatchEntity.TestResults();
            results.setAflatoxin(d(etAflatoxin));
            results.setAflatoxinB1(d(etAflatoxinB1));
            results.setPesticideResidue(d(etPesticideResidue));
            results.setHeavyMetals(d(etHeavyMetals));
            results.setLead(d(etLead));
            results.setPesticideSubstance(etPesticideSubstance.getText().toString().trim());

            // ✅ Get existing batch to preserve sustainability
            final QualityBatchEntity finalExistingBatch = existingBatch;

            QualityBatchEntity updatedBatch = new QualityBatchEntity(
                    farmId,
                    null,                              // blockId
                    existingBatch.getSupplierId(),     // supplierId — from the batch being edited
                    existingBatch.getSourceType(),
                    etBatchNumberDisplay.getText().toString().trim(),
                    selectedDate.getTimeInMillis(),
                    existingBatch.getMoistureContent(),
                    existingBatch.getNutCountPerKg(),
                    existingBatch.getDefectiveRate(),
                    kernel,
                    weight,
                    grade,
                    etNotes.getText().toString().trim()
            );
            updatedBatch.setId(batchId);
            updatedBatch.setIntakeGrade(existingBatch.getIntakeGrade());
            updatedBatch.setIntakeRcnQualityScore(existingBatch.getIntakeRcnQualityScore());
            updatedBatch.setRegradeGrade(existingBatch.getRegradeGrade());
            updatedBatch.setRegradeRcnQualityScore(existingBatch.getRegradeRcnQualityScore());
            updatedBatch.setRegradeDate(existingBatch.getRegradeDate());
            updatedBatch.setRegradeBy(existingBatch.getRegradeBy());
            updatedBatch.setRegradeNote(existingBatch.getRegradeNote());
            updatedBatch.setProductType("KERNEL");
            updatedBatch.setKernelOutputKg(outputKg);
            updatedBatch.setKernelMoistureContent(moisture);
            updatedBatch.setKernelNutCountPerKg(nutCount);
            updatedBatch.setKernelDefectiveRate(defective);
            updatedBatch.setRcnQualityScore(existingBatch.getRcnQualityScore());
            updatedBatch.setMouldyRate(existingBatch.getMouldyRate());
            updatedBatch.setImmatureRate(existingBatch.getImmatureRate());
            updatedBatch.setInsectDamagedRate(existingBatch.getInsectDamagedRate());
            updatedBatch.setShrivelledRate(existingBatch.getShrivelledRate());
            updatedBatch.setForeignMatter(existingBatch.getForeignMatter());
            updatedBatch.setDryingMethod(existingBatch.getDryingMethod());
            updatedBatch.setKorGPerKg(existingBatch.getKorGPerKg());
            updatedBatch.setKorSampleGrams(existingBatch.getKorSampleGrams());
            updatedBatch.setKorKernelGrams(existingBatch.getKorKernelGrams());
            updatedBatch.setInspectionDate(existingBatch.getInspectionDate());
            updatedBatch.setInspectedBy(existingBatch.getInspectedBy());
            updatedBatch.setVerificationCode(existingBatch.getVerificationCode());
            updatedBatch.setBrokenKernels(d(etBrokenKernels));
            updatedBatch.setAflatoxinPpb(d(etAflatoxin));
            updatedBatch.setAflatoxinB1Ppb(d(etAflatoxinB1));
            updatedBatch.setHeavyMetalsPpb(d(etHeavyMetals));
            updatedBatch.setPesticideResiduePpb(d(etPesticideResidue));
            updatedBatch.setHarvestDate(selectedHarvestDate == null ? 0L : selectedHarvestDate.getTimeInMillis());
            updatedBatch.setTestResults(results.toJson());
            stampKernelQc(updatedBatch);

            // ✅ Preserve sustainability fields from existing batch
            updatedBatch.setNoChildLabor(existingBatch.isNoChildLabor());
            updatedBatch.setFarmOsMonitored(existingBatch.isFarmOsMonitored());
            updatedBatch.setFirebreakProtection(existingBatch.isFirebreakProtection());
            updatedBatch.setSustainableHarvesting(existingBatch.isSustainableHarvesting());
            updatedBatch.setVerifiedAt(existingBatch.getVerifiedAt());

            qualityBatchRepository.updateBatch(updatedBatch, QualityBatchRepository.GradeUpdateMode.CORRECTION, null, null, new QualityBatchRepository.RepositoryCallback<Boolean>() {
                @Override
                public void onSuccess(Boolean result) {
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            Toast.makeText(getContext(), "Batch updated successfully!", Toast.LENGTH_SHORT).show();
                            if (listener != null) listener.onBatchAdded();
                            dismiss();
                        });
                    }
                }

                @Override
                public void onError(String error) {
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            Toast.makeText(getContext(), "Error: " + error, Toast.LENGTH_LONG).show();
                        });
                    }
                }
            });

        } catch (NumberFormatException e) {
            Toast.makeText(getContext(), "Please enter valid numbers", Toast.LENGTH_SHORT).show();
        }
    }

    private QualityBatchEntity.SourceType getSourceTypeFromDisplay(String display) {
        for (QualityBatchEntity.SourceType type : QualityBatchEntity.SourceType.values()) {
            if (display.contains(type.getDisplayName())) {
                return type;
            }
        }
        return QualityBatchEntity.SourceType.COOPERATIVE;
    }

    private boolean validateInputs() {
        if (TextUtils.isEmpty(etBatchNumberDisplay.getText())) {
            etBatchNumberDisplay.setError("Please select a delivery");
            Toast.makeText(getContext(), "Please select a delivery first", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (TextUtils.isEmpty(etMoistureContent.getText())) {
            etMoistureContent.setError("Moisture content required");
            return false;
        }
        if (TextUtils.isEmpty(etNutCount.getText())) {
            etNutCount.setError("Nut count required");
            return false;
        }
        if (TextUtils.isEmpty(etDefectiveRate.getText())) {
            etDefectiveRate.setError("Defective rate required");
            return false;
        }
        if (TextUtils.isEmpty(etKernelOutputKg.getText())) {
            etKernelOutputKg.setError("Kernel output required");
            return false;
        }
        TextInputEditText[] requiredKernel = {etBrokenKernels, etAflatoxin, etAflatoxinB1, etHeavyMetals, etPesticideResidue};
        String[] requiredLabels = {"Broken kernels required", "Aflatoxin total required", "Aflatoxin B1 required", "Cadmium required", "Pesticide residue required"};
        for (int i = 0; i < requiredKernel.length; i++) {
            if (TextUtils.isEmpty(requiredKernel[i].getText())) { requiredKernel[i].setError(requiredLabels[i]); return false; }
            try { if (Double.parseDouble(requiredKernel[i].getText().toString().trim()) < 0) throw new NumberFormatException(); }
            catch (Exception e) { requiredKernel[i].setError("Enter a valid non-negative measurement"); return false; }
        }
        return true;
    }

    private boolean canRecordKernelQc() {
        com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role = new com.afrinuts.farmos.utils.SessionManager(requireContext()).getUserRole();
        return businessRolesLoaded && com.afrinuts.farmos.utils.AccessMap.canRecordKernelQc(role, businessRoles);
    }

    private void showKernelQcBlocked() {
        new MaterialAlertDialogBuilder(requireContext()).setTitle("Cannot record Kernel QC")
                .setMessage(!businessRolesLoaded ? "Loading your access details. Please try again in a moment." : "Only QC Officers, Owners, the CEO, and Managers with CFO or COO business roles can record Kernel QC.")
                .setPositiveButton("OK", null).show();
    }
}
