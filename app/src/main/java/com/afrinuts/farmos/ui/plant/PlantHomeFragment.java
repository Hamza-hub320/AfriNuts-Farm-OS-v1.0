package com.afrinuts.farmos.ui.plant;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.SessionManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PlantHomeFragment extends Fragment {
    public interface Listener { void onLotSelected(String batchId); void onSendLotToProcessing(); }
    private static final String ARG_EMPTY = "empty";
    private static final String ARG_MESSAGE = "message";
    private LinearLayout list;
    private boolean emptyOnly;
    private String emptyMessage;
    private String businessRoles="";
    public static PlantHomeFragment empty(String message) { PlantHomeFragment f=new PlantHomeFragment(); Bundle b=new Bundle(); b.putBoolean(ARG_EMPTY,true); b.putString(ARG_MESSAGE,message); f.setArguments(b); return f; }

    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state) {
        ScrollView scroll=new ScrollView(requireContext()); scroll.setFillViewport(true);
        list=new LinearLayout(requireContext()); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(2),dp(8),dp(2),dp(108)); scroll.addView(list);
        emptyOnly=getArguments()!=null&&getArguments().getBoolean(ARG_EMPTY); emptyMessage=getArguments()==null?"":getArguments().getString(ARG_MESSAGE);
        if(emptyOnly) showEmpty(emptyMessage); else loadRecords(); return scroll;
    }
    @Override public void onResume(){super.onResume();if(!emptyOnly&&list!=null)loadRecords();}
    public void refresh(){if(!emptyOnly&&list!=null)loadRecords();}

    private void loadRecords() {
        android.content.Context app = requireContext().getApplicationContext();
        androidx.fragment.app.FragmentActivity activity = requireActivity();
        String uid = new SessionManager(app).getUserUid();
        UserEntity.UserRole role = new SessionManager(app).getUserRole();
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(app);
            List<StageRecordEntity> rows = db.stageRecordDao().getAll();
            UserEntity user = db.userDao().getUserByUid(uid);
            long farmId = user == null ? 1 : user.getFarmId();
            java.util.Set<String> farmBatchIds = new java.util.HashSet<>();
            for (QualityBatchEntity batch : db.qualityBatchDao().getBatchesByFarmId(farmId)) farmBatchIds.add(String.valueOf(batch.getId()));
            rows.removeIf(record -> !farmBatchIds.contains(record.getBatchId()));
            Map<String,List<StageRecordEntity>> grouped = new LinkedHashMap<>();
            for (StageRecordEntity record : rows) grouped.computeIfAbsent(record.getBatchId(), k -> new ArrayList<>()).add(record);
            Map<String,QualityBatchEntity> batches = new LinkedHashMap<>();
            for (String id : grouped.keySet()) try { batches.put(id, db.qualityBatchDao().getBatchById(Long.parseLong(id))); } catch (Exception ignored) { }
            int assignedStage = 0;
            if (user != null) { businessRoles=user.getBusinessRoles(); if (role == UserEntity.UserRole.OPERATOR && user.getPlantStage() != null) assignedStage = user.getPlantStage(); }
            final int stage = assignedStage;
            activity.runOnUiThread(() -> {
                if (!isAdded() || list == null || getActivity() != activity) return;
                list.removeAllViews();
                if (role == UserEntity.UserRole.OPERATOR && stage == 0) { showEmpty("No stage assigned yet."); return; }
                List<Map.Entry<String,List<StageRecordEntity>>> entries = new ArrayList<>(grouped.entrySet());
                entries.sort(Comparator.comparingLong(entry -> intakeDate(entry.getKey(), batches)));
                for (Map.Entry<String,List<StageRecordEntity>> entry : entries) {
                    List<StageRecordEntity> records = entry.getValue();
                    records.sort(Comparator.comparingInt(StageRecordEntity::getStage).thenComparingLong(StageRecordEntity::getDate));
                    int currentStage = records.get(records.size() - 1).getStage();
                    if (currentStage >= 9) continue;
                    if (role == UserEntity.UserRole.OPERATOR && currentStage + 1 != stage) continue;
                    addLotCard(entry.getKey(), batches.get(entry.getKey()), records);
                }
                if (list.getChildCount() == 0) showEmpty("No lots in process yet.");
            });
        }).start();
    }

    private long intakeDate(String id, Map<String,QualityBatchEntity> batches) {
        QualityBatchEntity batch = batches.get(id);
        return batch == null ? Long.MAX_VALUE : batch.getProcessingDate();
    }
    private void addLotCard(String id,QualityBatchEntity batch,List<StageRecordEntity> records){
        String number=batch==null?id:batch.getBatchNumber(); StageRecordEntity last=records.get(records.size()-1);
        LinearLayout card=new LinearLayout(requireContext());card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(16),dp(14),dp(16),dp(14));card.setBackgroundResource(R.drawable.bg_farm_summary_white);card.setClickable(true);card.setFocusable(true);
        TextView title=text("Stage "+stageName(last.getStage())+"     "+number,16,0xFF1C1B1A,true);card.addView(title);
        int age = (int) Math.max(0, (System.currentTimeMillis() - last.getDate()) / 86400000L);
        card.addView(text((last.getStage()>=9?"PACKED":"IN PROCESS")+" · "+(last.getShift()==null?"":last.getShift())+" · "+age+" days",13,0xFF59544C,false));
        LinearLayout metrics=new LinearLayout(requireContext());metrics.setOrientation(LinearLayout.HORIZONTAL);metrics.setPadding(0,dp(12),0,0);
        metrics.addView(text("INPUT  "+fmt(last.getInputWeightKg())+" kg",14,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));
        metrics.addView(text("OUTPUT  "+fmt(last.getOutputWeightKg())+" kg",14,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));card.addView(metrics);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);card.setLayoutParams(p);card.setOnClickListener(v->{if(getActivity() instanceof Listener)((Listener)getActivity()).onLotSelected(id);});list.addView(card);
    }
    private String fmt(double v){return String.format(java.util.Locale.getDefault(),"%,.0f",v);}
    private String stageName(int s){String[] names={"","Intake / storage","Calibration","Steaming / roasting","Shelling / cutting","Borma drying","Humidification","Peeling","Grading / colour sorting","Packing / metal detection"};return s>0&&s<names.length?names[s]:"Processing";}
    private void showEmpty(String message){if(list==null)return;list.removeAllViews();TextView t=text(message,16,0xFF59544C,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(24),dp(44),dp(24),dp(32));list.addView(t);if(!emptyOnly&&getActivity() instanceof Listener){UserEntity.UserRole role=new SessionManager(requireContext()).getUserRole();if(role==UserEntity.UserRole.SUPERVISOR||role==UserEntity.UserRole.OWNER||role==UserEntity.UserRole.CEO||(role==UserEntity.UserRole.MANAGER&&(businessRoles.contains("CFO")||businessRoles.contains("COO")))){TextView action=text("Send a lot to processing",15,0xFF0E6B3C,true);action.setGravity(Gravity.CENTER);action.setPadding(dp(16),dp(10),dp(16),dp(10));action.setOnClickListener(v->((Listener)getActivity()).onSendLotToProcessing());list.addView(action);}}}
    private TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
}
