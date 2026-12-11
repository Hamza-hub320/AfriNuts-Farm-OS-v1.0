package com.afrinuts.farmos.ui.plant;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.StrictMode;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.PopupMenu;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.repository.StageRecordRepository;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.ui.BaseHubActivity;
import com.afrinuts.farmos.ui.notifications.NotificationBell;
import com.afrinuts.farmos.utils.AccessMap;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

public class PlantHubActivity extends BaseHubActivity implements PlantHomeFragment.Listener {
    private ViewPager2 pager;
    private TabLayout tabs;
    private FloatingActionButton fab;
    private UserEntity localUser;
    private String businessRoles = "";
    private PlantPagerAdapter adapter;
    private LinearLayout detailHost;
    private TextView productionKorValue;
    private TextView lineStatusText;

    @Override protected int getLayoutResourceId() { return R.layout.activity_plant_hub; }
    @Override protected int getCurrentNavItem() { return 5; }

    @Override protected boolean checkRoleAccess() {
        localUser = readCurrentUser();
        businessRoles = localUser == null ? "" : localUser.getBusinessRoles();
        return AccessMap.canOpenHub(5, sessionManager.getUserRole(), businessRoles);
    }

    @Override protected String getAccessDeniedMessage() { return AccessMap.hubDeniedMessage(5); }

    private UserEntity readCurrentUser() {
        StrictMode.ThreadPolicy old = StrictMode.getThreadPolicy();
        try {
            StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder(old).permitAll().build());
            return AppDatabase.getInstance(this).userDao().getUserByUid(sessionManager.getUserUid());
        } catch (Exception e) { return null; }
        finally { StrictMode.setThreadPolicy(old); }
    }

    @Override protected void onHubCreate(Bundle state) {
        getSupportFragmentManager().setFragmentResultListener("plant_stage_saved", this, (key, result) -> { if (adapter != null) adapter.refreshLine(); refreshPlantSummary(); });
        pager = findViewById(R.id.viewPager);
        tabs = findViewById(R.id.tabLayout);
        fab = findViewById(R.id.fabAction);
        detailHost = findViewById(R.id.detailContentContainer);
        TextView date = findViewById(R.id.plantDateText);
        if (date != null) date.setText(new java.text.SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(new java.util.Date()));
        View profile = findViewById(R.id.plantProfileButton);
        wireNotificationBell(R.id.plantNotificationButton);
        if (profile instanceof TextView) ((TextView) profile).setText(new UserEntity(sessionManager.getUserName(), null, null, null, null).getInitials());
        if (profile != null) profile.setOnClickListener(v -> showAccountMenu(profile));
        insertKpisAndLineStatus();
        setupTabs();
        boolean canRecord = AccessMap.canUseFab("RECORD_STAGE", sessionManager.getUserRole(), businessRoles);
        if (fab != null) {
            fab.setVisibility(canRecord ? View.VISIBLE : View.GONE);
            fab.setContentDescription("Record a stage");
            fab.setOnClickListener(v -> openRecordDialog());
            fab.setOnLongClickListener(v -> {
                if (canStartProcessing()) openSendToProcessing();
                return true;
            });
        }
        SyncManager.getInstance(this).init(this, localUser == null ? 1 : localUser.getFarmId(), new SyncManager.SyncListener() {
            public void onSyncStarted() {} public void onSyncCompleted(int count) {} public void onSyncFailed(String error) {}
            public void onOfflineMode() {} public void onOnlineMode() {}
        });
    }

    private void setupTabs() {
        List<String> keys = new ArrayList<>();
        java.util.Collections.addAll(keys, AccessMap.hubTabs(5, sessionManager.getUserRole(), businessRoles));
        adapter = new PlantPagerAdapter(this, keys);
        pager.setAdapter(adapter);
        new TabLayoutMediator(tabs, pager, (tab, position) -> tab.setText(title(keys.get(position)))).attach();
    }

    private String title(String key) { return "LINE".equals(key) ? "Line" : "INVENTORY".equals(key) ? "Inventory" : "Machines"; }

    private void insertKpisAndLineStatus() {
        View tab = findViewById(R.id.tabLayout);
        if (!(tab.getParent() instanceof LinearLayout)) return;
        LinearLayout host = (LinearLayout) tab.getParent();
        int index = host.indexOfChild(tab);
        boolean management = sessionManager.getUserRole() == UserEntity.UserRole.OWNER
                || sessionManager.getUserRole() == UserEntity.UserRole.CEO
                || (sessionManager.getUserRole() == UserEntity.UserRole.MANAGER && hasCfoOrCoo(businessRoles));
        if (management) {
            LinearLayout cards = new LinearLayout(this); cards.setOrientation(LinearLayout.VERTICAL);
            cards.setPadding(0, dp(14), 0, dp(2));
            String[][] data = {{"Packed wholes", "— kg", "Today"}, {"Production KOR", "— g/kg", "Season to date"},
                    {"Capacity utilisation", "—", "Nameplate not set"}, {"RCN cost per kg saleable kernel", "— FCFA", "Season to date"},
                    {"Conversion cost", "— FCFA / kg", "Cost records not yet tracked"}};
            for (int i = 0; i < data.length; i += 2) {
                LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
                row.addView(kpi(data[i]), new LinearLayout.LayoutParams(0, dp(92), 1));
                if (i + 1 < data.length) row.addView(kpi(data[i + 1]), new LinearLayout.LayoutParams(0, dp(92), 1));
                cards.addView(row); if (i + 2 < data.length) { LinearLayout.LayoutParams gap = (LinearLayout.LayoutParams) row.getLayoutParams(); gap.bottomMargin = dp(8); row.setLayoutParams(gap); }
            }
            ViewGroup.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); cards.setLayoutParams(lp); host.addView(cards, index++);
        }
        LinearLayout status = new LinearLayout(this); status.setGravity(Gravity.CENTER_VERTICAL); status.setPadding(dp(16), dp(13), dp(16), dp(13));
        status.setBackgroundResource(R.drawable.bg_nav_active_pill); status.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFE3F0E7));
        lineStatusText = text(sessionManager.getUserRole() == UserEntity.UserRole.SUPERVISOR ? "Capacity utilisation — · Nameplate not set" : "Line status · No lots in process yet.", 14, 0xFF0A5530, true);
        status.addView(lineStatusText); LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2); sp.topMargin = dp(10); sp.bottomMargin = dp(8); status.setLayoutParams(sp); host.addView(status, index);
        refreshPlantSummary();
    }

    private View kpi(String[] item) {
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(14), dp(12), dp(12), dp(10));
        card.setBackgroundResource(R.drawable.bg_farm_summary_white); TextView label = text(item[0], 12, 0xFF59544C, true); TextView value = text(item[1], 21, 0xFF1C1B1A, true); if ("Production KOR".equals(item[0])) productionKorValue = value; TextView sub = text(item[2], 11, 0xFF59544C, true);
        card.addView(label); card.addView(value); card.addView(sub); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(94), 1); p.setMargins(dp(4), dp(4), dp(4), dp(4)); card.setLayoutParams(p); return card;
    }

    private TextView text(String value, int size, int color, boolean bold) { TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color); if (bold) t.setTypeface(null, Typeface.BOLD); return t; }
    private int dp(float n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    private void refreshPlantSummary() {
        final UserEntity user = localUser;
        if (user == null) return;
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(getApplicationContext());
            java.util.Set<String> batchIds = new java.util.HashSet<>();
            for (QualityBatchEntity batch : db.qualityBatchDao().getBatchesByFarmId(user.getFarmId())) batchIds.add(String.valueOf(batch.getId()));
            List<StageRecordEntity> rows = db.stageRecordDao().getAll();
            rows.removeIf(record -> !batchIds.contains(record.getBatchId()));
            java.util.Map<String, StageRecordEntity> latest = new java.util.HashMap<>();
            java.util.Map<String, Double> intake = new java.util.HashMap<>();
            java.util.Map<String, Double> packed = new java.util.HashMap<>();
            for (StageRecordEntity record : rows) {
                StageRecordEntity prior = latest.get(record.getBatchId());
                if (prior == null || record.getStage() > prior.getStage() || (record.getStage() == prior.getStage() && record.getDate() > prior.getDate())) latest.put(record.getBatchId(), record);
                if (record.getStage() == 1) intake.put(record.getBatchId(), record.getInputWeightKg());
                if (record.getStage() == 9) packed.put(record.getBatchId(), record.getOutputWeightKg());
            }
            double issued = 0, packedKg = 0;
            for (String id : packed.keySet()) { issued += intake.getOrDefault(id, 0d); packedKg += packed.get(id); }
            int active = 0, oldestAge = 0; long now = System.currentTimeMillis();
            for (Map.Entry<String, StageRecordEntity> entry : latest.entrySet()) if (entry.getValue().getStage() < 9) {
                active++;
                oldestAge = Math.max(oldestAge, (int) Math.max(0, (now - entry.getValue().getDate()) / 86400000L));
            }
            final String status = active == 0 ? "Line status · No lots in process yet." : "Line running · " + active + " lot" + (active == 1 ? "" : "s") + " · oldest WIP " + oldestAge + " days";
            final String kor = issued > 0 && packedKg > 0 ? String.format(Locale.getDefault(), "%.0f g/kg", packedKg / issued * 1000) : "— g/kg";
            runOnUiThread(() -> {
                if (lineStatusText != null && sessionManager.getUserRole() != UserEntity.UserRole.SUPERVISOR) lineStatusText.setText(status);
                if (productionKorValue != null) productionKorValue.setText(kor);
            });
        }).start();
    }
    private void showAccountMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        if (sessionManager.canManageUsers()) menu.getMenu().add("Team").setOnMenuItemClickListener(i -> { startActivity(new Intent(this, com.afrinuts.farmos.ui.users.UsersListActivity.class)); return true; });
        menu.getMenu().add("Settings").setOnMenuItemClickListener(i -> { startActivity(new Intent(this, com.afrinuts.farmos.ui.settings.SettingsActivity.class)); return true; });
        if (sessionManager.isOwner() || sessionManager.isCEO() || sessionManager.isManager()) menu.getMenu().add("Sync Center").setOnMenuItemClickListener(i -> { startActivity(new Intent(this, com.afrinuts.farmos.ui.sync.SyncCenterActivity.class)); return true; });
        if (AccessMap.canOpenScreen("IntegrityCenterActivity", sessionManager.getUserRole())) menu.getMenu().add("Integrity Center").setOnMenuItemClickListener(i -> { startActivity(new Intent(this, com.afrinuts.farmos.ui.integrity.IntegrityCenterActivity.class)); return true; });
        boolean canLeave = sessionManager.isOwner() || sessionManager.isCEO() || (localUser != null && localUser.getBusinessRolesList().contains("HR"));
        if (canLeave) menu.getMenu().add("Add leave request").setOnMenuItemClickListener(i -> { com.afrinuts.farmos.ui.workforce.AddLeaveRequestDialog.newInstance().show(getSupportFragmentManager(), "AddLeaveRequestDialog"); return true; });
        menu.getMenu().add("Logout").setOnMenuItemClickListener(i -> { com.afrinuts.farmos.ui.LogoutConfirmationDialog.show(this, () -> { sessionManager.logout(); com.google.firebase.auth.FirebaseAuth.getInstance().signOut(); Intent login = new Intent(this, com.afrinuts.farmos.ui.auth.LoginActivity.class); login.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK); startActivity(login); finish(); }); return true; });
        menu.show();
    }
    private boolean hasCfoOrCoo(String roles) { if (roles == null) return false; for (String role : roles.split(",")) if ("CFO".equalsIgnoreCase(role.trim()) || "COO".equalsIgnoreCase(role.trim())) return true; return false; }
    private boolean canStartProcessing() { UserEntity.UserRole r = sessionManager.getUserRole(); return r == UserEntity.UserRole.OWNER || r == UserEntity.UserRole.CEO || r == UserEntity.UserRole.SUPERVISOR || (r == UserEntity.UserRole.MANAGER && hasCfoOrCoo(businessRoles)); }

    private void openRecordDialog() {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(getApplicationContext());
            java.util.Set<String> farmBatchIds = new java.util.HashSet<>();
            long farmId = localUser == null ? 1 : localUser.getFarmId();
            for (QualityBatchEntity batch : db.qualityBatchDao().getBatchesByFarmId(farmId)) farmBatchIds.add(String.valueOf(batch.getId()));
            List<StageRecordEntity> records = db.stageRecordDao().getAll();
            records.removeIf(record -> !farmBatchIds.contains(record.getBatchId()));
            java.util.Map<String, Integer> nextStageByBatch = new java.util.LinkedHashMap<>();
            for (StageRecordEntity record : records) nextStageByBatch.put(record.getBatchId(), Math.max(nextStageByBatch.containsKey(record.getBatchId()) ? nextStageByBatch.get(record.getBatchId()) : 0, record.getStage()));
            List<String> batchIds = new ArrayList<>();
            for (java.util.Map.Entry<String, Integer> entry : nextStageByBatch.entrySet()) if (entry.getValue() < 9) batchIds.add(entry.getKey());
            if (sessionManager.getUserRole() == UserEntity.UserRole.OPERATOR) {
                int stage = localUser == null || localUser.getPlantStage() == null ? 0 : localUser.getPlantStage();
                List<String> assigned = new ArrayList<>();
                for (java.util.Map.Entry<String, Integer> entry : nextStageByBatch.entrySet()) if (entry.getValue() + 1 == stage) assigned.add(entry.getKey());
                String fixed = assigned.isEmpty() ? null : assigned.get(0); runOnUiThread(() -> {
                    if (stage == 0) Toast.makeText(this, "No stage assigned yet.", Toast.LENGTH_LONG).show();
                    else if (fixed == null) Toast.makeText(this, "No lots assigned to your stage yet.", Toast.LENGTH_SHORT).show();
                    else RecordStageDialog.newInstance(fixed, stage, false).show(getSupportFragmentManager(), "record_stage");
                });
            } else runOnUiThread(() -> chooseBatchForRecord(batchIds));
        }).start();
    }

    private void chooseBatchForRecord(List<String> batchIds) {
        if (batchIds.isEmpty()) { Toast.makeText(this, "No lots in process yet.", Toast.LENGTH_SHORT).show(); return; }
        batchLabels(batchIds, labels -> new MaterialAlertDialogBuilder(this).setTitle("Record a stage · Choose lot").setItems(labels.toArray(new String[0]), (d, which) -> {
            String id = batchIds.get(which);
            new Thread(() -> {
                List<StageRecordEntity> stages = AppDatabase.getInstance(getApplicationContext()).stageRecordDao().getByBatchId(id);
                int next = 1; for (StageRecordEntity stage : stages) next = Math.max(next, stage.getStage() + 1);
                int nextStage = Math.min(9, next);
                runOnUiThread(() -> RecordStageDialog.newInstance(id, nextStage, false).show(getSupportFragmentManager(), "record_stage"));
            }).start();
        }).setNegativeButton("Cancel", null).show());
    }
    private void batchLabels(List<String> ids, java.util.function.Consumer<List<String>> callback) {
        new Thread(() -> {
            List<String> labels = new ArrayList<>();
            for (String id : ids) try { QualityBatchEntity b = AppDatabase.getInstance(getApplicationContext()).qualityBatchDao().getBatchById(Long.parseLong(id)); labels.add(b == null ? id : b.getBatchNumber()); } catch (Exception e) { labels.add(id); }
            runOnUiThread(() -> callback.accept(labels));
        }).start();
    }

    private void openSendToProcessing() {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(getApplicationContext());
            List<QualityBatchEntity> available = db.qualityBatchDao().getBatchesByFarmId(localUser == null ? 1 : localUser.getFarmId());
            List<StageRecordEntity> inProcess = db.stageRecordDao().getAll();
            available.removeIf(b -> {
                if (!"RCN".equalsIgnoreCase(b.getProductType()) || b.getQualityGrade() == QualityBatchEntity.QualityGrade.REJECT) return true;
                for (StageRecordEntity record : inProcess) if (String.valueOf(b.getId()).equals(record.getBatchId())) return true;
                if (!db.revenueDao().getRevenuesByBatchId(b.getId()).isEmpty()) return true;
                com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity trace = db.batchTraceabilityDao().getByQualityBatchId(b.getId());
                return trace != null && trace.isExported();
            });
            available.sort((a,b) -> Long.compare(a.getProcessingDate(), b.getProcessingDate()));
            new PortalApiClient().listSaleOffers(new PortalApiClient.SaleOffersCallback() {
                @Override public void onSuccess(List<PortalApiClient.SaleOfferBatch> offers) {
                    java.util.Set<String> assigned = new java.util.HashSet<>();
                    if (offers != null) for (PortalApiClient.SaleOfferBatch offer : offers) if (offer.batchId != null && isActiveSaleOffer(offer.status)) assigned.add(offer.batchId.trim());
                    available.removeIf(batch -> assigned.contains(String.valueOf(batch.getId())) || assigned.contains(batch.getBatchNumber()));
                    runOnUiThread(() -> chooseProcessingBatch(available));
                }
                @Override public void onError(String message) {
                    runOnUiThread(() -> Toast.makeText(PlantHubActivity.this, "Could not check existing sale offers. Connect to the internet and try again.", Toast.LENGTH_LONG).show());
                }
            });
        }).start();
    }
    private void chooseProcessingBatch(List<QualityBatchEntity> batches) {
        if (batches.isEmpty()) { Toast.makeText(this, "No available RCN batches.", Toast.LENGTH_SHORT).show(); return; }
        String[] labels = new String[batches.size()]; for (int i=0;i<batches.size();i++) labels[i]=batches.get(i).getBatchNumber()+" · "+batches.get(i).getQualityGrade()+" · "+String.format(Locale.getDefault(),"%.0f kg",batches.get(i).getWeightKg());
        new MaterialAlertDialogBuilder(this).setTitle("Send a lot to processing").setItems(labels,(d,index)->{
            QualityBatchEntity picked=batches.get(index);
            if(index > 0) FifoOverrideDialog.show(this, picked.getBatchNumber(), batches.get(0).getBatchNumber(), reason -> saveSentLot(picked, reason, batches.get(0)));
            else saveSentLot(picked, null, null);
        }).setNegativeButton("Cancel",null).show();
    }
    private boolean isActiveSaleOffer(String status) {
        if (status == null) return true;
        String value = status.trim().toUpperCase(Locale.ROOT);
        return !"REJECTED".equals(value) && !"CANCELLED".equals(value) && !"CANCELED".equals(value) && !"EXPIRED".equals(value);
    }
    private void saveSentLot(QualityBatchEntity batch, String overrideReason, QualityBatchEntity skippedOldest) {
        StageRecordEntity record = new StageRecordEntity();
        long now = System.currentTimeMillis();
        record.setId("STAGE-" + batch.getBatchNumber() + "-1-" + now);
        record.setBatchId(String.valueOf(batch.getId()));
        record.setStage(1);
        record.setInputWeightKg(batch.getWeightKg());
        record.setOutputWeightKg(batch.getWeightKg());
        record.setLossKg(0);
        record.setOperatorId(sessionManager.getUserUid());
        record.setOperatorName(sessionManager.getUserName());
        record.setShift("Shift A");
        record.setMachine("Intake / storage");
        record.setDate(now);
        record.setLotAgeDays((int) Math.max(0, (now - batch.getProcessingDate()) / 86400000L));
        if (overrideReason != null && skippedOldest != null) {
            com.google.gson.JsonObject audit = new com.google.gson.JsonObject();
            audit.addProperty("reason", overrideReason);
            audit.addProperty("pickedBatchId", batch.getBatchNumber());
            audit.addProperty("oldestBatchId", skippedOldest.getBatchNumber());
            audit.addProperty("who", sessionManager.getUserName());
            audit.addProperty("whoId", sessionManager.getUserUid());
            audit.addProperty("when", now);
            record.setFifoOverrideJson(audit.toString());
        }
        new StageRecordRepository(this, localUser == null ? 1 : localUser.getFarmId()).insertStageRecord(record, new StageRecordRepository.Callback() {
            @Override public void onSuccess() { if (adapter != null) adapter.refreshLine(); refreshPlantSummary(); Toast.makeText(PlantHubActivity.this, "Lot sent to processing", Toast.LENGTH_SHORT).show(); }
            @Override public void onError(String error) { Toast.makeText(PlantHubActivity.this, "Could not save: " + error, Toast.LENGTH_LONG).show(); }
        });
    }

    @Override public void onLotSelected(String batchId) {
        if (getResources().getConfiguration().smallestScreenWidthDp >= 600 && detailHost != null) {
            getSupportFragmentManager().beginTransaction().replace(R.id.detailContentContainer, LotDetailFragment.newInstance(batchId)).commit();
        } else {
            Intent intent = new Intent(this, LotDetailActivity.class); intent.putExtra(LotDetailActivity.EXTRA_BATCH_ID, batchId); startActivity(intent);
        }
    }

    @Override public void onSendLotToProcessing() { openSendToProcessing(); }

    static class PlantPagerAdapter extends FragmentStateAdapter {
        final List<String> keys; final PlantHomeFragment line = new PlantHomeFragment(); final List<Fragment> fragments = new ArrayList<>(); PlantPagerAdapter(PlantHubActivity a,List<String> k){super(a);keys=k;for(String key:k)fragments.add("LINE".equals(key)?line:PlantHomeFragment.empty("Nothing here yet."));}
        void refreshLine(){line.refresh();}
        @NonNull @Override public Fragment createFragment(int p){return fragments.get(p);}
        @Override public int getItemCount(){return keys.size();}
    }
}
