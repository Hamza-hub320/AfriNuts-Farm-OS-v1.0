package com.afrinuts.farmos.ui.plant;

import android.app.Dialog;
import android.app.DatePickerDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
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
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.repository.StageRecordRepository;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public class RecordStageDialog extends DialogFragment {
    private static final String A_BATCH="batch", A_STAGE="stage", A_EDIT="edit", A_RECORD="record";
    private String batchId; private int initialStage; private boolean edit;
    private StageRecordEntity existing; private QualityBatchEntity batch;
    private EditText input,output,moisture,machine; private Spinner stageSpinner,shiftSpinner;
    private TextView lossText,dateText,operatorText,moistureLabel; private long selectedDate=System.currentTimeMillis();
    private final Map<String,EditText> detailFields=new LinkedHashMap<>();
    private final Map<Integer,Map<String,String>> stagedDetails=new LinkedHashMap<>();
    private LinearLayout detailHost;
    private int renderedStage;
    public static RecordStageDialog newInstance(String batchId,int stage,boolean edit){RecordStageDialog f=new RecordStageDialog();Bundle b=new Bundle();b.putString(A_BATCH,batchId);b.putInt(A_STAGE,Math.max(1,Math.min(9,stage)));b.putBoolean(A_EDIT,edit);f.setArguments(b);return f;}
    public static RecordStageDialog editInstance(String batchId,int stage,StageRecordEntity record){RecordStageDialog f=newInstance(batchId,stage,true);f.requireArguments().putString(A_RECORD,new Gson().toJson(record));return f;}
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        Bundle a=getArguments();batchId=a==null?"":a.getString(A_BATCH,"");initialStage=a==null?1:a.getInt(A_STAGE,1);edit=a!=null&&a.getBoolean(A_EDIT);
        if(edit&&a.getString(A_RECORD)!=null)try{existing=new Gson().fromJson(a.getString(A_RECORD),StageRecordEntity.class);selectedDate=existing.getDate();}catch(Exception ignored){}
        Dialog dialog=new Dialog(requireContext());LinearLayout sheet=new LinearLayout(requireContext());sheet.setOrientation(LinearLayout.VERTICAL);sheet.setPadding(dp(24),dp(22),dp(24),dp(20));GradientDrawable bg=new GradientDrawable();bg.setColor(Color.WHITE);bg.setCornerRadius(dp(28));sheet.setBackground(bg);sheet.setElevation(dp(22));
        LinearLayout header=new LinearLayout(requireContext());header.setGravity(Gravity.CENTER_VERTICAL);TextView title=text(edit?"Correct stage record":"Record a stage",20,0xFF1C1B1A,true);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));Button close=button("×",false);header.addView(close,new LinearLayout.LayoutParams(dp(36),dp(36)));close.setOnClickListener(v->dismiss());sheet.addView(header);
        SessionManager session=new SessionManager(requireContext());operatorText=text(edit&&existing!=null?"Original operator: "+existing.getOperatorName()+" · "+existing.getShift():"Operator: "+session.getUserName()+" · Shift A",14,0xFF59544C,true);sheet.addView(operatorText);
        ScrollView scroll=new ScrollView(requireContext());LinearLayout fields=new LinearLayout(requireContext());fields.setOrientation(LinearLayout.VERTICAL);fields.setPadding(0,dp(12),0,dp(12));scroll.addView(fields,new ScrollView.LayoutParams(-1,-2));sheet.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        android.content.Context app = requireContext().getApplicationContext();
        androidx.fragment.app.FragmentActivity activity = requireActivity();
        new Thread(()->{try{batch=AppDatabase.getInstance(app).qualityBatchDao().getBatchById(Long.parseLong(batchId));}catch(Exception ignored){}if(isAdded())activity.runOnUiThread(()->{if(isAdded())buildFields(fields,session);});}).start();
        LinearLayout actions=new LinearLayout(requireContext());actions.setOrientation(LinearLayout.HORIZONTAL);Button cancel=button("Cancel",false),save=button("Record stage",true);actions.addView(cancel,new LinearLayout.LayoutParams(0,dp(52),1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1);p.leftMargin=dp(12);actions.addView(save,p);cancel.setOnClickListener(v->dismiss());save.setOnClickListener(v->saveRecord(session));sheet.addView(actions);
        dialog.setContentView(sheet);Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams lp=w.getAttributes();lp.dimAmount=.48f;lp.gravity=Gravity.BOTTOM;w.setAttributes(lp);}
        dialog.setOnShowListener(d->{Window win=dialog.getWindow();if(win!=null){int width=getResources().getConfiguration().smallestScreenWidthDp>=600?Math.min(dp(620),getResources().getDisplayMetrics().widthPixels-dp(32)):getResources().getDisplayMetrics().widthPixels-dp(32);int height=Math.min(getResources().getDisplayMetrics().heightPixels-dp(48),dp(860));win.setLayout(width,height);if(getResources().getConfiguration().smallestScreenWidthDp>=600)win.setGravity(Gravity.CENTER);}});return dialog;
    }
    private void buildFields(LinearLayout fields,SessionManager session){if(!isAdded()||fields.getChildCount()>0)return;
        fieldLabel(fields,"Lot");TextView lot=text(batch==null?batchId:batch.getBatchNumber(),15,0xFF1C1B1A,true);inputFrame(lot);fields.addView(lot);
        fieldLabel(fields,"Stage");stageSpinner=new Spinner(requireContext());String[] stages={"1 · Intake / storage","2 · Calibration","3 · Steaming / roasting","4 · Shelling / cutting","5 · Borma drying","6 · Humidification","7 · Peeling","8 · Grading / colour sorting","9 · Packing / metal detection"};stageSpinner.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,stages));stageSpinner.setSelection(Math.max(0,Math.min(8,initialStage-1)));fields.addView(spinnerFrame(stageSpinner));
        input=field(fields,"Input weight (kg)","0");output=field(fields,"Output weight (kg)","0");
        fieldLabel(fields,"Moisture (%)");moistureLabel=(TextView)fields.getChildAt(fields.getChildCount()-1);moisture=new EditText(requireContext());inputStyle(moisture,"");fields.addView(inputFrame(moisture));
        fieldLabel(fields,"Machine");machine=new EditText(requireContext());inputStyle(machine,"Machine name");fields.addView(inputFrame(machine));
        fieldLabel(fields,"Shift");shiftSpinner=new Spinner(requireContext());shiftSpinner.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,new String[]{"Shift A","Shift B"}));fields.addView(spinnerFrame(shiftSpinner));
        fieldLabel(fields,"Date");dateText=text(new SimpleDateFormat("d MMM yyyy",Locale.US).format(new Date(selectedDate))+"     ▦",15,0xFF1C1B1A,true);inputFrame(dateText);fields.addView(dateText);dateText.setOnClickListener(v->pickDate());
        fieldLabel(fields,"Calculated");lossText=text("Loss — kg · calculated from weights, not typed in",14,0xFF0A5530,true);lossText.setPadding(dp(12),dp(10),dp(12),dp(10));lossText.setBackgroundColor(0xFFE3F0E7);fields.addView(lossText);
        detailHost=new LinearLayout(requireContext());detailHost.setOrientation(LinearLayout.VERTICAL);fields.addView(detailHost);
        if(existing!=null){try{com.google.gson.JsonObject saved=new Gson().fromJson(existing.getStageDataJson(),com.google.gson.JsonObject.class);if(saved!=null)for(String key:saved.keySet())stagedDetails.computeIfAbsent(existing.getStage(),k->new LinkedHashMap<>()).put(key,saved.get(key).getAsString());}catch(Exception ignored){}}
        stageSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){renderStageDetails(position+1);updateCalculated();}});
        renderStageDetails(initialStage);
        input.addTextChangedListener(watcher());output.addTextChangedListener(watcher());
        if(existing!=null){input.setText(fmt(existing.getInputWeightKg()));output.setText(fmt(existing.getOutputWeightKg()));if(existing.getMoisturePct()!=null)moisture.setText(fmt(existing.getMoisturePct()));machine.setText(existing.getMachine());shiftSpinner.setSelection("Shift B".equals(existing.getShift())?1:0);stageSpinner.setEnabled(false);}
        shiftSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){operatorText.setText("Operator: "+session.getUserName()+" · "+(position==1?"Shift B":"Shift A"));}});
        updateCalculated();
    }
    private void renderStageDetails(int stage){
        if(detailHost==null||!isAdded())return;
        if(detailFields.size()>0){Map<String,String> current=stagedDetails.computeIfAbsent(renderedStage,k->new LinkedHashMap<>());for(Map.Entry<String,EditText> entry:detailFields.entrySet())current.put(entry.getKey(),entry.getValue().getText().toString());}
        moisture.setVisibility(showMoisture(stage)?View.VISIBLE:View.GONE);moistureLabel.setVisibility(showMoisture(stage)?View.VISIBLE:View.GONE);
        detailHost.removeAllViews();detailFields.clear();addStageSpecific(detailHost,stage);
        Map<String,String> values=stagedDetails.get(stage);
        if(values!=null){for(Map.Entry<String,EditText> value:detailFields.entrySet())if(values.containsKey(value.getKey()))value.getValue().setText(values.get(value.getKey()));}
        else if(existing!=null&&existing.getStage()==stage)try{com.google.gson.JsonObject saved=new Gson().fromJson(existing.getStageDataJson(),com.google.gson.JsonObject.class);if(saved!=null)for(Map.Entry<String,EditText> savedValue:detailFields.entrySet())if(saved.has(savedValue.getKey()))savedValue.getValue().setText(saved.get(savedValue.getKey()).getAsString());}catch(Exception ignored){}
        renderedStage=stage;
    }
    private void addStageSpecific(LinearLayout fields,int stage){String[] names;switch(stage){case 1:names=new String[]{"Supplier","Origin","Price","Transport cost","Nut count","Defects","Lab KOR (lb/bag)","Storage location","Bag count"};break;case 2:names=new String[]{"18 mm weight","20 mm weight","22 mm weight","24 mm weight",">24 mm weight"};break;case 3:names=new String[]{"Method","Temperature","Pressure","Time","Rest time"};break;case 4:names=new String[]{"Whole recovery (%)","Breakage (%)","Uncut (%)","Worker output per shift","Shell weight out"};break;case 5:names=new String[]{"Temperature","Time","Moisture in","Moisture out"};break;case 6:names=new String[]{"Surface moisture","Time","Time to peeling"};break;case 7:names=new String[]{"First pass efficiency (%)","Breakage (%)","Testa weight out"};break;case 8:names=new String[]{"Grade mix JSON (colour → shape → size)","Packed wholes (%)","Rejects","Reject reason"};break;default:names=new String[]{"Moisture before packing","Vacuum / flush","Metal detection result","Lot code","Production code","Date code","Carton count","Dispatch quantity by grade"};}
        for(String name:names){if(stage==8&&name.startsWith("Grade mix")&&sessionRole()!=UserEntity.UserRole.QC_OFFICER)continue;EditText e=field(fields,name,name.toLowerCase(Locale.ROOT).contains("json")?"{}":"");detailFields.put(name,e);}
    }
    private UserEntity.UserRole sessionRole(){return new SessionManager(requireContext()).getUserRole();}
    private boolean stageHasMoisture(int s){return s==1||s==3||s==5||s==6||s==9;}
    private boolean showMoisture(int s){return stageHasMoisture(s)||s==4;}
    private TextWatcher watcher(){return new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int st,int before,int count){updateCalculated();}public void afterTextChanged(Editable e){}};}
    private void updateCalculated(){if(lossText==null)return;double i=number(input),o=number(output);String line="Loss "+fmt(i-o)+" kg · calculated from weights, not typed in";if(stageSpinner!=null&&stageSpinner.getSelectedItemPosition()==8&&batch!=null&&batch.getWeightKg()>0)line+=" · Production KOR "+fmt(o/batch.getWeightKg()*1000)+" g/kg";lossText.setText(line);}
    private void pickDate(){Calendar c=Calendar.getInstance();c.setTimeInMillis(selectedDate);new DatePickerDialog(requireContext(),(v,y,m,d)->{Calendar x=Calendar.getInstance();x.set(y,m,d,12,0,0);selectedDate=x.getTimeInMillis();dateText.setText(new SimpleDateFormat("d MMM yyyy",Locale.US).format(new Date(selectedDate))+"     ▦");},c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show();}
    private void saveRecord(SessionManager session){double i=number(input),o=number(output);if(i<=0||o<0){Toast.makeText(requireContext(),"Enter valid input and output weights",Toast.LENGTH_LONG).show();return;}if(o>i){Toast.makeText(requireContext(),"Output weight cannot exceed input weight",Toast.LENGTH_LONG).show();return;}int stage=stageSpinner.getSelectedItemPosition()+1;if(stageHasMoisture(stage)&&(moisture==null||moisture.getText().toString().trim().isEmpty())){Toast.makeText(requireContext(),"Moisture is required at this stage",Toast.LENGTH_LONG).show();return;}
        StageRecordEntity item=existing==null?new StageRecordEntity():existing;long now=System.currentTimeMillis();if(existing==null)item.setId("STAGE-"+(batch==null?batchId:batch.getBatchNumber())+"-"+stage+"-"+now);item.setBatchId(batchId);item.setStage(stage);item.setInputWeightKg(i);item.setOutputWeightKg(o);item.setLossKg(i-o);item.setMoisturePct(showMoisture(stage)&&!moisture.getText().toString().trim().isEmpty()?number(moisture):null);if(existing==null){item.setOperatorId(session.getUserUid());item.setOperatorName(session.getUserName());}item.setMachine(machine.getText().toString().trim());item.setShift((String)shiftSpinner.getSelectedItem());item.setDate(selectedDate);item.setLotAgeDays(batch==null?0:(int)Math.max(0,(now-batch.getProcessingDate())/86400000L));JsonObject details=new JsonObject();for(Map.Entry<String,EditText> f:detailFields.entrySet())details.addProperty(f.getKey(),f.getValue().getText().toString().trim());item.setStageDataJson(details.toString());if(existing!=null){JsonArray audit;try{audit=new Gson().fromJson(existing.getCorrectionsJson(),JsonArray.class);}catch(Exception e){audit=new JsonArray();}JsonObject oldValue=new JsonObject();oldValue.addProperty("inputWeightKg",existing.getInputWeightKg());oldValue.addProperty("outputWeightKg",existing.getOutputWeightKg());oldValue.addProperty("moisturePct",existing.getMoisturePct());oldValue.addProperty("machine",existing.getMachine());oldValue.addProperty("shift",existing.getShift());oldValue.addProperty("date",existing.getDate());oldValue.addProperty("stageDataJson",existing.getStageDataJson());JsonObject newValue=new JsonObject();newValue.addProperty("inputWeightKg",item.getInputWeightKg());newValue.addProperty("outputWeightKg",item.getOutputWeightKg());newValue.addProperty("moisturePct",item.getMoisturePct());newValue.addProperty("machine",item.getMachine());newValue.addProperty("shift",item.getShift());newValue.addProperty("date",item.getDate());newValue.addProperty("stageDataJson",item.getStageDataJson());JsonObject correction=new JsonObject();correction.add("oldValue",oldValue);correction.add("newValue",newValue);correction.addProperty("who",session.getUserName());correction.addProperty("whoId",session.getUserUid());correction.addProperty("when",now);audit.add(correction);item.setCorrectionsJson(audit.toString());}
        android.content.Context app=requireContext().getApplicationContext();
        new Thread(()->{long farmId=1;try{UserEntity u=AppDatabase.getInstance(app).userDao().getUserByUid(session.getUserUid());if(u!=null&&u.getFarmId()>0)farmId=u.getFarmId();}catch(Exception ignored){}
        StageRecordRepository repo=new StageRecordRepository(app,farmId);StageRecordRepository.Callback callback=new StageRecordRepository.Callback(){public void onSuccess(){if(!isAdded())return;getParentFragmentManager().setFragmentResult("plant_stage_saved",new Bundle());Toast.makeText(requireContext(),"Stage recorded",Toast.LENGTH_SHORT).show();dismiss();}public void onError(String e){if(isAdded())Toast.makeText(requireContext(),"Could not save stage: "+e,Toast.LENGTH_LONG).show();}};if(existing==null)repo.insertStageRecord(item,callback);else repo.updateStageRecord(item,callback);
        }).start();
    }
    private double number(EditText e){if(e==null)return 0;try{return Double.parseDouble(e.getText().toString().replace(",","").trim());}catch(Exception ex){return 0;}}
    private EditText field(LinearLayout host,String label,String hint){fieldLabel(host,label);EditText e=new EditText(requireContext());inputStyle(e,hint);host.addView(inputFrame(e));return e;}
    private void fieldLabel(LinearLayout host,String label){TextView t=text(label,14,0xFF3D3A35,true);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(12);p.bottomMargin=dp(6);host.addView(t,p);}
    private void inputStyle(EditText e,String hint){e.setSingleLine(true);e.setTextSize(15);e.setTextColor(0xFF1C1B1A);e.setHintTextColor(0xFF8D887F);e.setHint(hint);e.setPadding(dp(16),0,dp(16),0);GradientDrawable b=new GradientDrawable();b.setColor(0xFFF6F1E7);b.setCornerRadius(dp(16));b.setStroke(dp(1),0xFFE9E1CF);e.setBackground(b);}
    private View inputFrame(View v){v.setMinimumHeight(dp(52));return v;}
    private View spinnerFrame(Spinner s){s.setMinimumHeight(dp(52));s.setBackground(inputBackground());return s;}
    private GradientDrawable inputBackground(){GradientDrawable b=new GradientDrawable();b.setColor(0xFFF6F1E7);b.setCornerRadius(dp(16));b.setStroke(dp(1),0xFFE9E1CF);return b;}
    private Button button(String label,boolean primary){Button b=new Button(requireContext());b.setText(label);b.setAllCaps(false);b.setTextSize(15);b.setTypeface(null,Typeface.BOLD);b.setTextColor(primary?Color.WHITE:0xFF1C1B1A);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?0xFF0E6B3C:0xFFF3EAD8));return b;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private String fmt(double v){return String.format(Locale.getDefault(),"%.1f",v);}private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
}
