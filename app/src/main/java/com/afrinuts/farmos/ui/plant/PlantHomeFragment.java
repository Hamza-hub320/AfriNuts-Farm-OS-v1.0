package com.afrinuts.farmos.ui.plant;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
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
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class PlantHomeFragment extends Fragment {
    public interface Listener { void onLotSelected(String batchId); void onSendLotToProcessing(); }
    private static final String ARG_EMPTY = "empty";
    private static final String ARG_MESSAGE = "message";
    private LinearLayout list;
    private boolean emptyOnly;
    private String emptyMessage;
    private String businessRoles="";
    private String selectedLotId;
    public static PlantHomeFragment empty(String message) { PlantHomeFragment f=new PlantHomeFragment(); Bundle b=new Bundle(); b.putBoolean(ARG_EMPTY,true); b.putString(ARG_MESSAGE,message); f.setArguments(b); return f; }

    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state) {
        ScrollView scroll=new ScrollView(requireContext()); scroll.setFillViewport(true);
        list=new LinearLayout(requireContext()); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(2),dp(8),dp(2),dp(108)); scroll.addView(list);
        emptyOnly=getArguments()!=null&&getArguments().getBoolean(ARG_EMPTY); emptyMessage=getArguments()==null?"":getArguments().getString(ARG_MESSAGE);
        if(emptyOnly) showEmpty(emptyMessage); else loadRecords(); return scroll;
    }
    @Override public void onResume(){super.onResume();if(!emptyOnly&&list!=null)loadRecords();}
    public void refresh(){if(!emptyOnly&&list!=null)loadRecords();}
    public void setSelectedLotId(String id){selectedLotId=id;if(!emptyOnly&&list!=null)loadRecords();}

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
            for (QualityBatchEntity batch : db.qualityBatchDao().getActiveBatchesByFarmId(farmId)) farmBatchIds.add(String.valueOf(batch.getId()));
            rows.removeIf(record -> !farmBatchIds.contains(record.getBatchId()));
            Map<String,List<StageRecordEntity>> grouped = new LinkedHashMap<>();
            for (StageRecordEntity record : rows) grouped.computeIfAbsent(record.getBatchId(), k -> new ArrayList<>()).add(record);
            Map<String,QualityBatchEntity> batches = new LinkedHashMap<>();
            for (String id : grouped.keySet()) try { batches.put(id, db.qualityBatchDao().getBatchById(Long.parseLong(id))); } catch (Exception ignored) { }
            if (user != null) businessRoles=user.getBusinessRoles();
            activity.runOnUiThread(() -> {
                if (!isAdded() || list == null || getActivity() != activity) return;
                list.removeAllViews();
                if (role == UserEntity.UserRole.OPERATOR && user == null) { showEmpty("Operator assignment unavailable."); return; }
                if (com.afrinuts.farmos.utils.AccessMap.canSendToProcessing(role,businessRoles)
                        && getActivity() instanceof Listener) {
                    TextView send=text("Send a lot to processing",15,0xFF0E6B3C,true);
                    send.setGravity(Gravity.CENTER);
                    send.setPadding(dp(16),dp(12),dp(16),dp(12));
                    send.setOnClickListener(v->((Listener)getActivity()).onSendLotToProcessing());
                    list.addView(send);
                }
                List<Map.Entry<String,List<StageRecordEntity>>> entries = new ArrayList<>(grouped.entrySet());
                entries.removeIf(e -> e.getValue().stream().mapToInt(StageRecordEntity::getStage).max().orElse(9)>=9);
                entries.sort(Comparator.<Map.Entry<String,List<StageRecordEntity>>>comparingLong(e -> intakeDate(e.getKey(), batches))
                    .thenComparing(e -> batches.get(e.getKey())==null?"":String.valueOf(batches.get(e.getKey()).getBatchNumber()))
                    .thenComparingLong(e -> batches.get(e.getKey())==null?Long.MAX_VALUE:batches.get(e.getKey()).getId()));
                int total=entries.size(),rank=0;
                for (Map.Entry<String,List<StageRecordEntity>> entry : entries) {
                    rank++;
                    List<StageRecordEntity> records = entry.getValue();
                    records.sort(Comparator.comparingInt(StageRecordEntity::getStage).thenComparingLong(StageRecordEntity::getDate));
                    int currentStage = records.get(records.size() - 1).getStage();
                    if (currentStage >= 9) continue;
                    if (role == UserEntity.UserRole.OPERATOR && !com.afrinuts.farmos.utils.PlantAssignment.allows(user, currentStage + 1)) continue;
                    addLotCard(entry.getKey(), batches.get(entry.getKey()), records,rank,total);
                }
                if (entries.isEmpty()) {
                    TextView empty=text("No lots in process yet.",16,0xFF59544C,true);
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(dp(24),dp(44),dp(24),dp(32));
                    list.addView(empty);
                }
            });
        }).start();
    }

    private long intakeDate(String id, Map<String,QualityBatchEntity> batches) {
        QualityBatchEntity batch = batches.get(id);
        return batch == null ? Long.MAX_VALUE : batch.getProcessingDate();
    }
    private void addLotCard(String id,QualityBatchEntity batch,List<StageRecordEntity> records,int rank,int total){
        String number=batch==null?id:com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber()); StageRecordEntity last=records.get(records.size()-1);
        if(getResources().getConfiguration().smallestScreenWidthDp>=600){addTabletLotRow(id,batch,number,last,rank,total);return;}
        LinearLayout card=new LinearLayout(requireContext());card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(16),dp(14),dp(16),dp(14));card.setBackgroundResource(R.drawable.bg_farm_summary_white);card.setClickable(true);card.setFocusable(true);
        LinearLayout heading=new LinearLayout(requireContext());heading.setOrientation(LinearLayout.HORIZONTAL);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView stage=chip(stageShortName(last.getStage()),0xFFE2F1E8,0xFF0A5530);heading.addView(stage);
        TextView lot=text(number,16,0xFF1C1B1A,true);lot.setSingleLine(true);lot.setEllipsize(TextUtils.TruncateAt.END);LinearLayout.LayoutParams lotParams=new LinearLayout.LayoutParams(0,-2,1);lotParams.leftMargin=dp(8);lotParams.rightMargin=dp(6);heading.addView(lot,lotParams);
        if(batch!=null){TextView fifo=chip("FIFO "+rank+" of "+total,0xFFF3EAD8,0xFF80621E);
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-2,-2);fp.rightMargin=dp(6);heading.addView(fifo,fp);}
        heading.addView(chip(last.getStage()>=9?"DONE":"RUNNING",last.getStage()>=9?0xFFF3EAD8:0xFFE2F1E8,last.getStage()>=9?0xFF80621E:0xFF0A5530));card.addView(heading);
        StageRecordEntity first=records.get(0);
        String machine=last.getMachine()==null||last.getMachine().trim().isEmpty()?stageName(last.getStage()):last.getMachine().trim();
        String started=new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(first.getDate()));
        TextView detail=text(machine+" · started "+started,14,0xFF59544C,false);LinearLayout.LayoutParams detailParams=new LinearLayout.LayoutParams(-1,-2);detailParams.topMargin=dp(8);card.addView(detail,detailParams);
        View divider=new View(requireContext());divider.setBackgroundColor(0xFFE9E1CF);LinearLayout.LayoutParams dividerParams=new LinearLayout.LayoutParams(-1,dp(1));dividerParams.topMargin=dp(12);dividerParams.bottomMargin=dp(10);card.addView(divider,dividerParams);
        LinearLayout metrics=new LinearLayout(requireContext());metrics.setOrientation(LinearLayout.HORIZONTAL);
        metrics.addView(metric("INPUT",fmt(last.getInputWeightKg())+" kg"),new LinearLayout.LayoutParams(0,-2,1));
        metrics.addView(metric("OUTPUT",fmt(last.getOutputWeightKg())+" kg"),new LinearLayout.LayoutParams(0,-2,1));
        double yield=last.getInputWeightKg()>0?last.getOutputWeightKg()/last.getInputWeightKg()*100d:0d;
        metrics.addView(metric("YIELD",String.format(Locale.getDefault(),"%.1f%%",yield)),new LinearLayout.LayoutParams(0,-2,1));card.addView(metrics);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);card.setLayoutParams(p);card.setOnClickListener(v->{if(getActivity() instanceof Listener)((Listener)getActivity()).onLotSelected(id);});list.addView(card);
    }
    private void addTabletLotRow(String id,QualityBatchEntity batch,String number,StageRecordEntity last,int rank,int total){
        boolean selected=id.equals(selectedLotId);
        LinearLayout row=new LinearLayout(requireContext());row.setOrientation(LinearLayout.VERTICAL);row.setPadding(dp(16),dp(14),dp(16),dp(14));
        row.setBackground(roundDrawable(selected?0xFFE3F0E7:0x00000000,dp(18),0,0));row.setClickable(true);row.setFocusable(true);
        LinearLayout heading=new LinearLayout(requireContext());heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView lot=text(number,16,0xFF1C1B1A,true);lot.setSingleLine(true);lot.setEllipsize(TextUtils.TruncateAt.END);heading.addView(lot,new LinearLayout.LayoutParams(0,-2,1));
        String status=last.getStage()>=9?"AT PACKING":last.getStage()==8?"DONE":"RUNNING";
        int bg="DONE".equals(status)?0xFFF3EAD8:0xFFE2F1E8;int fg="DONE".equals(status)?0xFF80621E:0xFF0A5530;
        if(batch!=null){TextView fifo=chip("FIFO "+rank+" of "+total,0xFFF3EAD8,0xFF80621E);
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-2,-2);fp.rightMargin=dp(6);heading.addView(fifo,fp);}
        heading.addView(chip(status,bg,fg));row.addView(heading);
        String stage=stageName(last.getStage());String machine=last.getMachine()==null||last.getMachine().trim().isEmpty()?stage:last.getMachine().trim();
        String subtitle=selected&&batch!=null&&batch.getSupplierName()!=null&&!batch.getSupplierName().trim().isEmpty()?batch.getSupplierName().trim()+" · "+stage:stage+" · "+machine;
        LinearLayout info=new LinearLayout(requireContext());info.setGravity(Gravity.TOP);TextView detail=text(subtitle,14,0xFF59544C,false);detail.setMaxLines(2);detail.setEllipsize(TextUtils.TruncateAt.END);info.addView(detail,new LinearLayout.LayoutParams(0,-2,1));
        TextView stageCount=text("Stage "+last.getStage()+" of 9",13,0xFF59544C,true);stageCount.setGravity(Gravity.END|Gravity.TOP);LinearLayout.LayoutParams countParams=new LinearLayout.LayoutParams(-2,-2);countParams.leftMargin=dp(8);info.addView(stageCount,countParams);LinearLayout.LayoutParams infoParams=new LinearLayout.LayoutParams(-1,-2);infoParams.topMargin=dp(5);row.addView(info,infoParams);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(4);row.setLayoutParams(p);
        row.setOnClickListener(v->{if(getActivity() instanceof Listener)((Listener)getActivity()).onLotSelected(id);});list.addView(row);
        View divider=new View(requireContext());divider.setBackgroundColor(0xFFE9E1CF);LinearLayout.LayoutParams dividerParams=new LinearLayout.LayoutParams(-1,dp(1));dividerParams.setMargins(dp(12),dp(2),dp(12),dp(2));list.addView(divider,dividerParams);
    }
    private String fmt(double v){return String.format(java.util.Locale.getDefault(),"%,.0f",v);}
    private TextView chip(String label,int background,int foreground){TextView view=text(label,12,foreground,true);view.setGravity(Gravity.CENTER);view.setPadding(dp(9),dp(4),dp(9),dp(4));GradientDrawable shape=new GradientDrawable();shape.setColor(background);shape.setCornerRadius(dp(999));view.setBackground(shape);return view;}
    private GradientDrawable roundDrawable(int color,int radius,int strokeColor,int strokeWidth){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);if(strokeWidth>0)d.setStroke(strokeWidth,strokeColor);return d;}
    private LinearLayout metric(String label,String value){LinearLayout box=new LinearLayout(requireContext());box.setOrientation(LinearLayout.VERTICAL);box.addView(text(label,12,0xFF59544C,true));TextView amount=text(value,15,0xFF1C1B1A,true);LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(3);box.addView(amount,params);return box;}
    private String stageShortName(int stage){switch(stage){case 1:return "INTAKE";case 2:return "CALIBRATION";case 3:return "STEAMING";case 4:return "SHELLING";case 5:return "BORMA DRYING";case 6:return "HUMIDIFICATION";case 7:return "PEELING";case 8:return "GRADING";case 9:return "PACKING";default:return "PROCESSING";}}
    private String stageName(int s){String[] names={"","Intake / storage","Calibration","Steaming / roasting","Shelling / cutting","Borma drying","Humidification","Peeling","Grading / colour sorting","Packing / metal detection"};return s>0&&s<names.length?names[s]:"Processing";}
    private void showEmpty(String message){if(list==null)return;list.removeAllViews();TextView t=text(message,16,0xFF59544C,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(24),dp(44),dp(24),dp(32));list.addView(t);if(!emptyOnly&&getActivity() instanceof Listener){UserEntity.UserRole role=new SessionManager(requireContext()).getUserRole();if(com.afrinuts.farmos.utils.AccessMap.canSendToProcessing(role,businessRoles)){TextView action=text("Send a lot to processing",15,0xFF0E6B3C,true);action.setGravity(Gravity.CENTER);action.setPadding(dp(16),dp(10),dp(16),dp(10));action.setOnClickListener(v->((Listener)getActivity()).onSendLotToProcessing());list.addView(action);}}}
    private TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
}
