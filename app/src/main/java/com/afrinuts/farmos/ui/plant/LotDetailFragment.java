package com.afrinuts.farmos.ui.plant;

import android.app.DatePickerDialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class LotDetailFragment extends Fragment {
    private static final String ARG_ID="id";
    private String batchId;
    private LinearLayout content;
    private QualityBatchEntity batch;
    private List<StageRecordEntity> records=new ArrayList<>();
    private String businessRoles="";
    public static LotDetailFragment newInstance(String id){LotDetailFragment f=new LotDetailFragment();Bundle b=new Bundle();b.putString(ARG_ID,id);f.setArguments(b);return f;}
    @Override public void onCreate(@Nullable Bundle state){super.onCreate(state);getParentFragmentManager().setFragmentResultListener("plant_stage_saved",this,(key,result)->load());}
    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state){batchId=getArguments()==null?null:getArguments().getString(ARG_ID);ScrollView scroll=new ScrollView(requireContext());scroll.setFillViewport(true);content=new LinearLayout(requireContext());content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(18),dp(18),dp(18),dp(26));scroll.addView(content);load();return scroll;}
    @Override public void onResume(){super.onResume();if(content!=null)load();}
    private void load(){android.content.Context app=requireContext().getApplicationContext();String uid=new SessionManager(app).getUserUid();new Thread(()->{try{AppDatabase db=AppDatabase.getInstance(app);batch=db.qualityBatchDao().getBatchById(Long.parseLong(batchId));records=db.stageRecordDao().getByBatchId(batchId);UserEntity user=db.userDao().getUserByUid(uid);businessRoles=user==null?"":user.getBusinessRoles();}catch(Exception ignored){}if(isAdded())requireActivity().runOnUiThread(this::render);}).start();}
    private void render(){if(!isAdded()||content==null)return;content.removeAllViews();header();hero();stats();sectionTitle("Stage timeline",records.size()+" stages");for(int i=1;i<=9;i++)stageRow(i);moisture();massBalance();actions();}
    private void header(){LinearLayout row=new LinearLayout(requireContext());row.setGravity(Gravity.CENTER_VERTICAL);Button back=button("‹",false);back.setOnClickListener(v->{if(getActivity() instanceof LotDetailActivity)getActivity().finish();else content.removeAllViews();});row.addView(back);TextView t=text("Lot details",20,0xFF1C1B1A,true);t.setGravity(Gravity.CENTER);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));Button edit=button("✎",false);edit.setOnClickListener(v->editLastRecord());row.addView(edit);Button more=button("⋮",false);row.addView(more);content.addView(row);}
    private void hero(){String number=batch==null?batchId:batch.getBatchNumber();String supplier=batch==null||batch.getSupplierName()==null?"RCN lot":batch.getSupplierName();QualityBatchEntity.QualityGrade g=batch==null?null:batch.getIntakeGrade();double weight=batch==null?0:batch.getWeightKg();LinearLayout card=section();card.addView(text("◢    "+number,22,0xFF1C1B1A,true));card.addView(text(supplier,15,0xFF59544C,false));card.addView(text(records.isEmpty()?"Not in process":"At "+stageName(lastStage())+"   ·   Stage "+lastStage()+" of 9",14,0xFF0A5530,true));card.addView(text("INTAKE WEIGHT                         GRADE",12,0xFF59544C,true));card.addView(text(String.format(Locale.getDefault(),"%,.0f kg                     %s",weight,g==null?"—":g.getDisplayName()),16,0xFF1C1B1A,true));content.addView(card);}
    private void stats(){double packed=0,net=0;for(StageRecordEntity r:records){net+=r.getLossKg();if(r.getStage()==9)packed=r.getOutputWeightKg();}LinearLayout row=new LinearLayout(requireContext());row.setOrientation(LinearLayout.HORIZONTAL);row.addView(stat("Packed output",packed>0?fmt(packed)+" kg":"—"),new LinearLayout.LayoutParams(0,-2,1));row.addView(stat("Net loss",records.isEmpty()?"—":fmt(net)+" kg"),new LinearLayout.LayoutParams(0,-2,1));row.addView(stat("Current stage",records.isEmpty()?"—":lastStage()+" of 9"),new LinearLayout.LayoutParams(0,-2,1));content.addView(row);}
    private void stageRow(int stage){StageRecordEntity r=null;for(StageRecordEntity x:records)if(x.getStage()==stage)r=x;LinearLayout card=section();card.addView(text(stage+"   "+stageName(stage)+"      "+(r==null?"PENDING":stage==lastStage()?"CURRENT":"DONE"),16,0xFF1C1B1A,true));if(r!=null){LinearLayout metrics=new LinearLayout(requireContext());metrics.setOrientation(LinearLayout.HORIZONTAL);metrics.addView(metric("INPUT",fmt(r.getInputWeightKg())),new LinearLayout.LayoutParams(0,-2,1));metrics.addView(metric("OUTPUT",fmt(r.getOutputWeightKg())),new LinearLayout.LayoutParams(0,-2,1));metrics.addView(metric("LOSS",fmt(r.getLossKg())),new LinearLayout.LayoutParams(0,-2,1));card.addView(metrics);card.addView(text("Operator  "+r.getOperatorName()+" · "+r.getShift(),14,0xFF59544C,false));card.addView(text("Machine  "+r.getMachine()+" · "+new SimpleDateFormat("d MMM yyyy",Locale.US).format(new Date(r.getDate())),14,0xFF59544C,false));if(stage==9&&batch!=null&&batch.getWeightKg()>0)card.addView(text("Production KOR  "+String.format(Locale.getDefault(),"%.0f g/kg",r.getOutputWeightKg()/batch.getWeightKg()*1000),15,0xFF0A5530,true));}content.addView(card);}
    private void moisture(){LinearLayout c=section();sectionTitleIn(c,"Moisture ladder","6 points");String[] names={"Intake / storage","After steaming / roasting","After shelling / cutting","After borma drying","After humidification","At packing / metal detection"};int[] stages={1,3,4,5,6,9};for(int i=0;i<stages.length;i++){StageRecordEntity r=null;for(StageRecordEntity x:records)if(x.getStage()==stages[i])r=x;c.addView(text(names[i]+"       "+(r==null||r.getMoisturePct()==null?"Not recorded":r.getMoisturePct()+"%"),14,0xFF3D3A35,false));}content.addView(c);}
    private void massBalance(){LinearLayout c=section();sectionTitleIn(c,"Mass balance","kg");for(StageRecordEntity r:records)c.addView(text(stageName(r.getStage())+"     "+fmt(r.getInputWeightKg())+"   "+fmt(r.getOutputWeightKg())+"   "+fmt(r.getLossKg()),13,0xFF3D3A35,false));double intake=batch==null?0:batch.getWeightKg(),packed=0,loss=0;for(StageRecordEntity r:records){loss+=r.getLossKg();if(r.getStage()==9)packed=r.getOutputWeightKg();}c.addView(text("Intake "+fmt(intake)+" kg  =  Packed output "+fmt(packed)+" kg  +  Net loss "+fmt(loss)+" kg",14,0xFF1C1B1A,true));content.addView(c);}
    private void actions(){SessionManager sm=new SessionManager(requireContext());UserEntity.UserRole role=sm.getUserRole();boolean can=AccessMap.canUseFab("RECORD_STAGE",role,businessRoles);if(!can)return;LinearLayout row=new LinearLayout(requireContext());row.setOrientation(LinearLayout.HORIZONTAL);Button back=button("Back to Line",false);back.setOnClickListener(v->{if(getActivity() instanceof LotDetailActivity)getActivity().finish();});Button record=button("Record a stage",true);record.setOnClickListener(v->RecordStageDialog.newInstance(batchId,Math.min(9,lastStage()+1),false).show(getParentFragmentManager(),"record_stage"));row.addView(back,new LinearLayout.LayoutParams(0,dp(52),1));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,dp(52),1);rp.leftMargin=dp(10);row.addView(record,rp);content.addView(row);}
    private void editLastRecord(){if(records.isEmpty())return;StageRecordEntity r=records.get(records.size()-1);SessionManager sm=new SessionManager(requireContext());boolean allowed=sm.getUserRole()==UserEntity.UserRole.SUPERVISOR||(sm.getUserRole()==UserEntity.UserRole.OPERATOR&&sm.getUserUid().equals(r.getOperatorId()));if(allowed)RecordStageDialog.editInstance(batchId,r.getStage(),r).show(getParentFragmentManager(),"edit_stage");}
    private int lastStage(){int n=0;for(StageRecordEntity r:records)n=Math.max(n,r.getStage());return n;}
    private String stageName(int n){String[] a={"","Intake / storage","Calibration","Steaming / roasting","Shelling / cutting","Borma drying","Humidification","Peeling","Grading / colour sorting","Packing / metal detection"};return n>=0&&n<a.length?a[n]:"Processing";}
    private LinearLayout section(){LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(16),dp(14),dp(16),dp(14));c.setBackgroundResource(R.drawable.bg_farm_summary_white);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(12);c.setLayoutParams(p);return c;}
    private View stat(String label,String value){LinearLayout c=section();c.addView(text(label,13,0xFF59544C,true));c.addView(text(value,18,0xFF1C1B1A,true));return c;}
    private View metric(String label,String value){LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(8),dp(8),dp(6),dp(8));c.setBackgroundColor(0xFFF6F1E7);c.addView(text(label,11,0xFF59544C,true));c.addView(text(value+" kg",14,0xFF1C1B1A,true));return c;}
    private void sectionTitle(String title,String right){content.addView(text(title+"                                      "+right,18,0xFF1C1B1A,true));}
    private void sectionTitleIn(LinearLayout c,String title,String right){c.addView(text(title+"                         "+right,18,0xFF1C1B1A,true));}
    private Button button(String label,boolean primary){Button b=new Button(requireContext());b.setText(label);b.setAllCaps(false);b.setTextSize(15);b.setTypeface(null,Typeface.BOLD);b.setTextColor(primary?0xFFFFFFFF:0xFF1C1B1A);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?0xFF0E6B3C:0xFFF3EAD8));return b;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);t.setPadding(0,dp(4),0,dp(4));return t;}
    private String fmt(double v){return String.format(Locale.getDefault(),"%,.0f",v);}private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
}
