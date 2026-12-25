package com.afrinuts.farmos.ui.traceability;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.MasterBatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.repository.BaseRepository;
import com.afrinuts.farmos.data.repository.BulkWeightResolver;
import com.afrinuts.farmos.data.repository.BatchTraceabilityRepository;
import com.afrinuts.farmos.data.repository.MasterTraceabilityRepository;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;

public class CreateMasterTraceabilityDialog extends com.afrinuts.farmos.ui.farm.FarmDialogFragment {

    private AppDatabase database;
    private BatchTraceabilityRepository batchRepository;
    private MasterTraceabilityRepository masterRepository;

    private volatile List<MasterBatchCandidate> availableBatches = new ArrayList<>();
    private volatile boolean batchesLoaded;
    private List<Long> selectedBatchIds = new ArrayList<>();
    private volatile Map<String, Boolean> receivedByBatchNumber = new HashMap<>();
    private final PortalApiClient portalApiClient = new PortalApiClient();
    private List<MasterBatchCandidate> activeBatchCandidates = new ArrayList<>();
    private String activeBatchBuyerFilter = "";
    private AlertDialog activeBatchDialog;
    private boolean receiptCheckInProgress;
    private List<Long> batchSelectionBeforePicker = new ArrayList<>();
    private TextView tvPickerSelectionCount;
    private MasterBatchSelectionAdapter activeBatchAdapter;
    private String lastPrefilledBuyer;
    private String lastPrefilledDestination;
    private String lastPrefilledExportDate;
    private boolean exportDateManuallyChosen;

    private TextInputEditText etShipmentName;
    private TextInputEditText etBuyer;
    private TextInputEditText etDestination;
    private TextInputEditText etExportDate;
    private Button btnSelectBatches;
    private Button btnCreateMaster;
    private Button btnCancel;

    private Calendar selectedDate = Calendar.getInstance();

    public interface OnMasterTraceabilityCreatedListener {
        void onMasterTraceabilityCreated(MasterBatchTraceabilityEntity master);
    }

    private OnMasterTraceabilityCreatedListener listener;

    public static CreateMasterTraceabilityDialog newInstance() {
        return new CreateMasterTraceabilityDialog();
    }

    public void setOnMasterTraceabilityCreatedListener(OnMasterTraceabilityCreatedListener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        database = AppDatabase.getInstance(requireContext());
        batchRepository = new BatchTraceabilityRepository(requireContext(), 1);
        masterRepository = new MasterTraceabilityRepository(requireContext(), 1);

        loadReceivedBatchStatus();

        // Load invoiced batches still available for a bulk shipment.
        new Thread(() -> {
            List<MasterBatchCandidate> eligible = new ArrayList<>();
            List<BatchTraceabilityEntity> all = com.afrinuts.farmos.data.repository.TraceVisibility.forDisplay(
                    database, batchRepository.getAllTraceabilitiesSync());
            if (all != null) {
                for (BatchTraceabilityEntity batch : all) {
                    if (batch == null || batch.getDuplicateOfTraceId() != null || batch.getMasterBatchId() != null
                            || isDispatched(batch) || !isSold(batch)) continue;

                    QualityBatchEntity qualityBatch = batch.getQualityBatchId() == null ? null
                            : database.qualityBatchDao().getBatchById(batch.getQualityBatchId());
                    if (qualityBatch != null && isHeld(qualityBatch)) continue;
                    String productType = qualityBatch == null ? null : qualityBatch.getProductType();
                    String grade = null;
                    if (qualityBatch != null && qualityBatch.getQualityGrade() != null) {
                        grade = qualityBatch.getQualityGrade().name();
                    } else if (!TextUtils.isEmpty(batch.getQualityGrade())) {
                        grade = batch.getQualityGrade();
                    }
                    double weight = BulkWeightResolver.resolve(database, batch);
                    if (weight > 0) eligible.add(new MasterBatchCandidate(batch, productType, grade, weight));
                }
            }
            availableBatches = eligible;
            batchesLoaded = true;
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> {
                    if (btnSelectBatches != null && isAdded()) btnSelectBatches.setEnabled(true);
                });
            }
        }).start();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        com.afrinuts.farmos.utils.SessionManager accessSession = new com.afrinuts.farmos.utils.SessionManager(requireContext());
        if (!com.afrinuts.farmos.utils.AccessMap.canCreateMasterTraceability(accessSession.getUserRole())) {
            android.widget.Toast.makeText(requireContext(), "Only the CEO and Owner can create master traceability.", android.widget.Toast.LENGTH_LONG).show();
            dismissAllowingStateLoss();
            return super.onCreateDialog(savedInstanceState);
        }
        View view = LayoutInflater.from(getContext()).inflate(R.layout.dialog_create_master_traceability, null);

        initViews(view);
        setupDatePicker();

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                .setView(view)
                .setCancelable(false);

        AlertDialog dialog = builder.create();

        return dialog;
    }

    private void initViews(View view) {
        etShipmentName = view.findViewById(R.id.etShipmentName);
        etBuyer = view.findViewById(R.id.etBuyer);
        etDestination = view.findViewById(R.id.etDestination);
        etExportDate = view.findViewById(R.id.etExportDate);
        btnSelectBatches = view.findViewById(R.id.btnSelectBatches);
        btnSelectBatches.setEnabled(batchesLoaded);
        btnCreateMaster = view.findViewById(R.id.btnCreateMaster);
        btnCancel = view.findViewById(R.id.btnCancel);

        btnCancel.setOnClickListener(v -> dismiss());
        btnCreateMaster.setOnClickListener(v -> createMasterTraceability());
        btnSelectBatches.setOnClickListener(v -> showBatchSelectionDialog());

        // Set default date
        updateDateLabel();
    }

    private void setupDatePicker() {
        etExportDate.setOnClickListener(v -> showDatePicker());
        etExportDate.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) showDatePicker();
        });
    }

    private void showDatePicker() {
        DatePickerDialog datePickerDialog = new DatePickerDialog(
                requireContext(),
                (view, year, month, dayOfMonth) -> {
                    selectedDate.set(Calendar.YEAR, year);
                    selectedDate.set(Calendar.MONTH, month);
                    selectedDate.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                    exportDateManuallyChosen = true;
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
        etExportDate.setText(sdf.format(selectedDate.getTime()));
    }

    private void showBatchSelectionDialog() {
        if (!batchesLoaded) return;
        if (availableBatches.isEmpty()) {
            Toast.makeText(getContext(), "No batches available for master traceability", Toast.LENGTH_SHORT).show();
            return;
        }

        activeBatchBuyerFilter = etBuyer.getText() == null ? "" : etBuyer.getText().toString().trim();
        activeBatchCandidates = filterCandidatesForBuyer(activeBatchBuyerFilter);
        filterUnreceived(activeBatchCandidates);
        activeBatchCandidates.sort((first, second) -> Long.compare(
                second.traceability.getProcessingDate(), first.traceability.getProcessingDate()));
        if (activeBatchCandidates.isEmpty()) {
            Toast.makeText(getContext(), "No unassigned, undispatched invoiced batches for this buyer", Toast.LENGTH_SHORT).show();
            return;
        }

        batchSelectionBeforePicker = new ArrayList<>(selectedBatchIds);
        View pickerView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_master_batch_picker, null, false);
        ListView batchList = pickerView.findViewById(R.id.listMasterBatchCandidates);
        tvPickerSelectionCount = pickerView.findViewById(R.id.tvMasterBatchSelectionCount);
        Button selectAll = pickerView.findViewById(R.id.btnMasterSelectAll);
        Button clearAll = pickerView.findViewById(R.id.btnMasterClearAll);
        Button cancel = pickerView.findViewById(R.id.btnMasterPickerCancel);
        Button done = pickerView.findViewById(R.id.btnMasterPickerDone);
        Button close = pickerView.findViewById(R.id.btnMasterPickerClose);
        ImageView headerIcon = pickerView.findViewById(R.id.ivMasterPickerIcon);
        headerIcon.setImageResource(R.drawable.ic_qr_code);
        batchList.setDivider(new ColorDrawable(Color.TRANSPARENT));
        batchList.setDividerHeight(dp(8));
        batchList.setSelector(android.R.color.transparent);
        batchList.setAdapter(new MasterBatchSelectionAdapter(activeBatchCandidates));
        activeBatchAdapter = (MasterBatchSelectionAdapter) batchList.getAdapter();
        updatePickerSelectionCount();
        batchList.setOnItemClickListener((parent, row, position, id) -> {
            MasterBatchCandidate candidate = activeBatchCandidates.get(position);
            Long traceabilityId = candidate.traceability.getId();
            if (selectedBatchIds.contains(traceabilityId)) selectedBatchIds.remove(traceabilityId);
            else selectedBatchIds.add(traceabilityId);
            activeBatchAdapter.notifyDataSetChanged();
            updatePickerSelectionCount();
        });

        activeBatchDialog = new MaterialAlertDialogBuilder(requireContext())
                .setView(pickerView, 0, 0, 0, 0)
                .setCancelable(true)
                .create();
        cancel.setOnClickListener(v -> activeBatchDialog.cancel());
        close.setOnClickListener(v -> activeBatchDialog.cancel());
        selectAll.setOnClickListener(v -> {
            for (MasterBatchCandidate candidate : activeBatchCandidates) {
                Long id = candidate.traceability.getId();
                if (!selectedBatchIds.contains(id)) selectedBatchIds.add(id);
            }
            activeBatchAdapter.notifyDataSetChanged();
            updatePickerSelectionCount();
        });
        clearAll.setOnClickListener(v -> {
            selectedBatchIds.clear();
            activeBatchAdapter.notifyDataSetChanged();
            updatePickerSelectionCount();
        });
        done.setOnClickListener(v -> {
            activeBatchDialog.dismiss();
            updateSelectedCount();
            prefillFieldsFromSelectedBatches();
        });
        activeBatchDialog.setOnCancelListener(dialog -> {
            selectedBatchIds = new ArrayList<>(batchSelectionBeforePicker);
            updateSelectedCount();
        });
        activeBatchDialog.show();
        Window window = activeBatchDialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams params = window.getAttributes();
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            boolean tablet = requireActivity().findViewById(R.id.detailContainer) != null;
            int width = tablet
                    ? Math.min(dp(620), screenWidth - dp(48))
                    : screenWidth - dp(32);
            params.gravity = tablet ? Gravity.CENTER : Gravity.BOTTOM;
            params.y = tablet ? 0 : dp(16);
            window.setAttributes(params);
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void updatePickerSelectionCount() {
        if (tvPickerSelectionCount != null) {
            int visibleSelectedCount = 0;
            for (MasterBatchCandidate candidate : activeBatchCandidates) {
                if (selectedBatchIds.contains(candidate.traceability.getId())) visibleSelectedCount++;
            }
            tvPickerSelectionCount.setText("Select batches (" + visibleSelectedCount
                    + "/" + activeBatchCandidates.size() + ")");
        }
    }

    private void prefillFieldsFromSelectedBatches() {
        String sharedBuyer = null;
        String sharedDestination = null;
        Long sharedExportDate = null;
        boolean buyerConsistent = true;
        boolean destinationConsistent = true;
        boolean dateConsistent = true;
        boolean first = true;

        for (Long selectedId : selectedBatchIds) {
            BatchTraceabilityEntity batch = null;
            for (MasterBatchCandidate candidate : availableBatches) {
                if (candidate.traceability.getId() == selectedId) {
                    batch = candidate.traceability;
                    break;
                }
            }
            if (batch == null) continue;
            String batchBuyer = emptyToNull(batch.getBuyer());
            String batchDestination = emptyToNull(batch.getDestination());
            Long batchExportDate = batch.getExportDate();

            if (first) {
                sharedBuyer = batchBuyer;
                sharedDestination = batchDestination;
                sharedExportDate = batchExportDate != null && batchExportDate > 0 ? batchExportDate : null;
                first = false;
            } else {
                if (!sameText(sharedBuyer, batchBuyer) || batchBuyer == null) buyerConsistent = false;
                if (!sameText(sharedDestination, batchDestination) || batchDestination == null) destinationConsistent = false;
                Long validDate = batchExportDate != null && batchExportDate > 0 ? batchExportDate : null;
                if (sharedExportDate == null || validDate == null || !sameCalendarDate(sharedExportDate, validDate)) {
                    dateConsistent = false;
                }
            }
            if (batchBuyer == null) buyerConsistent = false;
            if (batchDestination == null) destinationConsistent = false;
            if (batchExportDate == null || batchExportDate <= 0) dateConsistent = false;
        }

        if (first) {
            buyerConsistent = false;
            destinationConsistent = false;
            dateConsistent = false;
        }
        String buyerValue = buyerConsistent ? sharedBuyer : null;
        String destinationValue = destinationConsistent ? sharedDestination : null;
        Long dateValue = dateConsistent ? sharedExportDate : null;

        String currentBuyer = textOf(etBuyer);
        if (TextUtils.isEmpty(currentBuyer) || sameText(currentBuyer, lastPrefilledBuyer)) {
            etBuyer.setText(buyerValue == null ? "" : buyerValue);
            lastPrefilledBuyer = buyerValue;
        }
        String currentDestination = textOf(etDestination);
        if (TextUtils.isEmpty(currentDestination) || sameText(currentDestination, lastPrefilledDestination)) {
            etDestination.setText(destinationValue == null ? "" : destinationValue);
            lastPrefilledDestination = destinationValue;
        }
        String currentDate = textOf(etExportDate);
        if (!exportDateManuallyChosen
                && (TextUtils.isEmpty(currentDate) || lastPrefilledExportDate == null
                || sameText(currentDate, lastPrefilledExportDate))) {
            if (dateValue != null) {
                selectedDate.setTimeInMillis(dateValue);
            } else {
                selectedDate = Calendar.getInstance();
            }
            updateDateLabel();
            lastPrefilledExportDate = dateValue == null ? null : textOf(etExportDate);
        }
    }

    private String textOf(TextInputEditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString().trim();
    }

    private String emptyToNull(String value) {
        return TextUtils.isEmpty(value) ? null : value.trim();
    }

    private boolean sameText(String first, String second) {
        return first == null ? second == null : second != null && first.trim().equalsIgnoreCase(second.trim());
    }

    private boolean sameCalendarDate(long firstMillis, long secondMillis) {
        Calendar first = Calendar.getInstance();
        first.setTimeInMillis(firstMillis);
        Calendar second = Calendar.getInstance();
        second.setTimeInMillis(secondMillis);
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR)
                && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR);
    }

    private List<MasterBatchCandidate> filterCandidatesForBuyer(String buyerFilter) {
        List<MasterBatchCandidate> matching = new ArrayList<>();
        for (MasterBatchCandidate candidate : availableBatches) {
            String batchBuyer = candidate.traceability.getBuyer();
            if (TextUtils.isEmpty(buyerFilter) || TextUtils.isEmpty(batchBuyer)
                    || buyerFilter.trim().equalsIgnoreCase(batchBuyer.trim())) {
                matching.add(candidate);
            }
        }
        return matching;
    }

    private void filterUnreceived(List<MasterBatchCandidate> candidates) {
        candidates.removeIf(candidate -> Boolean.TRUE.equals(
                receivedByBatchNumber.get(candidate.traceability.getBatchNumber())));
    }

    private void loadReceivedBatchStatus() {
        portalApiClient.listBatchReceiptStatus(new PortalApiClient.BatchAvailabilityCallback() {
            @Override
            public void onSuccess(Map<String, Boolean> receivedStatuses) {
                receivedByBatchNumber = receivedStatuses == null ? new HashMap<>() : receivedStatuses;
                if (getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (activeBatchDialog == null || !activeBatchDialog.isShowing() || !isAdded()) return;
                    activeBatchCandidates = filterCandidatesForBuyer(activeBatchBuyerFilter);
                    filterUnreceived(activeBatchCandidates);
                    selectedBatchIds.removeIf(id -> {
                        for (MasterBatchCandidate candidate : availableBatches) {
                            if (candidate.traceability.getId() == id
                                    && Boolean.TRUE.equals(receivedByBatchNumber.get(candidate.traceability.getBatchNumber()))) {
                                return true;
                            }
                        }
                        return false;
                    });
                    activeBatchCandidates.sort((first, second) -> Long.compare(
                            second.traceability.getProcessingDate(), first.traceability.getProcessingDate()));
                    activeBatchAdapter.replaceItems(activeBatchCandidates);
                    activeBatchDialog.setTitle("Select Batches for Master");
                });
            }

            @Override
            public void onError(String message) {
                // Receipt lookup is best-effort; the local eligible batches remain usable.
            }
        });
    }

    private void updateSelectedCount() {
        int count = selectedBatchIds.size();
        btnSelectBatches.setText("Select Batches (" + count + " selected)");
    }

    private double bulkWeight(BatchTraceabilityEntity trace) {
        return BulkWeightResolver.resolve(database, trace);
    }

    private boolean isHeld(QualityBatchEntity batch) {
        if (batch.isCancelled() || "FAIL".equalsIgnoreCase(batch.getKernelQcVerdict())) return true;
        boolean regraded = batch.getRegradeGrade() == QualityBatchEntity.QualityGrade.PREMIUM
                || batch.getRegradeGrade() == QualityBatchEntity.QualityGrade.STANDARD;
        if (batch.isRcn() && batch.getQualityGrade() == QualityBatchEntity.QualityGrade.REJECT && !regraded) return true;
        for (com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity location :
                database.warehouseDao().locations(batch.getFarmId())) {
            if ("HELD".equals(location.getZone()) && location.getCurrentBatchId() != null
                    && location.getCurrentBatchId() == batch.getId()) return true;
        }
        return false;
    }

    private boolean isDispatched(BatchTraceabilityEntity batch) {
        Long id=batch.getQualityBatchId();
        if(id==null)return false;
        QualityBatchEntity quality=database.qualityBatchDao().getBatchById(id);
        if(quality==null)return false;
        for(com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity move:database.warehouseDao().moves(quality.getFarmId()))
            if(move.getBatchId()==id && move.getFromCode()!=null && move.getFromCode().startsWith("DSP-")
                    && move.getToCode()==null)return true;
        return false;
    }

    private boolean isSold(BatchTraceabilityEntity batch) {
        if (batch.getRevenueId() != null
                && database.revenueDao().getRevenueById(batch.getRevenueId()) != null) {
            return true;
        }
        Long qualityBatchId = batch.getQualityBatchId();
        if (qualityBatchId == null) return false;
        List<com.afrinuts.farmos.data.local.entity.RevenueEntity> revenues =
                database.revenueDao().getRevenuesByBatchId(qualityBatchId);
        return revenues != null && !revenues.isEmpty();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static class MasterBatchCandidate {
        final BatchTraceabilityEntity traceability;
        final String productType;
        final String grade;
        final double weight;

        MasterBatchCandidate(BatchTraceabilityEntity traceability, String productType, String grade, double weight) {
            this.weight = weight;
            this.traceability = traceability;
            this.productType = productType;
            this.grade = grade;
        }
    }

    private class MasterBatchSelectionAdapter extends BaseAdapter {
        private List<MasterBatchCandidate> items;

        MasterBatchSelectionAdapter(List<MasterBatchCandidate> items) {
            this.items = new ArrayList<>(items);
        }

        void replaceItems(List<MasterBatchCandidate> items) {
            this.items = new ArrayList<>(items);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() { return items.size(); }

        @Override
        public MasterBatchCandidate getItem(int position) { return items.get(position); }

        @Override
        public long getItemId(int position) { return items.get(position).traceability.getId(); }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = convertView == null
                    ? LayoutInflater.from(requireContext()).inflate(R.layout.item_master_batch_selection, parent, false)
                    : convertView;
            MasterBatchCandidate candidate = getItem(position);
            BatchTraceabilityEntity batch = candidate.traceability;
            CheckBox selected = row.findViewById(R.id.checkBatchSelected);
            selected.setClickable(false);
            selected.setFocusable(false);
            TextView number = row.findViewById(R.id.tvMasterBatchNumber);
            TextView product = row.findViewById(R.id.tvMasterProductType);
            TextView grade = row.findViewById(R.id.tvMasterGrade);
            TextView details = row.findViewById(R.id.tvMasterBatchDetails);
            TextView buyer = row.findViewById(R.id.tvMasterBuyer);

            selected.setChecked(selectedBatchIds.contains(batch.getId()));
            number.setText(batch.getBatchNumber());
            details.setText(batch.getFormattedProcessingDate() + " · " + String.format(Locale.getDefault(), "%,.0f kg", candidate.weight));
            buyer.setText(TextUtils.isEmpty(batch.getBuyer()) ? "No buyer" : batch.getBuyer());

            if ("KERNEL".equalsIgnoreCase(candidate.productType)) {
                product.setText("Kernel");
                product.setTextColor(0xFF855D16);
                product.setBackground(pillBackground(0xFFF6EBD6));
                product.setVisibility(View.VISIBLE);
            } else if ("RCN".equalsIgnoreCase(candidate.productType)) {
                product.setText("RCN");
                product.setTextColor(0xFF0A5530);
                product.setBackground(pillBackground(0xFFE2F0E8));
                product.setVisibility(View.VISIBLE);
            } else {
                product.setVisibility(View.GONE);
            }

            if (TextUtils.isEmpty(candidate.grade)) {
                grade.setVisibility(View.GONE);
            } else {
                grade.setText(candidate.grade.toUpperCase(Locale.ROOT));
                grade.setVisibility(View.VISIBLE);
            }
            return row;
        }

        private GradientDrawable pillBackground(int color) {
            GradientDrawable drawable = new GradientDrawable();
            drawable.setColor(color);
            drawable.setCornerRadius(dp(24));
            return drawable;
        }
    }

    private void rejectCreation(String message) {
        if (getActivity() == null) return;
        getActivity().runOnUiThread(() -> {
            if (!isAdded()) return;
            btnCreateMaster.setEnabled(true);
            btnCreateMaster.setText("Create Master");
            Toast.makeText(getContext(), message, Toast.LENGTH_LONG).show();
        });
    }

    private void createMasterTraceability() {
        // Validate inputs
        String shipmentName = etShipmentName.getText().toString().trim();
        if (TextUtils.isEmpty(shipmentName)) {
            etShipmentName.setError("Shipment name is required");
            return;
        }

        String buyer = etBuyer.getText().toString().trim();
        if (TextUtils.isEmpty(buyer)) {
            etBuyer.setError("Buyer name is required");
            return;
        }

        String destination = etDestination.getText().toString().trim();
        if (TextUtils.isEmpty(destination)) {
            etDestination.setError("Destination is required");
            return;
        }

        if (selectedBatchIds.isEmpty()) {
            Toast.makeText(getContext(), "Please select at least one batch", Toast.LENGTH_SHORT).show();
            return;
        }

        if (receiptCheckInProgress) return;
        receiptCheckInProgress = true;
        btnCreateMaster.setEnabled(false);
        btnCreateMaster.setText("Checking...");
        List<Long> selectedIds = new ArrayList<>(selectedBatchIds);
        portalApiClient.listBatchReceiptStatus(new PortalApiClient.BatchAvailabilityCallback() {
            @Override
            public void onSuccess(Map<String, Boolean> receivedStatuses) {
                if (getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (!isAdded()) return;
                    receivedByBatchNumber = receivedStatuses == null ? new HashMap<>() : receivedStatuses;
                    receiptCheckInProgress = false;
                    startMasterCreation(shipmentName, buyer, destination, selectedIds);
                });
            }

            @Override
            public void onError(String message) {
                // Best-effort lookup: retain the last known status and continue.
                if (getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (!isAdded()) return;
                    receiptCheckInProgress = false;
                    startMasterCreation(shipmentName, buyer, destination, selectedIds);
                });
            }
        });
    }

    private void startMasterCreation(String shipmentName, String buyer, String destination, List<Long> selectedIds) {
        btnCreateMaster.setText("Creating...");
        new Thread(() -> {
            try {
                // Re-read and validate every selected batch before creating anything.
                List<BatchTraceabilityEntity> selectedBatches = new ArrayList<>();
                for (Long id : new java.util.LinkedHashSet<>(selectedIds)) {
                    BatchTraceabilityEntity batch = batchRepository.getTraceabilityByIdSync(id);
                    if (!com.afrinuts.farmos.data.repository.TraceVisibility.isVisible(database, batch)) {
                        rejectCreation("A selected batch is no longer available");
                        return;
                    }
                    if (batch.getQualityBatchId() != null) {
                        QualityBatchEntity qualityBatch = database.qualityBatchDao().getBatchById(batch.getQualityBatchId());
                        if (qualityBatch != null && qualityBatch.isCancelled()) {
                            rejectCreation("Cancelled batch cannot be added to a bulk: " + batch.getBatchNumber());
                            return;
                        }
                        if (qualityBatch != null && isHeld(qualityBatch)) {
                            rejectCreation("Held lots cannot be added to a bulk: " + batch.getBatchNumber());
                            return;
                        }
                    }
                    if (batch.getMasterBatchId() != null) {
                        rejectCreation("Batch " + batch.getBatchNumber()
                                + " is already in bulk " + batch.getMasterBatchId());
                        return;
                    }
                    if (isDispatched(batch)) {
                        rejectCreation("Batch " + batch.getBatchNumber()
                                + " has already been dispatched or exported");
                        return;
                    }
                    if (!isSold(batch)) {
                        rejectCreation("Batch " + batch.getBatchNumber()
                                + " needs a revenue record before it can be added to a bulk");
                        return;
                    }
                    if (Boolean.TRUE.equals(receivedByBatchNumber.get(batch.getBatchNumber()))) {
                        rejectCreation("Batch " + batch.getBatchNumber()
                                + " has confirmed receipt and cannot be added to a new bulk");
                        return;
                    }
                    String batchBuyer = batch.getBuyer();
                    if (!TextUtils.isEmpty(batchBuyer) && !batchBuyer.trim().equalsIgnoreCase(buyer)) {
                        rejectCreation("Batch " + batch.getBatchNumber()
                                + " belongs to a different buyer");
                        return;
                    }
                    selectedBatches.add(batch);
                }

                // Prepare master data only after the complete selection passes.
                double totalWeight = 0;
                List<String> batchNumbers = new ArrayList<>();
                List<Long> batchIds = new ArrayList<>();
                List<String> grades = new ArrayList<>();
                List<String> certifications = new ArrayList<>();

                for (BatchTraceabilityEntity batch : selectedBatches) {
                    if (batch != null) {
                        double weight = bulkWeight(batch);
                        if (weight <= 0) {
                            rejectCreation("Packed weight is unavailable for " + batch.getBatchNumber());
                            return;
                        }
                        totalWeight += weight;
                        batchNumbers.add(batch.getBatchNumber());
                        batchIds.add(batch.getId());
                        if (batch.getGrade() != null && !grades.contains(batch.getGrade())) {
                            grades.add(batch.getGrade());
                        }
                        if (batch.getQualityGrade() != null && !grades.contains(batch.getQualityGrade())) {
                            grades.add(batch.getQualityGrade());
                        }
                        // Add certifications if available
                        if (batch.getCertificationIds() != null && !batch.getCertificationIds().isEmpty()) {
                            // Parse certifications if stored
                        }
                    }
                }

                // Create master batch number
                String masterBatchNumber = "MB-" + new SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(new java.util.Date()) +
                        "-" + String.format("%03d", System.currentTimeMillis() % 1000);

                // Create master entity
                MasterBatchTraceabilityEntity master = new MasterBatchTraceabilityEntity(masterBatchNumber, shipmentName);
                master.setTotalWeightKg(totalWeight);
                master.setTotalBatches(selectedBatches.size());
                master.setGrades(String.join(", ", grades));
                master.setCertifications(String.join(", ", certifications));
                master.setBuyer(buyer);
                master.setDestination(destination);
                master.setExportDate(selectedDate.getTimeInMillis());

                // Save to database
                long masterId = masterRepository.insertMasterTraceabilitySync(master);
                master.setId(masterId);

                List<Long> refusedIds = masterRepository.addChildrenToMasterSync(masterBatchNumber, batchIds);
                if (!refusedIds.isEmpty()) {
                    BatchTraceabilityEntity refused =
                            batchRepository.getTraceabilityByIdSync(refusedIds.get(0));
                    String refusedBatch = refused != null
                            ? refused.getBatchNumber() : String.valueOf(refusedIds.get(0));
                    String existingMaster = refused != null ? refused.getMasterBatchId() : null;
                    throw new IllegalStateException(existingMaster != null
                            ? "Batch " + refusedBatch + " is already in bulk " + existingMaster
                            : "Batch " + refusedBatch + " could not be added to the new bulk");
                }

                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        btnCreateMaster.setEnabled(true);
                        btnCreateMaster.setText("Create Master");
                        Toast.makeText(getContext(), "Master traceability created: " + masterBatchNumber, Toast.LENGTH_LONG).show();
                        if (listener != null) {
                            listener.onMasterTraceabilityCreated(master);
                        }
                        dismiss();
                    });
                }

            } catch (Exception e) {
                e.printStackTrace();
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        btnCreateMaster.setEnabled(true);
                        btnCreateMaster.setText("Create Master");
                        Toast.makeText(getContext(), "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                }
            }
        }).start();
    }
}
