package com.afrinuts.farmos.ui.traceability;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.repository.BatchTraceabilityRepository;
import com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity;
import com.afrinuts.farmos.utils.BulkQRGenerator;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TraceabilityFragment extends Fragment {

    public interface OnTraceabilitySelectedListener {
        void onTraceabilitySelected(long traceabilityId);
    }

    private RecyclerView recyclerView;
    private TraceabilityAdapter adapter;
    private ProgressBar progressBar;
    private LinearLayout emptyView;
    private TextView tvTotalBatches;
    private TextView tvExportedBatches;
    private TextView tvTotalWeight;
    private ChipGroup filterChipGroup;
    private FloatingActionButton fabAdd;

    private AppDatabase database;
    private BatchTraceabilityRepository repository;
    private FarmEntity currentFarm;
    private long farmId = -1;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final PortalApiClient portalApiClient = new PortalApiClient();

    private List<BatchTraceabilityEntity> allTraceabilities = new ArrayList<>();
    private List<BatchTraceabilityEntity> filteredTraceabilities = new ArrayList<>();
    private Map<String, PortalApiClient.SaleOfferBatch> saleOfferByBatch = new HashMap<>();
    private Map<String, String> productTypeByBatch = new HashMap<>();
    private Map<String, String> statusByBatch = new HashMap<>();
    private Map<String, String> stageStatusByBatch = new HashMap<>();
    private Map<String, String> displayStatusByBatch = new HashMap<>();
    private Map<String, PortalApiClient.SaleOfferBatch> activeSaleOffers = new HashMap<>();
    private volatile boolean saleOffersLoaded;
    private volatile boolean saleOffersLoading;
    private int offerRequestGeneration;

    private String currentFilter = "ALL"; // ALL, IN_STORE, PROCESSING, PACKED, HELD, SALE_OFFERED, EXPORTED
    private boolean tablet;
    private OnTraceabilitySelectedListener selectionListener;
    private long pendingOpenTraceabilityId = -1;

    @Override
    public void onAttach(@NonNull android.content.Context context) {
        super.onAttach(context);
        if (context instanceof OnTraceabilitySelectedListener) selectionListener = (OnTraceabilitySelectedListener) context;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_traceability, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        database = AppDatabase.getInstance(requireContext());
        initViews(view);
        tablet = getResources().getConfiguration().screenWidthDp >= 600;
        if (tablet) {
            ViewGroup root = (ViewGroup) view;
            android.graphics.drawable.GradientDrawable paneSurface = new android.graphics.drawable.GradientDrawable();
            paneSurface.setColor(android.graphics.Color.WHITE);
            paneSurface.setCornerRadius(getResources().getDisplayMetrics().density * 26f);
            view.setBackground(paneSurface);
            view.setPadding(dp(10), dp(10), dp(10), dp(10));
            if (root.getChildCount() > 0) root.getChildAt(0).setVisibility(View.GONE);
            if (filterChipGroup != null) {
                filterChipGroup.setVisibility(View.VISIBLE);
                filterChipGroup.setSingleLine(false);
                filterChipGroup.setChipSpacingVertical(dp(6));
            }
            if (fabAdd != null) fabAdd.setVisibility(View.GONE);
            recyclerView.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            recyclerView.setClipToOutline(false);
            recyclerView.setPadding(dp(8), dp(8), dp(8), dp(20));
        }
        setupRecyclerView();
        setupFilters();
        setupFab();
        loadFarmData();
    }

    private void initViews(View view) {
        recyclerView = view.findViewById(R.id.recyclerView);
        progressBar = view.findViewById(R.id.progressBar);
        emptyView = view.findViewById(R.id.emptyView);
        tvTotalBatches = view.findViewById(R.id.tvTotalBatches);
        tvExportedBatches = view.findViewById(R.id.tvExportedBatches);
        tvTotalWeight = view.findViewById(R.id.tvTotalWeight);
        filterChipGroup = view.findViewById(R.id.filterChipGroup);
        fabAdd = view.findViewById(R.id.fabAdd);
    }

    private void setupFab() {
        if (fabAdd != null) {
            fabAdd.setOnClickListener(v -> showTraceabilityOptions());
        }
    }

    public void showTraceabilityOptions() {
        if (!com.afrinuts.farmos.utils.AccessMap.canEditTraceability(
                new com.afrinuts.farmos.utils.SessionManager(requireContext()).getUserRole())) return;
        View view = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_traceability_options, null);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setView(view)
                .create();

        view.findViewById(R.id.btnCloseOptions).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btnCancelOptions).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btnOptionScan).setOnClickListener(v -> {
            dialog.dismiss();
            scanQRCode();
        });
        view.findViewById(R.id.btnOptionBulk).setOnClickListener(v -> {
            dialog.dismiss();
            showBulkQRDialog();
        });
        view.findViewById(R.id.btnOptionBatches).setOnClickListener(v -> {
            dialog.dismiss();
            if (requireActivity() instanceof AnalyticsHubActivity) {
                ((AnalyticsHubActivity) requireActivity()).showCreateMasterDialog();
            }
        });
        dialog.setOnShowListener(ignored -> {
            if (dialog.getWindow() != null) {
                android.view.Window window = dialog.getWindow();
                window.setBackgroundDrawableResource(android.R.color.transparent);
                android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
                int width = tablet
                        ? Math.min(dp(620), metrics.widthPixels - dp(48))
                        : (int) (metrics.widthPixels * 0.92f);
                window.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
    }

    public void refreshData() {
        if (repository != null) loadTraceabilities();
        else loadFarmData();
    }

    public void openTraceabilityById(long traceabilityId) {
        pendingOpenTraceabilityId = traceabilityId;
        currentFilter = "ALL";
        if (adapter != null && !allTraceabilities.isEmpty()) applyFilter();
    }

    private void scanQRCode() {
        Intent intent = new Intent(getActivity(), QRScannerActivity.class);
        startActivity(intent);
    }

    private void showBulkQRDialog() {
        showBulkQRDialog(false);
    }

    private void showBulkQRDialog(boolean scrollToBatchList) {
        if (allTraceabilities.isEmpty()) {
            Toast.makeText(getContext(), "No traceability records found", Toast.LENGTH_SHORT).show();
            return;
        }

        BulkQRDialog dialog = BulkQRDialog.newInstance(scrollToBatchList);
        dialog.setOnBulkQRGeneratedListener(pdfFile -> {
            BulkQRGenerator generator = new BulkQRGenerator(requireContext());
            generator.sharePDF(pdfFile);
            Toast.makeText(getContext(), "PDF generated: " + pdfFile.getName(), Toast.LENGTH_SHORT).show();
        });
        dialog.show(getChildFragmentManager(), "BulkQRDialog");
    }

    private void setupRecyclerView() {
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new TraceabilityAdapter(filteredTraceabilities, traceability -> {
            if (tablet && selectionListener != null) {
                adapter.setSelectedTraceabilityId(traceability.getId());
                selectionListener.onTraceabilitySelected(traceability.getId());
            } else {
                Intent intent = new Intent(getActivity(), TraceabilityDetailActivity.class);
                intent.putExtra(TraceabilityDetailActivity.EXTRA_TRACEABILITY_ID, traceability.getId());
                startActivity(intent);
            }
        });
        adapter.setTabletMode(tablet);
        recyclerView.setAdapter(adapter);
    }

    private void setupFilters() {
        Chip chipAll = filterChipGroup.findViewById(R.id.chipAll);
        Chip chipExported = filterChipGroup.findViewById(R.id.chipExported);
        Chip chipProcessing = filterChipGroup.findViewById(R.id.chipProcessing);
        Chip chipSaleOffered = filterChipGroup.findViewById(R.id.chipSaleOffered);
        Chip chipPacked = filterChipGroup.findViewById(R.id.chipPacked);
        Chip chipInStore = filterChipGroup.findViewById(R.id.chipInStore);
        Chip chipHeld = filterChipGroup.findViewById(R.id.chipHeld);

        if (chipAll != null) {
            chipAll.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    currentFilter = "ALL";
                    applyFilter();
                }
            });
        }

        if (chipExported != null) {
            chipExported.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    currentFilter = "EXPORTED";
                    applyFilter();
                }
            });
        }

        if (chipProcessing != null) {
            chipProcessing.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    currentFilter = "PROCESSING";
                    applyFilter();
                }
            });
        }

        if (chipSaleOffered != null) {
            chipSaleOffered.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    currentFilter = "SALE_OFFERED";
                    applyFilter();
                }
            });
        }

        if (chipPacked != null) {
            chipPacked.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    currentFilter = "PACKED";
                    applyFilter();
                }
            });
        }
        if (chipInStore != null) chipInStore.setOnCheckedChangeListener((v, checked) -> { if (checked) { currentFilter="IN_STORE"; applyFilter(); } });
        if (chipHeld != null) chipHeld.setOnCheckedChangeListener((v, checked) -> { if (checked) { currentFilter="HELD"; applyFilter(); } });
    }

    private void loadFarmData() {
        showLoading(true);

        executor.execute(() -> {
            currentFarm = database.farmDao().getFirstFarm();

            if (currentFarm != null) {
                farmId = currentFarm.getId();
                repository = new BatchTraceabilityRepository(requireContext(), farmId);
                loadTraceabilities();
            } else {
                requireActivity().runOnUiThread(() -> {
                    showLoading(false);
                    showEmpty(true);
                });
            }
        });
    }

    private void loadTraceabilities() {
        com.afrinuts.farmos.utils.SessionManager session = new com.afrinuts.farmos.utils.SessionManager(requireContext());
        boolean canRepair = session.isOwner() || session.isCEO() || session.isManager() || session.isComplianceOfficer();
        executor.execute(() -> {
            if (canRepair) repository.repairDuplicateTracesSync(farmId);
            List<BatchTraceabilityEntity> traceabilities = com.afrinuts.farmos.data.repository.TraceVisibility.forDisplay(
                    database, database.batchTraceabilityDao().getByFarmId(farmId));
            Map<String, String> productTypes = new HashMap<>();
            Map<String, String> states = new HashMap<>();
            Map<String, Boolean> hasStages = new HashMap<>();
            Map<String, Boolean> hasPacking = new HashMap<>();
            for (com.afrinuts.farmos.data.local.entity.StageRecordEntity stage : database.stageRecordDao().getAll()) {
                String key = stage.getBatchId();
                hasStages.put(key, true);
                if (stage.getStage() == 9) hasPacking.put(key, true);
            }
            Map<Long,List<com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity>> movesByFarm=new HashMap<>();
            if (traceabilities != null) {
                for (BatchTraceabilityEntity traceability : traceabilities) {
                    Long qualityBatchId = traceability.getQualityBatchId();
                    if (qualityBatchId == null) continue;
                    QualityBatchEntity qualityBatch = database.qualityBatchDao().getBatchById(qualityBatchId);
                    if (qualityBatch == null) continue;
                    String productType = qualityBatch.getProductType();
                    if (com.afrinuts.farmos.utils.DisplayProductType.kernel(qualityBatch, traceability,
                            hasPacking.containsKey(String.valueOf(qualityBatchId)))) productType = "KERNEL";
                    if (productType != null && !productType.trim().isEmpty()) productTypes.put(traceability.getBatchNumber(), productType);
                    String id = String.valueOf(qualityBatchId);
                    String state;
                    List<com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity> moves=movesByFarm.computeIfAbsent(
                            qualityBatch.getFarmId(),farm->database.warehouseDao().moves(farm));
                    if (com.afrinuts.farmos.ui.plant.WarehouseLocationDisplay.dispatched(qualityBatchId,moves)) state="EXPORTED";
                    else if (hasDisposed(batchByIdForTraceability(id)) ) state="DISPOSED";
                    else if ("FAIL".equalsIgnoreCase(qualityBatch.getKernelQcVerdict())) state="HELD";
                    else state = hasPacking.containsKey(id) ? "PACKED" : hasStages.containsKey(id) ? "PROCESSING" : "IN_STORE";
                    states.put(traceability.getBatchNumber(), state);
                    states.put(id, state);
                }
            }

            requireActivity().runOnUiThread(() -> {
                loadSaleOffersIfNeeded();
                allTraceabilities.clear();
                if (traceabilities != null) {
                    allTraceabilities.addAll(traceabilities);
                }
                productTypeByBatch = productTypes;
                stageStatusByBatch = new HashMap<>(states);
                statusByBatch = new HashMap<>(states);
                adapter.setProductTypes(productTypeByBatch);
                adapter.setSaleOffers(saleOfferByBatch);
                adapter.setStatuses(statusByBatch);

                showLoading(false);

                if (allTraceabilities.isEmpty()) {
                    showEmpty(true);
                } else {
                    showEmpty(false);
                    applyFilter();
                }
            });
        });
    }

    private void loadSaleOffersIfNeeded() {
        if (saleOffersLoaded || saleOffersLoading) return;
        saleOffersLoading = true;
        int request = ++offerRequestGeneration;
        portalApiClient.listSaleOffers(new PortalApiClient.SaleOffersCallback() {
            @Override
            public void onSuccess(List<PortalApiClient.SaleOfferBatch> batches) {
                if (request != offerRequestGeneration) return;
                Map<String, PortalApiClient.SaleOfferBatch> offers = new HashMap<>();
                Map<String, PortalApiClient.SaleOfferBatch> active = new HashMap<>();
                if (batches != null) {
                    for (PortalApiClient.SaleOfferBatch batch : batches) {
                        if (batch.batchId == null) continue;
                        String key = offerKey(batch.batchId);
                        if (key.isEmpty()) continue;
                        if (isActiveOffer(batch.status)) {
                            active.put(key, batch);
                            offers.put(key, batch);
                        } else if (!offers.containsKey(key)) offers.put(key, batch);
                    }
                }
                saleOfferByBatch = offers;
                activeSaleOffers = active;
                saleOffersLoaded = true;
                saleOffersLoading = false;
                if (!isAdded() || adapter == null) return;
                adapter.setSaleOffers(saleOfferByBatch);
                adapter.setProductTypes(productTypeByBatch);
                adapter.setStatuses(statusByBatch);
                adapter.setDisplayStatuses(displayStatusByBatch);
                if (!allTraceabilities.isEmpty()) applyFilter();
            }

            @Override
            public void onError(String message) {
                if (request != offerRequestGeneration) return;
                // Keep the local list usable and retry on the next resume.
                saleOffersLoading = false;
            }
        });
    }

    static String offerKey(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT).replaceFirst("^LOT-", "");
    }

    static PortalApiClient.SaleOfferBatch offerFor(Map<String, PortalApiClient.SaleOfferBatch> offers,
                                                  String batchNumber, String id) {
        PortalApiClient.SaleOfferBatch offer = offers.get(offerKey(batchNumber));
        return offer != null ? offer : offers.get(offerKey(id));
    }

    private boolean isActiveOffer(String status) {
        if (status == null) return false;
        String value = status.trim().toUpperCase(Locale.ROOT);
        return value.equals("PENDING") || value.equals("SENT") || value.equals("ACCEPTED");
    }

    private void applyFilter() {
        filteredTraceabilities.clear();
        statusByBatch.clear();
        displayStatusByBatch.clear();

        for (BatchTraceabilityEntity traceability : allTraceabilities) {
            Long id = traceability.getQualityBatchId();
            String idKey = id == null ? "" : String.valueOf(id);
            String batchKey = traceability.getBatchNumber();
            String storedState=stageStatusByBatch.getOrDefault(idKey,stageStatusByBatch.getOrDefault(batchKey,"IN_STORE"));
            PortalApiClient.SaleOfferBatch offer = offerFor(activeSaleOffers, batchKey, idKey);
            boolean hasServerState = offer != null && offer.saleStateAvailable;
            com.afrinuts.farmos.utils.TraceabilityListStatus.Result result =
                    com.afrinuts.farmos.utils.TraceabilityListStatus.resolve(storedState, hasServerState,
                            offer == null ? null : offer.saleState, offer != null && offer.approved,
                            offer != null && offer.upfrontWaived, offer == null ? 0 : offer.expectedUpfront,
                            offer == null ? 0 : offer.receivedUpfront, offer == null ? null : offer.status);
            String state = result.filterState;
            statusByBatch.put(idKey, state);
            statusByBatch.put(batchKey, state);
            displayStatusByBatch.put(idKey, result.label);
            displayStatusByBatch.put(batchKey, result.label);

            if ("ALL".equals(currentFilter) || state.equals(currentFilter) || ("HELD".equals(currentFilter)&&"DISPOSED".equals(state))) {
                filteredTraceabilities.add(traceability);
            }
        }

        if ("SALE_OFFERED".equals(currentFilter)) {
            Collections.sort(filteredTraceabilities, Comparator
                    .comparing((BatchTraceabilityEntity traceability) -> {
                        PortalApiClient.SaleOfferBatch offer = offerFor(activeSaleOffers, traceability.getBatchNumber(), String.valueOf(traceability.getQualityBatchId()));
                        return offer == null || offer.buyerName == null ? "" : offer.buyerName;
                    }, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(traceability -> traceability.getBatchNumber() == null
                            ? "" : traceability.getBatchNumber(), String.CASE_INSENSITIVE_ORDER));
        }

        adapter.setCurrentFilter(currentFilter);
        adapter.setStatuses(statusByBatch);
        adapter.setDisplayStatuses(displayStatusByBatch);
        adapter.updateTraceabilities(filteredTraceabilities);
        if (tablet) {
            long selectedId = -1;
            for (BatchTraceabilityEntity traceability : filteredTraceabilities) {
                if (traceability.getId() == pendingOpenTraceabilityId) {
                    selectedId = pendingOpenTraceabilityId;
                    break;
                }
            }
            if (selectedId < 0 && !filteredTraceabilities.isEmpty()) {
                selectedId = filteredTraceabilities.get(0).getId();
            }
            pendingOpenTraceabilityId = -1;
            adapter.setSelectedTraceabilityId(selectedId);
            if (selectionListener != null) selectionListener.onTraceabilitySelected(selectedId);
        }
        recyclerView.setVisibility(View.VISIBLE);
        updateSummaryStats();
    }

    private boolean hasDisposed(QualityBatchEntity batch) {
        if (batch == null) return false;
        for (com.afrinuts.farmos.data.local.entity.StageRecordEntity record : database.stageRecordDao().getByBatchId(String.valueOf(batch.getId()))) {
            if (record.getStage()!=9) continue;
            try { JsonArray events=JsonParser.parseString(record.getCorrectionsJson()).getAsJsonArray(); for(int i=events.size()-1;i>=0;i--){JsonObject event=events.get(i).getAsJsonObject();if(event.has("event")&&"DISPOSED".equals(event.get("event").getAsString()))return true;} }
            catch(Exception ignored) { }
        }
        return false;
    }

    private QualityBatchEntity batchByIdForTraceability(String id) { try{return database.qualityBatchDao().getBatchById(Long.parseLong(id));}catch(Exception ignored){return null;} }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void updateSummaryStats() {
        int total = allTraceabilities.size();
        int exported = 0;
        double totalWeight = 0;

        for (BatchTraceabilityEntity traceability : allTraceabilities) {
            if ("EXPORTED".equals(statusByBatch.get(traceability.getBatchNumber()))) exported++;
            totalWeight += traceability.getWeightKg();
        }

        tvTotalBatches.setText(String.valueOf(total));
        tvExportedBatches.setText(String.valueOf(exported));
        tvTotalWeight.setText(String.format(Locale.getDefault(), "%,.0f", totalWeight));
    }

    private void showLoading(boolean show) {
        requireActivity().runOnUiThread(() -> {
            if (progressBar != null) {
                progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
            }
            if (recyclerView != null) {
                recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
            }
            if (emptyView != null) {
                emptyView.setVisibility(View.GONE);
            }
        });
    }

    private void showEmpty(boolean show) {
        requireActivity().runOnUiThread(() -> {
            if (emptyView != null) {
                emptyView.setVisibility(show ? View.VISIBLE : View.GONE);
            }
            if (recyclerView != null) {
                recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
            }
            if (progressBar != null) {
                progressBar.setVisibility(View.GONE);
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (currentFarm != null) {
            // Portal approvals can change while Trace is in the background.
            ++offerRequestGeneration;
            saleOffersLoaded = false;
            saleOffersLoading = false;
            loadSaleOffersIfNeeded();
            loadTraceabilities();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (repository != null) {
            repository.shutdown();
        }
        executor.shutdown();
    }
}
