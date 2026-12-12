package com.afrinuts.farmos.ui.plant;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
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
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.SessionManager;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Detail pane for raw RCN held in inventory. */
public class RcnDetailFragment extends Fragment {
    private static final String ARG_ID="id"; private String id; private LinearLayout content,fixedHeader;
    private QualityBatchEntity batch; private String supplier="—",businessRoles=""; private int fifo=1,total=1; private String oldestAhead=""; private boolean fifoBreach; private boolean tablet;
    public static RcnDetailFragment newInstance(String id){RcnDetailFragment f=new RcnDetailFragment();Bundle b=new Bundle();b.putString(ARG_ID,id);f.setArguments(b);return f;}
    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater i,@Nullable android.view.ViewGroup p,@Nullable Bundle s){
        id=getArguments()==null?null:getArguments().getString(ARG_ID); tablet=getResources().getConfiguration().smallestScreenWidthDp>=600;
        LinearLayout root=new LinearLayout(requireContext());root.setOrientation(LinearLayout.VERTICAL);fixedHeader=new LinearLayout(requireContext());fixedHeader.setOrientation(LinearLayout.VERTICAL);int side=dp(tablet?18:20),top=dp(tablet?14:8);fixedHeader.setPadding(side,top,side,0);root.addView(fixedHeader,new LinearLayout.LayoutParams(-1,-2));ScrollView scroll=new ScrollView(requireContext());content=new LinearLayout(requireContext());content.setOrientation(LinearLayout.VERTICAL);content.setPadding(side,0,side,dp(24));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));load();return root;
    }
    @Override public void onResume(){super.onResume();if(content!=null)load();}
    private void load(){
        String uid=new SessionManager(requireContext()).getUserUid();android.content.Context app=requireContext().getApplicationContext();
        new Thread(()->{try{
            AppDatabase db=AppDatabase.getInstance(app);UserEntity user=db.userDao().getUserByUid(uid);businessRoles=user==null?"":user.getBusinessRoles();batch=db.qualityBatchDao().getBatchById(Long.parseLong(id));
            List<QualityBatchEntity> allBatches=db.qualityBatchDao().getBatchesByFarmId(batch.getFarmId());List<StageRecordEntity> allRecords=db.stageRecordDao().getAll();
            java.util.Map<String,List<StageRecordEntity>> stageMap=new java.util.HashMap<>();for(StageRecordEntity record:allRecords)stageMap.computeIfAbsent(record.getBatchId(),k->new java.util.ArrayList<>()).add(record);
            List<QualityBatchEntity> eligible=new java.util.ArrayList<>();for(QualityBatchEntity b:allBatches)if(b.isRcn()&&b.isSaleable()&&stageMap.getOrDefault(String.valueOf(b.getId()),java.util.Collections.emptyList()).isEmpty()&&db.batchTraceabilityDao().getByQualityBatchId(b.getId())!=null)eligible.add(b);
            eligible.sort((a,b)->Long.compare(a.getProcessingDate(),b.getProcessingDate()));total=eligible.size();fifo=1;oldestAhead="";fifoBreach=false;
            for(int n=0;n<eligible.size();n++)if(eligible.get(n).getId()==batch.getId()){fifo=n+1;if(n>0){QualityBatchEntity ahead=eligible.get(0);oldestAhead=ahead.getBatchNumber()+" · "+age(ahead.getProcessingDate());}break;}
            fifoBreach=InventoryFragment.breachedRawIds(eligible,allBatches,new java.util.ArrayList<>(),stageMap).contains(batch.getId());
            if(batch.getSupplierId()!=null){SupplierEntity s=db.supplierDao().getSupplierById(batch.getSupplierId());if(s!=null)supplier=s.getName()+(empty(s.getRegion())?"":" · "+s.getRegion());}
        }catch(Exception ignored){}if(isAdded())requireActivity().runOnUiThread(this::render);}).start();
    }
    private void render(){
        content.removeAllViews();fixedHeader.removeAllViews();if(batch==null){text(content,"Lot unavailable",16,0xFF59544C,true);return;}
        UserEntity.UserRole role=new SessionManager(requireContext()).getUserRole();boolean qc=role==UserEntity.UserRole.QC_OFFICER;boolean canSend=role==UserEntity.UserRole.OWNER||role==UserEntity.UserRole.CEO||role==UserEntity.UserRole.SUPERVISOR||(role==UserEntity.UserRole.MANAGER&&com.afrinuts.farmos.utils.AccessMap.canOpenHub(5,role,businessRoles));
        header();if(!tablet)hero(qc);
        if(!qc){LinearLayout stats=new LinearLayout(requireContext());stats.addView(stat("Weight",fmt(batch.getWeightKg())+" kg",true),new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(0,-2,1);a.leftMargin=dp(10);stats.addView(stat("Age",age(batch.getProcessingDate()),false),a);LinearLayout.LayoutParams b=new LinearLayout.LayoutParams(0,-2,1);b.leftMargin=dp(10);stats.addView(stat("FIFO position",fifo+" of "+total,false),b);content.addView(stats,margins(-1,-2,0,dp(12),0,0));}
        LinearLayout quality=card();sectionHead(quality,"Intake & lab quality","Lab result");row(quality,"Supplier",supplier);row(quality,"Intake date",date(batch.getProcessingDate()));row(quality,"Lab KOR",fmt(batch.getKorGPerKg())+" g/kg");row(quality,"Moisture",fmt(batch.getMoistureContent())+"%");row(quality,"Nut count",batch.getNutCountPerKg()+" / kg");row(quality,"Defective",fmt(batch.getDefectiveRate())+"%");row(quality,"Mouldy",fmt(batch.getMouldyRate())+"%");row(quality,"Foreign matter",fmt(batch.getForeignMatter())+"%");row(quality,"Grade",batch.getQualityGrade().getDisplayName(),false);content.addView(quality,margins(-1,-2,0,dp(12),0,0));
        if(!qc){LinearLayout storage=card();sectionHead(storage,"Storage & FIFO","In store");row(storage,"Weight",fmt(batch.getWeightKg())+" kg");row(storage,"Age since intake",age(batch.getProcessingDate()));row(storage,"FIFO position",fifo+" of "+total+" — oldest first");if(fifo>1)row(storage,"Oldest lot ahead",oldestAhead);row(storage,"FIFO status",fifoBreach?"BREACH: a newer lot reached the line first":"In order");if(fifo>1){TextView note=text(null,"Not the oldest lot. Sending "+batch.getBatchNumber()+" to processing before "+oldestAhead.split(" · ")[0]+" opens the FIFO override dialog.",14,0xFF6B4D14,true);note.setPadding(dp(14),dp(12),dp(14),dp(12));note.setBackground(round(0xFFF7ECCE,18));storage.addView(note,margins(-1,-2,0,dp(10),0,0));}content.addView(storage,margins(-1,-2,0,dp(12),0,0));}
        LinearLayout actions=new LinearLayout(requireContext());Button back=button("Back to Inventory",false);back.setOnClickListener(v->close());actions.addView(back,new LinearLayout.LayoutParams(0,dp(52),1));if(canSend&&!qc){Button send=button("Send to processing",true);send.setOnClickListener(v->{if(getActivity() instanceof PlantHubActivity)((PlantHubActivity)getActivity()).sendInventoryRcn(id);else if(getActivity() instanceof InventoryDetailActivity)((InventoryDetailActivity)getActivity()).sendInventoryRcn(id);});LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(52),1);sp.leftMargin=dp(12);actions.addView(send,sp);}content.addView(actions,margins(-1,-2,0,dp(16),0,0));
    }
    private void header(){
        UserEntity.UserRole role=new SessionManager(requireContext()).getUserRole();boolean canEdit=role==UserEntity.UserRole.OWNER||role==UserEntity.UserRole.CEO||role==UserEntity.UserRole.SUPERVISOR||(role==UserEntity.UserRole.MANAGER&&com.afrinuts.farmos.utils.AccessMap.canOpenHub(5,role,businessRoles));
        if(tablet){LinearLayout heading=new LinearLayout(requireContext());heading.setOrientation(LinearLayout.VERTICAL);LinearLayout top=new LinearLayout(requireContext());top.setGravity(Gravity.CENTER_VERTICAL);TextView eyebrow=text(null,batch.getBatchNumber(),14,0xFF0A5530,true);top.addView(eyebrow,new LinearLayout.LayoutParams(0,-2,1));if(canEdit){android.widget.ImageButton edit=headerIcon(R.drawable.ic_farm_edit,"Edit RCN lot");edit.setOnClickListener(v->editRcn());top.addView(edit,new LinearLayout.LayoutParams(dp(44),dp(44)));android.widget.ImageButton more=headerIcon(R.drawable.ic_farm_more,"Lot actions");LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(44),dp(44));mp.leftMargin=dp(9);top.addView(more,mp);wireMore(more);}heading.addView(top);TextView title=text(null,"RCN details",26,0xFF1C1B1A,true);heading.addView(title);LinearLayout summary=new LinearLayout(requireContext());summary.setGravity(Gravity.CENTER_VERTICAL);TextView sub=text(null,supplier+" · Intake "+fmt(batch.getWeightKg())+" kg · "+batch.getIntakeGrade().getDisplayName(),14,0xFF706B62,false);summary.addView(sub,new LinearLayout.LayoutParams(0,-2,1));pill(summary,"IN STORE",0xFFE3F0E7,0xFF0A5530);pill(summary,"FIFO "+fifo+" OF "+total+(fifoBreach?" · BREACH":""),fifoBreach?0xFFF8E4DD:0xFFF3EAD8,fifoBreach?0xFFB3402A:0xFF80601D);heading.addView(summary);fixedHeader.addView(heading,margins(-1,-2,0,0,0,dp(18)));return;}
        LinearLayout row=(LinearLayout)android.view.LayoutInflater.from(requireContext()).inflate(R.layout.view_farm_detail_header,fixedHeader,false);LinearLayout.LayoutParams params=(LinearLayout.LayoutParams)row.getLayoutParams();params.setMargins(0,0,0,dp(18));row.setLayoutParams(params);TextView title=row.findViewById(R.id.farmDetailTitle);title.setText("RCN details");android.widget.ImageButton back=row.findViewById(R.id.farmDetailBack);back.setContentDescription("Back to Inventory");back.setOnClickListener(v->close());android.widget.ImageButton edit=row.findViewById(R.id.farmDetailEdit),more=row.findViewById(R.id.farmDetailMore);edit.setVisibility(canEdit?View.VISIBLE:View.GONE);more.setVisibility(canEdit?View.VISIBLE:View.GONE);edit.setContentDescription("Edit RCN lot");more.setContentDescription("Lot actions");edit.setOnClickListener(v->editRcn());wireMore(more);flattenButton(back);flattenButton(edit);flattenButton(more);fixedHeader.addView(row);
    }
    private android.widget.ImageButton headerIcon(int icon,String description){android.widget.ImageButton b=new android.widget.ImageButton(requireContext());b.setImageResource(icon);b.setColorFilter(0xFF1C1B1A);b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);b.setPadding(dp(12),dp(12),dp(12),dp(12));b.setBackgroundResource(R.drawable.bg_farm_action_circle);b.setContentDescription(description);flattenButton(b);return b;}
    private void flattenButton(View button){button.setElevation(0f);button.setStateListAnimator(null);}
    private void editRcn(){com.afrinuts.farmos.ui.quality.QualityBatchDialog.newEditInstance(batch.getFarmId(),batch.getId()).show(getParentFragmentManager(),"edit_rcn_quality");}
    private void wireMore(View anchor){anchor.setOnClickListener(v->{androidx.appcompat.widget.PopupMenu menu=new androidx.appcompat.widget.PopupMenu(requireContext(),anchor);menu.getMenu().add("Refresh lot details").setOnMenuItemClickListener(item->{load();return true;});menu.show();});}
    private void hero(boolean qc){LinearLayout c=card();c.setPadding(dp(20),dp(20),dp(20),dp(20));c.setBackground(round(0xFFFFFFFF,28));LinearLayout top=new LinearLayout(requireContext());top.setGravity(Gravity.CENTER_VERTICAL);TextView icon=text(null,"♧",24,0xFF0A5530,true);icon.setGravity(Gravity.CENTER);icon.setBackground(round(0xFFE3F0E7,999));top.addView(icon,new LinearLayout.LayoutParams(dp(54),dp(54)));LinearLayout identity=new LinearLayout(requireContext());identity.setOrientation(LinearLayout.VERTICAL);identity.setPadding(dp(12),0,0,0);identity.addView(text(null,batch.getBatchNumber(),21,0xFF1C1B1A,true));identity.addView(text(null,supplier,15,0xFF59544C,false));top.addView(identity,new LinearLayout.LayoutParams(0,-2,1));c.addView(top);LinearLayout pills=new LinearLayout(requireContext());pill(pills,"●  In store",0xFFE3F0E7,0xFF0A5530);if(!qc)pill(pills,"FIFO "+fifo+" of "+total+(fifoBreach?" · BREACH":""),fifoBreach?0xFFF8E4DD:0xFFFFFFFF,fifoBreach?0xFFB3402A:0xFF3D3A35);c.addView(pills,margins(-1,-2,0,dp(14),0,dp(12)));divider(c);LinearLayout facts=new LinearLayout(requireContext());if(!qc)facts.addView(fact("INTAKE WEIGHT",fmt(batch.getWeightKg())+" kg"),new LinearLayout.LayoutParams(0,-2,1));facts.addView(fact("GRADE",batch.getIntakeGrade().getDisplayName()),new LinearLayout.LayoutParams(0,-2,1));c.addView(facts);content.addView(c);}
    private void sectionHead(LinearLayout c,String a,String b){LinearLayout h=new LinearLayout(requireContext());h.addView(text(null,a,18,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));h.addView(text(null,b,14,0xFF59544C,true));c.addView(h,margins(-1,-2,0,0,0,dp(6)));}
    private void row(LinearLayout c,String a,String b){row(c,a,b,true);}
    private void row(LinearLayout c,String a,String b,boolean showDivider){LinearLayout r=new LinearLayout(requireContext());r.setGravity(Gravity.CENTER_VERTICAL);TextView l=text(null,a,14,0xFF59544C,false);r.addView(l,new LinearLayout.LayoutParams(0,-2,1));TextView v=text(null,b,14,0xFF1C1B1A,true);v.setGravity(Gravity.END);r.addView(v,margins(-2,-2,0,0,0,0));c.addView(r,margins(-1,-2,0,dp(8),0,showDivider?dp(8):0));if(showDivider){View line=new View(requireContext());line.setBackgroundColor(0xFFECE2D0);c.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}}
    private LinearLayout card(){LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(20),dp(18),dp(20),dp(18));c.setBackground(round(0xFFFFFFFF,24));return c;}
    private View stat(String l,String v,boolean primary){
        LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(14),dp(14),dp(14),dp(12));c.setMinimumHeight(dp(136));c.setBackground(round(primary?0xFF0E6B3C:0xFFFFFFFF,20));
        c.addView(text(null,l,14,primary?0xFFDCECE2:0xFF59544C,true));
        if(primary&&v.endsWith(" kg")){
            TextView amount=text(null,v.substring(0,v.length()-3),25,0xFFFFFFFF,true);amount.setPadding(0,dp(6),0,0);c.addView(amount);
            TextView unit=text(null,"kg",14,0xFFDCECE2,false);unit.setPadding(0,dp(2),0,0);c.addView(unit);
        }else{
            TextView value=text(null,v,24,primary?0xFFFFFFFF:0xFF1C1B1A,true);value.setPadding(0,dp(6),0,0);
            int suffixStart=v.indexOf(" days");if(suffixStart<0)suffixStart=v.indexOf(" day");if(suffixStart<0)suffixStart=v.indexOf(" of ");
            if(suffixStart>=0){SpannableString styled=new SpannableString(v);int start=suffixStart+(v.startsWith(" of ",suffixStart)?1:0);styled.setSpan(new RelativeSizeSpan(.68f),start,v.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);styled.setSpan(new StyleSpan(Typeface.NORMAL),start,v.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);value.setText(styled);}
            c.addView(value);
        }
        return c;
    }
    private View fact(String l,String v){LinearLayout x=new LinearLayout(requireContext());x.setOrientation(LinearLayout.VERTICAL);x.addView(text(null,l,12,0xFF59544C,true));x.addView(text(null,v,16,0xFF1C1B1A,true));return x;}
    private void divider(LinearLayout c){View v=new View(requireContext());v.setBackgroundColor(0xFFECE2D0);c.addView(v,margins(-1,dp(1),0,0,0,dp(10)));}
    private void pill(LinearLayout row,String s,int bg,int fg){TextView t=text(null,s,13,fg,true);t.setPadding(dp(12),dp(7),dp(12),dp(7));t.setBackground(round(bg,999));row.addView(t,margins(-2,-2,0,0,dp(8),0));}
    private Button button(String s,boolean green){Button b=new Button(requireContext());b.setText(s);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(null,Typeface.BOLD);b.setTextColor(green?0xFFFFFFFF:0xFF1C1B1A);b.setBackground(round(green?0xFF0E6B3C:0xFFF3EAD8,999));b.setElevation(0);b.setStateListAnimator(null);return b;}
    private void close(){if(getActivity() instanceof InventoryDetailActivity)getActivity().finish();else if(getActivity() instanceof PlantHubActivity)((PlantHubActivity)getActivity()).clearInventorySelection();}
    private String age(long t){long d=Math.max(0,(System.currentTimeMillis()-t)/86400000L);return d==0?"Today":d+" days";}private String date(long t){return new SimpleDateFormat("d MMM yyyy",Locale.getDefault()).format(t);}private String fmt(double n){return NumberFormat.getIntegerInstance(Locale.US).format(Math.round(n));}private boolean empty(String s){return s==null||s.trim().isEmpty();}
    private TextView text(ViewGroup ignored,String s,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(s==null?"—":s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);t.setPadding(0,dp(3),0,dp(3));return t;}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}private LinearLayout.LayoutParams margins(int w,int h,int l,int t,int r,int b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h);p.setMargins(l,t,r,b);return p;}private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
}
