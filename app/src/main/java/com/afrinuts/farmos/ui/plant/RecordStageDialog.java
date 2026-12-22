package com.afrinuts.farmos.ui.plant;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.repository.StageRecordRepository;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class RecordStageDialog extends com.afrinuts.farmos.ui.farm.FarmDialogFragment {
    @Override protected boolean shouldSeparateSheetActions() { return false; }

    private static final String A_BATCH="batch", A_STAGE="stage", A_EDIT="edit", A_RECORD="record";
    private String batchId; private int initialStage; private boolean edit;
    private StageRecordEntity existing; private QualityBatchEntity batch; private SupplierEntity supplier;
    private volatile UserEntity assignmentUser;
    private EditText input,output,moisture; private Spinner lotSpinner,stageSpinner,machineSpinner,shiftSpinner;
    private TextView lossText,dateText,operatorText,moistureLabel; private long selectedDate=System.currentTimeMillis();
    private final Map<String,EditText> detailFields=new LinkedHashMap<>();
    private final Map<Integer,String> machineByStage=new HashMap<>();
    private final Map<String,Integer> nextStageByBatch=new HashMap<>();
    private final List<QualityBatchEntity> lotOptions=new ArrayList<>();
    private final List<StageRecordEntity> machineRecords=new ArrayList<>();
    private final Map<String,StageRecordEntity> recordsByBatchStage=new HashMap<>();
    private LinearLayout detailHost;
    private int renderedStage;
    private boolean bindingStageRecord;
    private boolean configuringLots,configuringMachines;
    public static RecordStageDialog newInstance(String batchId,int stage,boolean edit){RecordStageDialog f=new RecordStageDialog();Bundle b=new Bundle();b.putString(A_BATCH,batchId);b.putInt(A_STAGE,Math.max(1,Math.min(9,stage)));b.putBoolean(A_EDIT,edit);f.setArguments(b);return f;}
    public static RecordStageDialog editInstance(String batchId,int stage,StageRecordEntity record){RecordStageDialog f=newInstance(batchId,stage,true);f.requireArguments().putString(A_RECORD,new Gson().toJson(record));return f;}
    @Override public void onCreate(@Nullable Bundle state){
        super.onCreate(state);
        getChildFragmentManager().setFragmentResultListener(StageDateDialog.RESULT,this,(key,result)->{
            selectedDate=result.getLong("date");
            if(dateText!=null)dateText.setText(new SimpleDateFormat("d MMM yyyy",Locale.US).format(new Date(selectedDate))+"     ▦");
            if(stageSpinner!=null&&stageSpinner.getSelectedItemPosition()==8&&batch!=null)
                setReadOnlyGenerated("Date code",new SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date(selectedDate)));
        });
        getChildFragmentManager().setFragmentResultListener(StagingReleaseGateDialog.RESULT,this,(key,result)->{
            if(result.getString("batch","").equals(batchId)&&stageSpinner!=null&&stageSpinner.getSelectedItemPosition()==1)
                saveRecord(new SessionManager(requireContext()),result.getString("reason"));
        });
    }
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        Bundle a=getArguments();batchId=a==null?"":a.getString(A_BATCH,"");initialStage=a==null?1:a.getInt(A_STAGE,1);edit=a!=null&&a.getBoolean(A_EDIT);
        if(edit&&a.getString(A_RECORD)!=null)try{existing=new Gson().fromJson(a.getString(A_RECORD),StageRecordEntity.class);selectedDate=existing.getDate();}catch(Exception ignored){}
        LinearLayout content=new LinearLayout(requireContext());content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(requireContext());header.setOrientation(LinearLayout.VERTICAL);header.setPadding(0,0,dp(44),0);
        TextView title=text(edit?"Correct stage record":"Record a stage",20,0xFF1C1B1A,true);header.addView(title);
        SessionManager session=new SessionManager(requireContext());operatorText=text(edit&&existing!=null?"Original operator: "+existing.getOperatorName()+" · "+existing.getShift():"Operator: "+session.getUserName()+" · Shift A",14,0xFF59544C,true);
        LinearLayout.LayoutParams operatorParams=new LinearLayout.LayoutParams(-1,-2);operatorParams.topMargin=dp(8);header.addView(operatorText,operatorParams);content.addView(header);
        LinearLayout fields=new LinearLayout(requireContext());fields.setOrientation(LinearLayout.VERTICAL);fields.setPadding(dp(2),dp(2),dp(2),dp(8));
        android.content.Context app = requireContext().getApplicationContext();
        androidx.fragment.app.FragmentActivity activity = requireActivity();
        buildFields(fields,session);
        new Thread(()->{QualityBatchEntity loaded=null;SupplierEntity loadedSupplier=null;List<QualityBatchEntity> batches=new ArrayList<>();List<StageRecordEntity> records=new ArrayList<>();long farmId=1;try{UserEntity user=AppDatabase.getInstance(app).userDao().getUserByUid(session.getUserUid());assignmentUser=user;if(user!=null&&user.getFarmId()>0)farmId=user.getFarmId();}catch(Exception ignored){}try{AppDatabase db=AppDatabase.getInstance(app);loaded=db.qualityBatchDao().getBatchById(Long.parseLong(batchId));if(loaded!=null&&loaded.getSupplierId()!=null)loadedSupplier=db.supplierDao().getSupplierById(loaded.getSupplierId());batches=db.qualityBatchDao().getActiveBatchesByFarmId(farmId);records=db.stageRecordDao().getAll();}catch(Exception ignored){}QualityBatchEntity result=loaded;SupplierEntity supplierResult=loadedSupplier;List<QualityBatchEntity> batchResult=batches;List<StageRecordEntity> recordResult=records;if(isAdded())activity.runOnUiThread(()->{batch=result;supplier=supplierResult;initializePickers(batchResult,recordResult);renderStageDetails(stageSpinner.getSelectedItemPosition()+1);updateCalculated();});}).start();
        LinearLayout actions=new LinearLayout(requireContext());actions.setOrientation(LinearLayout.HORIZONTAL);actions.setGravity(Gravity.CENTER_VERTICAL);actions.setClipChildren(false);LinearLayout.LayoutParams actionParams=new LinearLayout.LayoutParams(-1,dp(64));actionParams.topMargin=dp(12);Button cancel=button("Cancel",false),save=button("Record stage",true);actions.addView(cancel,new LinearLayout.LayoutParams(0,-1,1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.leftMargin=dp(12);actions.addView(save,p);cancel.setOnClickListener(v->dismiss());save.setOnClickListener(v->saveRecord(session));fields.addView(actions,actionParams);LinearLayout.LayoutParams fieldsParams=new LinearLayout.LayoutParams(-1,-2);fieldsParams.topMargin=dp(4);content.addView(fields,fieldsParams);
        return new MaterialAlertDialogBuilder(requireContext()).setView(content).create();
    }
    private void buildFields(LinearLayout fields,SessionManager session){if(!isAdded()||fields.getChildCount()>0)return;
        fieldLabel(fields,"Lot");lotSpinner=new Spinner(requireContext());lotSpinner.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,new String[]{batchId}));fields.addView(spinnerFrame(lotSpinner));
        fieldLabel(fields,"Stage");stageSpinner=new Spinner(requireContext());stageSpinner.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,stageNames()));stageSpinner.setSelection(Math.max(0,Math.min(8,initialStage-1)));fields.addView(spinnerFrame(stageSpinner));
        input=field(fields,"Input weight (kg)","0");output=field(fields,"Output weight (kg)","0");
        fieldLabel(fields,"Moisture out (%)");moistureLabel=(TextView)fields.getChildAt(fields.getChildCount()-1);moisture=new EditText(requireContext());inputStyle(moisture,"");fields.addView(inputFrame(moisture));
        fieldLabel(fields,"Machine");machineSpinner=new Spinner(requireContext());fields.addView(spinnerFrame(machineSpinner));
        fieldLabel(fields,"Shift");shiftSpinner=new Spinner(requireContext());shiftSpinner.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,new String[]{"Shift A","Shift B"}));fields.addView(spinnerFrame(shiftSpinner));
        fieldLabel(fields,"Date");FrameLayout dateFrame=new FrameLayout(requireContext());dateText=text(new SimpleDateFormat("d MMM yyyy",Locale.US).format(new Date(selectedDate)),15,0xFF1C1B1A,true);displayInputStyle(dateText);dateText.setPadding(dp(16),0,dp(48),0);dateFrame.addView(dateText,new FrameLayout.LayoutParams(-1,-2));ImageView arrow=dropdownArrow();FrameLayout.LayoutParams arrowParams=new FrameLayout.LayoutParams(dp(18),dp(18),Gravity.END|Gravity.CENTER_VERTICAL);arrowParams.rightMargin=dp(16);dateFrame.addView(arrow,arrowParams);fields.addView(dateFrame);dateFrame.setOnClickListener(v->pickDate());
        detailHost=new LinearLayout(requireContext());detailHost.setOrientation(LinearLayout.VERTICAL);fields.addView(detailHost);
        fieldLabel(fields,"Calculated");lossText=text("Loss — kg · calculated from weights, not typed in",14,0xFF0A5530,true);lossText.setPadding(dp(12),dp(10),dp(12),dp(10));GradientDrawable calculatedBg=new GradientDrawable();calculatedBg.setColor(0xFFE3F0E7);calculatedBg.setCornerRadius(dp(16));lossText.setBackground(calculatedBg);fields.addView(lossText);
        stageSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){renderStageDetails(position+1);updateCalculated();}});
        lotSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){if(configuringLots||position<0||position>=lotOptions.size())return;batch=lotOptions.get(position);batchId=String.valueOf(batch.getId());if(!edit){int next=nextStageByBatch.containsKey(batchId)?nextStageByBatch.get(batchId):1;stageSpinner.setSelection(next-1);}updateCalculated();}});
        renderStageDetails(initialStage);
        input.addTextChangedListener(watcher());output.addTextChangedListener(watcher());
        if(existing!=null){input.setText(fmt(existing.getInputWeightKg()));output.setText(fmt(existing.getOutputWeightKg()));if(existing.getMoisturePct()!=null)moisture.setText(fmt(existing.getMoisturePct()));machineByStage.put(existing.getStage(),existing.getMachine());shiftSpinner.setSelection("Shift B".equals(existing.getShift())?1:0);}
        shiftSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){operatorText.setText("Operator: "+session.getUserName()+" · "+(position==1?"Shift B":"Shift A"));}});
        machineSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){if(!configuringMachines&&machineSpinner.getSelectedItem()!=null)machineByStage.put(stageSpinner.getSelectedItemPosition()+1,machineSpinner.getSelectedItem().toString());}});
        updateCalculated();
    }
    private void renderStageDetails(int stage){
        if(detailHost==null||!isAdded())return;
        moisture.setVisibility(showMoisture(stage)?View.VISIBLE:View.GONE);moistureLabel.setVisibility(showMoisture(stage)?View.VISIBLE:View.GONE);
        detailHost.removeAllViews();detailFields.clear();addStageSpecific(detailHost,stage);
        renderedStage=stage;refreshMachineOptions(stage);loadStageRecord(stage);updateCalculated();
    }
    private void loadStageRecord(int stage) {
        if (bindingStageRecord || input == null || output == null) return;
        bindingStageRecord = true;
        input.setText("");
        output.setText("");
        moisture.setText("");
        selectedDate=System.currentTimeMillis();
        dateText.setText(new SimpleDateFormat("d MMM yyyy",Locale.US).format(new Date(selectedDate)) + "     ▦");
        if(shiftSpinner!=null)shiftSpinner.setSelection(0,false);
        StageRecordEntity saved = recordsByBatchStage.get(batchId + ":" + stage);
        if (existing != null && existing.getStage() == stage) saved = existing;
        if (saved != null) {
            input.setText(fmt(saved.getInputWeightKg()));
            output.setText(fmt(saved.getOutputWeightKg()));
            moisture.setText(saved.getMoisturePct() == null ? "" : fmt(saved.getMoisturePct()));
            selectedDate = saved.getDate();
            dateText.setText(new SimpleDateFormat("d MMM yyyy", Locale.US).format(new Date(selectedDate)) + "     ▦");
            machineByStage.put(stage, saved.getMachine());
            configuringMachines = false;
            refreshMachineOptions(stage);
            if (saved.getShift() != null) shiftSpinner.setSelection("Shift B".equals(saved.getShift()) ? 1 : 0, false);
            try {
                JsonObject data = new Gson().fromJson(saved.getStageDataJson(), JsonObject.class);
                if (data != null) for (Map.Entry<String, EditText> field : detailFields.entrySet())
                    if (data.has(field.getKey())) field.getValue().setText(data.get(field.getKey()).getAsString());
                if (stage == 8 && data != null && data.has("Grade mix JSON (colour → shape → size)")) {
                    JsonObject mix = JsonParser.parseString(data.get("Grade mix JSON (colour → shape → size)").getAsString()).getAsJsonObject();
                    for (String grade : new String[]{"W180","W240","W320","W450","Broken","Splits"}) {
                        EditText field = detailFields.get(grade + " (kg)");
                        if (field != null && mix.has(grade)) field.setText(mix.get(grade).getAsString());
                    }
                }
            } catch (Exception ignored) { }
        } else if (!edit) {
            StageRecordEntity previous = recordsByBatchStage.get(batchId + ":" + (stage - 1));
            if (stage == 1) {
                input.setText(batch == null ? "0" : fmt(batch.getWeightKg()));
                moisture.setText(batch == null ? "" : fmt(batch.getMoistureContent()));
            } else if (previous != null) {
                input.setText(fmt(previous.getOutputWeightKg()));
            }
            if (stage == 9 && batch != null) {
                EditText lot = detailFields.get("Lot code");
                EditText production = detailFields.get("Production code");
                EditText dateCode = detailFields.get("Date code");
                if (lot != null) { lot.setText(batch.getBatchNumber()); lot.setEnabled(false); }
                if (production != null) { production.setText("PROD-" + batch.getBatchNumber()); production.setEnabled(false); }
                if (dateCode != null) { dateCode.setText(new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(selectedDate))); dateCode.setEnabled(false); }
                StageRecordEntity grading = recordsByBatchStage.get(batchId + ":8");
                if (grading != null) try {
                    JsonObject gradingData = new Gson().fromJson(grading.getStageDataJson(), JsonObject.class);
                    JsonObject mix = JsonParser.parseString(gradingData.get("Grade mix JSON (colour → shape → size)").getAsString()).getAsJsonObject();
                    for (String grade : new String[]{"W180","W240","W320","W450","Broken","Splits"}) {
                        EditText quantity = detailFields.get(grade + " (kg)");
                        if (quantity != null && mix.has(grade)) quantity.setText(mix.get(grade).getAsString());
                    }
                } catch (Exception ignored) { }
            }
            EditText moistureIn = detailFields.get("Moisture in");
            Double priorMoisture=moistureOut(previous);
            if (moistureIn != null && priorMoisture != null) moistureIn.setText(fmt(priorMoisture));
        }
        if (stage == 1 && batch != null) {
            String supplierName=batch.getSupplierName();
            if((supplierName==null||supplierName.trim().isEmpty())&&supplier!=null)supplierName=supplier.getName();
            String origin=null;
            if(supplier!=null){origin=supplier.getLocation();if(origin==null||origin.trim().isEmpty())origin=supplier.getRegion();}
            if((origin==null||origin.trim().isEmpty())&&batch.getSourceType()!=null)origin=batch.getSourceType().getDisplayName();
            setDetailIfBlank("Supplier", supplierName);
            setDetailIfBlank("Origin", origin);
            if(batch.getInspectionDate()>0||batch.getKorGPerKg()>0){
                if(batch.getNutCountPerKg()>0)setDetailIfBlank("Nut count",String.valueOf(batch.getNutCountPerKg()));
                setDetailIfBlank("Defects",fmt(batch.getDefectiveRate()));
                if(batch.getKorGPerKg()>0)setDetailIfBlank("Lab KOR (lb/bag)",fmt(batch.getKorLbsPerBag()));
            }
            if(moisture.getText().toString().trim().isEmpty()&&batch.getMoistureContent()>0)
                moisture.setText(fmt(batch.getMoistureContent()));
        }
        if (stage == 9 && batch != null) {
            setReadOnlyGenerated("Lot code", batch.getBatchNumber());
            setReadOnlyGenerated("Production code", "PROD-" + batch.getBatchNumber());
            setReadOnlyGenerated("Date code", new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(selectedDate)));
        }
        bindingStageRecord = false;
    }
    private Double moistureOut(StageRecordEntity previous) {
        if (previous == null) return null;
        try {
            JsonObject data=new Gson().fromJson(previous.getStageDataJson(),JsonObject.class);
            String field=previous.getStage()==6?"Surface moisture":previous.getStage()==5?"Moisture out":null;
            if(field!=null&&data!=null&&data.has(field)&&!data.get(field).getAsString().trim().isEmpty())return Double.parseDouble(data.get(field).getAsString().replace(",",""));
        } catch(Exception ignored) {}
        return previous.getMoisturePct();
    }
    private void setDetailIfBlank(String label, String value) { EditText field=detailFields.get(label); if(field!=null&&field.getText().toString().trim().isEmpty()&&value!=null)field.setText(value); }
    private void setReadOnlyGenerated(String label, String value) { EditText field=detailFields.get(label); if(field!=null){field.setText(value==null?"":value);field.setEnabled(false);field.setFocusable(false);} }
    private void addStageSpecific(LinearLayout fields,int stage){String[] names;switch(stage){case 1:names=new String[]{"Supplier","Origin","Price","Transport cost","Nut count","Defects","Lab KOR (lb/bag)","Storage location","Bag count"};break;case 2:names=new String[]{"18 mm weight","20 mm weight","22 mm weight","24 mm weight",">24 mm weight"};break;case 3:names=new String[]{"Method","Temperature","Pressure","Time","Rest time"};break;case 4:names=new String[]{"Whole recovery (%)","Breakage (%)","Uncut (%)","Worker output per shift","Shell weight out"};break;case 5:names=new String[]{"Temperature","Time","Moisture in","Moisture out"};break;case 6:names=new String[]{"Surface moisture","Time","Time to peeling"};break;case 7:names=new String[]{"Moisture in","First pass efficiency (%)","Breakage (%)","Testa weight out"};break;case 8:names=new String[]{"W180 (kg)","W240 (kg)","W320 (kg)","W450 (kg)","Broken (kg)","Splits (kg)"};break;default:names=new String[]{"Moisture before packing","Vacuum / flush","Metal detection result","Lot code","Production code","Date code","Carton count","W180 (kg)","W240 (kg)","W320 (kg)","W450 (kg)","Broken (kg)","Splits (kg)"};}
        for(String name:names){EditText e=field(fields,name,name.toLowerCase(Locale.ROOT).contains("json")?"{}":"");detailFields.put(name,e);}
    }
    private UserEntity.UserRole sessionRole(){return new SessionManager(requireContext()).getUserRole();}
    private String[] stageNames(){return new String[]{"1 · Intake / storage","2 · Calibration","3 · Steaming / roasting","4 · Shelling / cutting","5 · Borma drying","6 · Humidification","7 · Peeling","8 · Grading / colour sorting","9 · Packing / metal detection"};}
    private void initializePickers(List<QualityBatchEntity> batches,List<StageRecordEntity> records){
        if(lotSpinner==null)return;machineRecords.clear();machineRecords.addAll(records);
        nextStageByBatch.clear();Map<String,Integer> maxByBatch=new HashMap<>();for(StageRecordEntity r:records)maxByBatch.put(r.getBatchId(),Math.max(maxByBatch.containsKey(r.getBatchId())?maxByBatch.get(r.getBatchId()):0,r.getStage()));for(QualityBatchEntity b:batches)nextStageByBatch.put(String.valueOf(b.getId()),Math.min(9,(maxByBatch.containsKey(String.valueOf(b.getId()))?maxByBatch.get(String.valueOf(b.getId())):0)+1));
        recordsByBatchStage.clear(); for (StageRecordEntity r : records) recordsByBatchStage.put(r.getBatchId()+":"+r.getStage(), r);
        boolean operator=new SessionManager(requireContext()).getUserRole()==UserEntity.UserRole.OPERATOR;
        lotOptions.clear();
        for(QualityBatchEntity b:batches) {
            int next=nextStageByBatch.get(String.valueOf(b.getId()));
            if(!b.isCancelled() && (!operator || edit || com.afrinuts.farmos.utils.PlantAssignment.allows(assignmentUser,next))) lotOptions.add(b);
        }
        if(!operator && batch!=null&&!batch.isCancelled()&&!lotOptions.contains(batch))lotOptions.add(0,batch);
        if(operator) stageSpinner.setEnabled(false);
        List<String> labels=new ArrayList<>();int selected=0;for(int i=0;i<lotOptions.size();i++){QualityBatchEntity b=lotOptions.get(i);labels.add(com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber()));if(String.valueOf(b.getId()).equals(batchId))selected=i;}
        configuringLots=true;lotSpinner.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,labels));lotSpinner.setSelection(selected,false);configuringLots=false;
        if(!edit&&batch!=null){int next=nextStageByBatch.containsKey(batchId)?nextStageByBatch.get(batchId):initialStage;stageSpinner.setSelection(Math.max(0,Math.min(8,next-1)));}
        refreshMachineOptions(stageSpinner.getSelectedItemPosition()+1);
    }
    private String defaultMachine(int stage){switch(stage){case 1:return "Intake scale";case 2:return "Calibrator 1";case 3:return "Steamer 1";case 4:return "Sheller 1";case 5:return "Borma dryer 1";case 6:return "Humidification chamber";case 7:return "Peeling line";case 8:return "Colour sorter 1";default:return "Packing station · Metal detector";}}
    private void refreshMachineOptions(int stage){if(machineSpinner==null)return;List<String> names=new ArrayList<>();String preferred=machineByStage.get(stage);if(preferred==null&&existing!=null&&existing.getStage()==stage)preferred=existing.getMachine();for(StageRecordEntity r:machineRecords)if(r.getStage()==stage&&r.getMachine()!=null&&!r.getMachine().trim().isEmpty()&&!names.contains(r.getMachine()))names.add(r.getMachine());if(!names.contains(defaultMachine(stage)))names.add(defaultMachine(stage));if(preferred!=null&&!preferred.isEmpty()&&!names.contains(preferred))names.add(0,preferred);if(names.isEmpty())names.add(defaultMachine(stage));int index=preferred==null?names.indexOf(defaultMachine(stage)):names.indexOf(preferred);configuringMachines=true;machineSpinner.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,names));machineSpinner.setSelection(Math.max(0,index),false);configuringMachines=false;}
    private boolean stageHasMoisture(int s){return s==1||s==3||s==4||s==5||s==6||s==9;}
    private boolean showMoisture(int s){return stageHasMoisture(s);}
    private TextWatcher watcher(){return new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int st,int before,int count){updateCalculated();}public void afterTextChanged(Editable e){}};}
    private void updateCalculated(){if(lossText==null)return;double i=number(input),o=number(output);String line="Loss "+fmt(i-o)+" kg · calculated from weights, not typed in";if(stageSpinner!=null&&stageSpinner.getSelectedItemPosition()==8&&batch!=null&&batch.getWeightKg()>0)line+=" · Production KOR "+fmt(o/batch.getWeightKg()*1000)+" g/kg";lossText.setText(line);}
    private void pickDate(){StageDateDialog.newInstance(selectedDate).show(getChildFragmentManager(),"stage_date");}
    private void saveRecord(SessionManager session){
        if(session.getUserRole()==UserEntity.UserRole.OPERATOR &&
                !com.afrinuts.farmos.utils.PlantAssignment.allows(assignmentUser,stageSpinner.getSelectedItemPosition()+1)) {
            Toast.makeText(requireContext(),"Outside your assignment · "+com.afrinuts.farmos.utils.PlantAssignment.label(assignmentUser),Toast.LENGTH_LONG).show(); return;
        }
        if(!edit && stageSpinner.getSelectedItemPosition()==1 && !recordsByBatchStage.containsKey(batchId+":2")){
            String selected=batchId;
            android.content.Context app=requireContext().getApplicationContext();
            new Thread(()->{
                try{
                    AppDatabase db=AppDatabase.getInstance(app);
                    QualityBatchEntity b=db.qualityBatchDao().getBatchById(Long.parseLong(selected));
                    List<String> bins=b==null?java.util.Collections.emptyList():StagingReleases.occupied(db,b.getFarmId(),b.getId());
                    if(isAdded())requireActivity().runOnUiThread(()->{
                        if(!selected.equals(batchId)||stageSpinner.getSelectedItemPosition()!=1)return;
                        if(b==null){Toast.makeText(requireContext(),"Batch unavailable",Toast.LENGTH_LONG).show();return;}
                        if(bins.isEmpty()){saveRecord(session,null);return;}
                        if(getChildFragmentManager().findFragmentByTag("staging_release_gate")==null)
                            StagingReleaseGateDialog.newInstance(selected,android.text.TextUtils.join(", ",bins))
                                    .show(getChildFragmentManager(),"staging_release_gate");
                    });
                }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->Toast.makeText(requireContext(),"Could not check staging bins",Toast.LENGTH_LONG).show());}
            }).start();return;
        }
        saveRecord(session,null);
    }
    private void saveRecord(SessionManager session,String releaseOverride){int selectedStage=stageSpinner.getSelectedItemPosition()+1;
        if(session.getUserRole()==UserEntity.UserRole.OPERATOR && !com.afrinuts.farmos.utils.PlantAssignment.allows(assignmentUser,selectedStage)){
            Toast.makeText(requireContext(),"Outside your assignment · "+com.afrinuts.farmos.utils.PlantAssignment.label(assignmentUser),Toast.LENGTH_LONG).show(); return;
        }
        if(session.getUserRole()==UserEntity.UserRole.OPERATOR && !edit &&
                (!nextStageByBatch.containsKey(batchId) || nextStageByBatch.get(batchId)!=selectedStage)) {
            Toast.makeText(requireContext(),"Record the next stage for this lot.",Toast.LENGTH_LONG).show(); return;
        }
        if(!edit&&selectedStage==9&&recordsByBatchStage.containsKey(batchId+":9")){Toast.makeText(requireContext(),"This lot is already packed after stage 9. Edit the packing record to make a correction.",Toast.LENGTH_LONG).show();return;}double i=number(input),o=number(output);if(i<=0||o<=0){Toast.makeText(requireContext(),"Enter valid input and output weights",Toast.LENGTH_LONG).show();return;}int stage=stageSpinner.getSelectedItemPosition()+1;if(o>i&&stage!=3&&stage!=6){Toast.makeText(requireContext(),"Output cannot exceed input except at steaming / roasting and humidification, where moisture gain is expected",Toast.LENGTH_LONG).show();return;}if(stageHasMoisture(stage)&&(moisture==null||moisture.getText().toString().trim().isEmpty())){Toast.makeText(requireContext(),"Moisture out is required at this stage",Toast.LENGTH_LONG).show();return;}
        if (!validateStageFields(stage, i, o)) return;
        StageRecordEntity targetExisting=recordsByBatchStage.get(batchId+":"+stage);if(existing!=null&&existing.getStage()==stage)targetExisting=existing;
        StageRecordEntity item=targetExisting==null?new StageRecordEntity():targetExisting;long now=System.currentTimeMillis();if(targetExisting==null)item.setId("STAGE-"+(batch==null?batchId:batch.getBatchNumber())+"-"+stage+"-"+now);item.setBatchId(batchId);item.setStage(stage);item.setInputWeightKg(i);item.setOutputWeightKg(o);item.setLossKg(i-o);item.setMoisturePct(showMoisture(stage)&&!moisture.getText().toString().trim().isEmpty()?number(moisture):null);if(targetExisting==null){item.setOperatorId(session.getUserUid());item.setOperatorName(session.getUserName());}item.setMachine(machineSpinner.getSelectedItem()==null?"":machineSpinner.getSelectedItem().toString());item.setShift((String)shiftSpinner.getSelectedItem());item.setDate(selectedDate);item.setLotAgeDays(batch==null?0:(int)Math.max(0,(now-batch.getProcessingDate())/86400000L));JsonObject details=new JsonObject();for(Map.Entry<String,EditText> f:detailFields.entrySet())details.addProperty(f.getKey(),f.getValue().getText().toString().trim());if(stage==2&&releaseOverride!=null){
            JsonObject override=new JsonObject();override.addProperty("reason",releaseOverride);
            override.addProperty("who",session.getUserName());override.addProperty("whoId",session.getUserUid());
            override.addProperty("when",now);details.add("Staging release override",override);
        }
        if(stage==8){JsonObject mix=new JsonObject();for(String grade:new String[]{"W180","W240","W320","W450","Broken","Splits"}){EditText e=detailFields.get(grade+" (kg)");mix.addProperty(grade,e==null?0:number(e));}details.addProperty("Grade mix JSON (colour → shape → size)",mix.toString());}item.setStageDataJson(details.toString());if(targetExisting!=null){JsonArray audit;try{audit=new Gson().fromJson(targetExisting.getCorrectionsJson(),JsonArray.class);}catch(Exception e){audit=new JsonArray();}JsonObject oldValue=new JsonObject();oldValue.addProperty("inputWeightKg",targetExisting.getInputWeightKg());oldValue.addProperty("outputWeightKg",targetExisting.getOutputWeightKg());oldValue.addProperty("moisturePct",targetExisting.getMoisturePct());oldValue.addProperty("machine",targetExisting.getMachine());oldValue.addProperty("shift",targetExisting.getShift());oldValue.addProperty("date",targetExisting.getDate());oldValue.addProperty("stageDataJson",targetExisting.getStageDataJson());JsonObject newValue=new JsonObject();newValue.addProperty("inputWeightKg",item.getInputWeightKg());newValue.addProperty("outputWeightKg",item.getOutputWeightKg());newValue.addProperty("moisturePct",item.getMoisturePct());newValue.addProperty("machine",item.getMachine());newValue.addProperty("shift",item.getShift());newValue.addProperty("date",item.getDate());newValue.addProperty("stageDataJson",item.getStageDataJson());JsonObject correction=new JsonObject();correction.add("oldValue",oldValue);correction.add("newValue",newValue);correction.addProperty("who",session.getUserName());correction.addProperty("whoId",session.getUserUid());correction.addProperty("when",now);audit.add(correction);item.setCorrectionsJson(audit.toString());}
        StageRecordEntity recordToSave=targetExisting;
        android.content.Context app=requireContext().getApplicationContext();
        new Thread(()->{long farmId=1;String roles="";try{UserEntity u=AppDatabase.getInstance(app).userDao().getUserByUid(session.getUserUid());if(u!=null){if(u.getFarmId()>0)farmId=u.getFarmId();roles=u.getBusinessRoles();}}catch(Exception ignored){}
        final String printRoles=roles;
        StageRecordRepository repo=new StageRecordRepository(app,farmId);StageRecordRepository.Callback callback=new StageRecordRepository.Callback(){public void onSuccess(){if(!isAdded())return;getParentFragmentManager().setFragmentResult("plant_stage_saved",new Bundle());Toast.makeText(requireContext(),"Stage recorded",Toast.LENGTH_SHORT).show();
            android.app.Activity host=requireActivity();QualityBatchEntity packedBatch=batch;dismiss();
            if(stage==9&&!edit&&packedBatch!=null&&com.afrinuts.farmos.utils.AccessMap.canPrintWarehouseLabels(session.getUserRole(),printRoles))
                host.getWindow().getDecorView().post(()->WarehouseSheet.show(host,"Packing complete","Carton labels",new TextView(host){{setText("Print the recorded carton labels now, or from Finished lot detail later.");}},"Later","Preview carton labels",d->{
                    WarehouseLabelPrints.cartons(host,packedBatch,item,printRoles,()->{});return true;
                }));}public void onError(String e){if(isAdded())Toast.makeText(requireContext(),"Could not save stage: "+e,Toast.LENGTH_LONG).show();}};if(recordToSave==null)repo.insertStageRecord(item,callback);else repo.updateStageRecord(item,callback);
        }).start();
    }
    private double number(EditText e){if(e==null)return 0;try{return Double.parseDouble(e.getText().toString().replace(",","").trim());}catch(Exception ex){return 0;}}
    private boolean validateStageFields(int stage,double inputKg,double outputKg){
        for(Map.Entry<String,EditText> entry:detailFields.entrySet()){
            String name=entry.getKey().toLowerCase(Locale.ROOT);if(!(name.contains("weight")||name.contains("moisture")||name.contains("kor")||name.contains("count")||name.contains("cost")||name.contains("price")||name.contains("temperature")||name.contains("pressure")||name.contains("time")||name.contains("efficiency")||name.contains("breakage")||name.contains("uncut")||name.contains("reject")||name.contains("recovery")||name.contains("defect")))continue;
            String raw=entry.getValue().getText().toString().trim();if(raw.isEmpty())continue;double value;try{value=Double.parseDouble(raw.replace(",",""));}catch(Exception ex){Toast.makeText(requireContext(),entry.getKey()+" must be numeric",Toast.LENGTH_LONG).show();return false;}
            if(value<0||(name.contains("%")&&value>100)){Toast.makeText(requireContext(),entry.getKey()+" is outside its valid range",Toast.LENGTH_LONG).show();return false;}
        }
        if(stage==8||stage==9){double sum=0;for(String grade:new String[]{"W180","W240","W320","W450","Broken","Splits"}){EditText e=detailFields.get(grade+" (kg)");if(e!=null&&!e.getText().toString().trim().isEmpty())sum+=number(e);}double expected=stage==8?outputKg:sum;if(stage==8&&Math.abs(sum-expected)>0.01){Toast.makeText(requireContext(),"Grade weights must sum to the stage output",Toast.LENGTH_LONG).show();return false;}if(stage==9){StageRecordEntity grading=recordsByBatchStage.get(batchId+":8");if(grading==null&&!(edit&&existing!=null&&existing.getStage()==9)){Toast.makeText(requireContext(),"Record stage 8 grade mix before dispatch quantities.",Toast.LENGTH_LONG).show();return false;}if(grading!=null)try{JsonObject d=new Gson().fromJson(grading.getStageDataJson(),JsonObject.class);JsonObject mix=JsonParser.parseString(d.get("Grade mix JSON (colour → shape → size)").getAsString()).getAsJsonObject();double expectedMix=0;for(String grade:new String[]{"W180","W240","W320","W450","Broken","Splits"})expectedMix+=mix.has(grade)?mix.get(grade).getAsDouble():0;if(Math.abs(sum-expectedMix)>0.01){Toast.makeText(requireContext(),"Dispatch quantities must sum to the stage 8 grade mix",Toast.LENGTH_LONG).show();return false;}}catch(Exception ignored){}}}
        if(stage==9){
            StageRecordEntity grading=recordsByBatchStage.get(batchId+":8");
            if(grading!=null)try{
                JsonObject data=JsonParser.parseString(grading.getStageDataJson()).getAsJsonObject();
                JsonObject mix=JsonParser.parseString(data.get("Grade mix JSON (colour → shape → size)").getAsString()).getAsJsonObject();
                double sum=0;
                for(String grade:new String[]{"W180","W240","W320","W450","Broken","Splits"}){
                    double expected=mix.has(grade)?mix.get(grade).getAsDouble():0;
                    double actual=number(detailFields.get(grade+" (kg)"));sum+=actual;
                    if(Math.abs(actual-expected)>0.01){
                        Toast.makeText(requireContext(),grade+" must match the Stage 8 grade quantity",Toast.LENGTH_LONG).show();return false;
                    }
                }
                if(Math.abs(sum-outputKg)>0.01){
                    Toast.makeText(requireContext(),"Carton grade weights must sum to packed output",Toast.LENGTH_LONG).show();return false;
                }
            }catch(Exception e){
                Toast.makeText(requireContext(),"Verify the Stage 8 grade mix before packing",Toast.LENGTH_LONG).show();return false;
            }
        }
        return true;
    }
    private EditText field(LinearLayout host,String label,String hint){fieldLabel(host,label);EditText e=new EditText(requireContext());inputStyle(e,hint);String normalized=label.toLowerCase(Locale.ROOT);if(normalized.contains("weight")||normalized.contains("moisture")||normalized.contains("kor")||normalized.contains("count")||normalized.contains("cost")||normalized.contains("price")||normalized.contains("temperature")||normalized.contains("pressure")||normalized.contains("time")||normalized.contains("efficiency")||normalized.contains("breakage")||normalized.contains("uncut")||normalized.contains("reject")||normalized.contains("carton")||normalized.contains("recovery")||normalized.contains("output")||normalized.contains("shell weight")||normalized.contains("defect"))e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);else e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);host.addView(inputFrame(e));return e;}
    private void fieldLabel(LinearLayout host,String label){TextView t=text(label,14,0xFF3D3A35,true);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(16);p.bottomMargin=dp(8);host.addView(t,p);}
    private void inputStyle(EditText e,String hint){e.setSingleLine(true);e.setTextSize(15);e.setTextColor(0xFF1C1B1A);e.setHintTextColor(0xFF8D887F);e.setHint(hint);e.setPadding(dp(16),0,dp(16),0);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);GradientDrawable b=new GradientDrawable();b.setColor(0xFFF6F1E7);b.setCornerRadius(dp(16));b.setStroke(dp(1),0xFFE9E1CF);e.setBackground(b);}
    private View inputFrame(View v){v.setMinimumHeight(dp(52));return v;}
    private void displayInputStyle(TextView v){v.setGravity(Gravity.CENTER_VERTICAL);v.setMinHeight(dp(52));v.setPadding(dp(16),0,dp(16),0);v.setBackground(inputBackground());}
    private View spinnerFrame(Spinner s){FrameLayout frame=new FrameLayout(requireContext());frame.setMinimumHeight(dp(52));frame.setBackground(inputBackground());s.setBackgroundColor(Color.TRANSPARENT);s.setPadding(dp(12),0,dp(42),0);frame.addView(s,new FrameLayout.LayoutParams(-1,dp(52)));ImageView arrow=dropdownArrow();FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(18),dp(18),Gravity.END|Gravity.CENTER_VERTICAL);p.rightMargin=dp(16);frame.addView(arrow,p);return frame;}
    private ImageView dropdownArrow(){ImageView arrow=new ImageView(requireContext());arrow.setImageResource(R.drawable.ic_chevron_down);arrow.setColorFilter(0xFF59544C);return arrow;}
    private GradientDrawable inputBackground(){GradientDrawable b=new GradientDrawable();b.setColor(0xFFF6F1E7);b.setCornerRadius(dp(16));b.setStroke(dp(1),0xFFE9E1CF);return b;}
    private Button button(String label,boolean primary){Button b=new Button(requireContext());b.setText(label);b.setAllCaps(false);b.setTextSize(15);b.setTypeface(null,Typeface.BOLD);b.setTextColor(primary?Color.WHITE:0xFF1C1B1A);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?0xFF0E6B3C:0xFFF3EAD8));return b;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private String fmt(double v){return String.format(Locale.getDefault(),"%.1f",v);}private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
}
