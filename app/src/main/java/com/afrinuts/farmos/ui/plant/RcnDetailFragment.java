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
    private List<com.afrinuts.farmos.data.local.entity.WarehousePartEntity> locationParts=java.util.Collections.emptyList();
    private static final String ARG_ID="id"; private String id; private LinearLayout content,fixedHeader;
    private QualityBatchEntity batch; private String supplier="—",businessRoles=""; private int fifo=-1,total=0; private String oldestAhead=""; private boolean fifoBreach, inQueue, queueStatusKnown, freshStatusesKnown; private boolean tablet;
    private boolean loadInFlight, skipNextResumeLoad;
    private int loadGeneration;
    public static RcnDetailFragment newInstance(String id){RcnDetailFragment f=new RcnDetailFragment();Bundle b=new Bundle();b.putString(ARG_ID,id);f.setArguments(b);return f;}
    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater i,@Nullable android.view.ViewGroup p,@Nullable Bundle s){
        id=getArguments()==null?null:getArguments().getString(ARG_ID); tablet=getResources().getConfiguration().smallestScreenWidthDp>=600;
        LinearLayout root=new LinearLayout(requireContext());root.setOrientation(LinearLayout.VERTICAL);fixedHeader=new LinearLayout(requireContext());fixedHeader.setOrientation(LinearLayout.VERTICAL);int side=dp(tablet?18:20),top=dp(tablet?14:8);fixedHeader.setPadding(side,top,side,0);if(tablet)fixedHeader.setVisibility(View.GONE);root.addView(fixedHeader,new LinearLayout.LayoutParams(-1,-2));ScrollView scroll=new ScrollView(requireContext());content=new LinearLayout(requireContext());content.setOrientation(LinearLayout.VERTICAL);content.setPadding(side,dp(tablet?14:0),side,dp(tablet?26:24));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));skipNextResumeLoad=true;load();return root;
    }
    @Override public void onResume(){super.onResume();if(skipNextResumeLoad){skipNextResumeLoad=false;return;}if(content!=null)load();}
    @Override public void onDestroyView(){loadGeneration++;loadInFlight=false;content=null;fixedHeader=null;super.onDestroyView();}
    private void load(){
        if(loadInFlight||content==null)return;
        loadInFlight=true;int generation=++loadGeneration;
        String uid=new SessionManager(requireContext()).getUserUid();android.content.Context app=requireContext().getApplicationContext();
        new Thread(()->{try{
            AppDatabase db=AppDatabase.getInstance(app);UserEntity user=db.userDao().getUserByUid(uid);String loadedRoles=user==null?"":user.getBusinessRoles();
            QualityBatchEntity loadedBatch=db.qualityBatchDao().getBatchById(Long.parseLong(id));if(loadedBatch==null)throw new IllegalStateException("Lot unavailable");
            List<com.afrinuts.farmos.data.local.entity.WarehousePartEntity> loadedParts=db.warehouseDao().batchParts(loadedBatch.getFarmId(),loadedBatch.getId());
            List<QualityBatchEntity> allBatches=db.qualityBatchDao().getActiveBatchesByFarmId(loadedBatch.getFarmId());List<StageRecordEntity> allRecords=db.stageRecordDao().getAll();
            java.util.Map<String,List<StageRecordEntity>> stageMap=new java.util.HashMap<>();for(StageRecordEntity record:allRecords)stageMap.computeIfAbsent(record.getBatchId(),k->new java.util.ArrayList<>()).add(record);
            java.util.Set<Long> revenueIds=new java.util.HashSet<>(),traceIds=new java.util.HashSet<>(),exportedIds=new java.util.HashSet<>();
            List<com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity> warehouseMoves=db.warehouseDao().moves(loadedBatch.getFarmId());
            for(QualityBatchEntity candidate:allBatches){if(!db.revenueDao().getRevenuesByBatchId(candidate.getId()).isEmpty())revenueIds.add(candidate.getId());com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity trace=db.batchTraceabilityDao().getByQualityBatchId(candidate.getId());if(trace!=null){traceIds.add(candidate.getId());if(com.afrinuts.farmos.ui.plant.WarehouseLocationDisplay.dispatched(candidate.getId(),warehouseMoves))exportedIds.add(candidate.getId());}}
            String loadedSupplier="—";if(loadedBatch.getSupplierId()!=null){SupplierEntity s=db.supplierDao().getSupplierById(loadedBatch.getSupplierId());if(s!=null)loadedSupplier=s.getName()+(empty(s.getRegion())?"":" · "+s.getRegion());}
            final QualityBatchEntity targetBatch=loadedBatch;final String targetSupplier=loadedSupplier;final String targetRoles=loadedRoles;
            InventoryFragment.QueueStatuses cached=InventoryFragment.getCachedQueueStatuses();
            if(isAdded())requireActivity().runOnUiThread(()->{if(!isCurrentLoad(generation))return;batch=targetBatch;locationParts=loadedParts;supplier=targetSupplier;businessRoles=targetRoles;applyQueueStatuses(cached,allBatches,stageMap,revenueIds,traceIds,exportedIds,false);if(tablet)render();});
            InventoryFragment.loadQueueStatuses(statuses->{if(!isAdded())return;requireActivity().runOnUiThread(()->{if(!isCurrentLoad(generation))return;applyQueueStatuses(statuses,allBatches,stageMap,revenueIds,traceIds,exportedIds,statuses.isKnown());loadInFlight=false;render();});});
        }catch(Exception ignored){if(isAdded())requireActivity().runOnUiThread(()->{if(!isCurrentLoad(generation))return;batch=null;queueStatusKnown=false;freshStatusesKnown=false;inQueue=false;fifo=-1;total=0;loadInFlight=false;render();});}}).start();
    }
    private boolean isCurrentLoad(int generation){return isAdded()&&content!=null&&generation==loadGeneration;}
    private void applyQueueStatuses(InventoryFragment.QueueStatuses statuses,List<QualityBatchEntity> allBatches,java.util.Map<String,List<StageRecordEntity>> stageMap,java.util.Set<Long> revenueIds,java.util.Set<Long> traceIds,java.util.Set<Long> exportedIds,boolean fresh){
        queueStatusKnown=statuses!=null&&statuses.isKnown();freshStatusesKnown=fresh&&queueStatusKnown;fifo=-1;total=0;oldestAhead="";fifoBreach=false;inQueue=false;
        if(!queueStatusKnown)return;
        InventoryFragment.RcnQueue queue=InventoryFragment.buildRcnQueue(allBatches,stageMap,revenueIds,traceIds,exportedIds,statuses.activeOffers,statuses.received);
        fifo=queue.position(batch.getId());total=queue.lots.size();inQueue=fifo>0;fifoBreach=queue.breachedIds.contains(batch.getId());
        QualityBatchEntity ahead=queue.oldestAhead(batch.getId());if(ahead!=null)oldestAhead=com.afrinuts.farmos.utils.LotDisplay.shortId(ahead.getBatchNumber(),WarehouseProgramme.of(ahead))+" · "+age(ahead.getProcessingDate());
    }
    private void render(){
        content.removeAllViews();fixedHeader.removeAllViews();if(batch==null){TextView unavailable=text(null,"Lot unavailable",tablet?16:16,0xFF59544C,true);if(tablet)unavailable.setTextSize(18.6f);content.addView(unavailable,new LinearLayout.LayoutParams(-1,-2));return;}
        UserEntity.UserRole role=new SessionManager(requireContext()).getUserRole();boolean qc=role==UserEntity.UserRole.QC_OFFICER;boolean canSend=freshStatusesKnown && inQueue && com.afrinuts.farmos.utils.AccessMap.canSendToProcessing(role,businessRoles);
        header();if(!tablet)hero(qc);
        if(!qc){LinearLayout stats=new LinearLayout(requireContext());stats.addView(stat("Weight",fmt(batch.getWeightKg())+" kg",true),new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(0,-2,1);a.leftMargin=dp(10);stats.addView(stat("Age",age(batch.getProcessingDate()),false),a);LinearLayout.LayoutParams b=new LinearLayout.LayoutParams(0,-2,1);b.leftMargin=dp(10);stats.addView(stat("FIFO position",queueStatusKnown&&inQueue?fifo+" of "+total:"FIFO —",false),b);content.addView(stats,margins(-1,-2,0,dp(12),0,0));}
        LinearLayout quality=card();sectionHead(quality,"Intake & lab quality","Lab result");if(tablet)row(quality,"Supplier",supplier);else supplierRow(quality,supplier);row(quality,"Intake date",date(batch.getProcessingDate()));row(quality,"Lab KOR",fmt(batch.getKorGPerKg())+" g/kg");row(quality,"Moisture",fmt(batch.getMoistureContent())+"%");row(quality,"Nut count",batch.getNutCountPerKg()+" / kg");row(quality,"Defective",fmt(batch.getDefectiveRate())+"%");row(quality,"Mouldy",fmt(batch.getMouldyRate())+"%");row(quality,"Foreign matter",fmt(batch.getForeignMatter())+"%");row(quality,"Grade",BatchGradeDisplay.quality(batch),false);content.addView(quality,margins(-1,-2,0,dp(tablet?16:12),0,0));
        if(!qc){LinearLayout storage=card();sectionHead(storage,"Storage & FIFO","In store");row(storage,"Weight",fmt(batch.getWeightKg())+" kg");row(storage,"Age since intake",age(batch.getProcessingDate()));String location=WarehouseLocationDisplay.location(batch,locationParts,true);if(WarehouseLocationDisplay.confirmed(locationParts).size()>1) {
            LinearLayout locationRow=new LinearLayout(requireContext());locationRow.setOrientation(LinearLayout.VERTICAL);
            locationRow.addView(text(null,"Location",14,0xFF59544C,false));
            TextView locationValue=text(null,location,14,0xFF1C1B1A,true);
            locationRow.addView(locationValue,margins(-1,-2,0,dp(4),0,0));
            storage.addView(locationRow,margins(-1,-2,0,dp(8),0,dp(8)));
            View divider=new View(requireContext());divider.setBackgroundColor(0xFFECE2D0);
            storage.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        }else row(storage,"Location",location==null?"No location":location);if(location==null)putawayAction(storage);row(storage,"FIFO position",queueStatusKnown&&inQueue?fifo+" of "+total+" — oldest first":"FIFO —");if(queueStatusKnown&&inQueue&&fifo>1)row(storage,"Oldest lot ahead",oldestAhead);if(queueStatusKnown&&inQueue){row(storage,"FIFO status",fifoBreach?"BREACH: a newer lot reached the line first":"In order",fifo<=1);if(fifo>1){String pickedLabel=com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),WarehouseProgramme.of(batch));TextView note=text(null,"Not the oldest lot. Sending "+pickedLabel+" to processing before "+oldestAhead.split(" · ")[0]+" opens the FIFO override dialog.",13,tablet?0xFF5C430E:0xFF6B4D14,true);note.setPadding(dp(tablet?13:14),dp(tablet?11:12),dp(tablet?13:14),dp(tablet?11:12));if(tablet)note.setLineHeight(dp(21));note.setBackground(round(tablet?0xFFFFFFFF:0xFFF7ECCE,tablet?14:18));storage.addView(note,margins(-1,-2,0,dp(tablet?14:10),0,0));}}else row(storage,"FIFO status",queueStatusKnown?"Not in RCN inventory queue":"FIFO —",false);content.addView(storage,margins(-1,-2,0,dp(tablet?16:12),0,0));}
        LinearLayout actions=new LinearLayout(requireContext());String backLabel=tablet?"Batch details":"Back to Inventory";Button back=button(backLabel,false);back.setOnClickListener(v->{if(tablet)openBatchDetails();else close();});actions.addView(back,new LinearLayout.LayoutParams(0,dp(tablet?68:52),1));if(canSend&&!qc){Button send=button("Send to processing",true);send.setOnClickListener(v->{if(getActivity() instanceof PlantHubActivity)((PlantHubActivity)getActivity()).sendInventoryRcn(id);else if(getActivity() instanceof InventoryDetailActivity)((InventoryDetailActivity)getActivity()).sendInventoryRcn(id);});LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(tablet?68:52),1);sp.leftMargin=dp(tablet?16:12);actions.addView(send,sp);}else if(!freshStatusesKnown && batch.isRcn() && batch.isSaleable()
                && com.afrinuts.farmos.utils.AccessMap.canSendToProcessing(role,businessRoles)) {
            Button retry=button("Send unavailable — retry queue check",false);
            retry.setOnClickListener(v->load());
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,dp(tablet?68:52),1);
            rp.leftMargin=dp(tablet?16:12);actions.addView(retry,rp);
        }content.addView(actions,margins(-1,-2,0,dp(tablet?18:16),0,0));
    }
    private void header(){
        SessionManager sessionManager=new SessionManager(requireContext());UserEntity.UserRole role=sessionManager.getUserRole();boolean canEdit=role==UserEntity.UserRole.OWNER||role==UserEntity.UserRole.CEO||sessionManager.isNdcSupervisor()||(role==UserEntity.UserRole.MANAGER&&com.afrinuts.farmos.utils.AccessMap.canOpenHub(5,role,businessRoles));
        if(tablet){LinearLayout heading=new LinearLayout(requireContext());heading.setOrientation(LinearLayout.VERTICAL);LinearLayout top=new LinearLayout(requireContext());top.setGravity(Gravity.CENTER_VERTICAL);TextView eyebrow=text(null,com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber()),14,0xFF0A5530,true);eyebrow.setLetterSpacing(.06f);top.addView(eyebrow,new LinearLayout.LayoutParams(0,-2,1));if(canEdit){android.widget.ImageButton edit=headerIcon(R.drawable.ic_farm_edit,"Edit RCN lot");edit.setOnClickListener(v->editRcn());top.addView(edit,new LinearLayout.LayoutParams(dp(44),dp(44)));android.widget.ImageButton more=headerIcon(R.drawable.ic_farm_more,"Lot actions");more.setPadding(dp(11),dp(11),dp(11),dp(11));LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(44),dp(44));mp.leftMargin=dp(9);top.addView(more,mp);wireMore(more);}heading.addView(top);TextView title=text(null,"RCN details",26,0xFF1C1B1A,true);heading.addView(title,margins(-1,-2,0,dp(4),0,0));if(!com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber()).equals(batch.getBatchNumber())){TextView fullId=text(null,batch.getBatchNumber(),11,0xFF706B62,false);fullId.setSingleLine(true);fullId.setEllipsize(android.text.TextUtils.TruncateAt.END);heading.addView(fullId,margins(-1,-2,0,dp(2),0,0));}LinearLayout summary=new LinearLayout(requireContext());summary.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams sm=margins(-1,-2,0,dp(8),0,0);TextView sub=text(null,supplier+" · Intake "+fmt(batch.getWeightKg())+" kg · "+BatchGradeDisplay.intake(batch),14,0xFF706B62,false);sub.setSingleLine(true);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);summary.addView(sub,new LinearLayout.LayoutParams(0,-2,1));pill(summary,"IN STORE",0xFFE3F0E7,0xFF0A5530,false);pill(summary,queueStatusKnown&&inQueue?"FIFO "+fifo+" OF "+total+(fifoBreach?" · BREACH":""):"FIFO —",fifoBreach?0xFFF8E4DD:0xFFF3EAD8,fifoBreach?0xFFB3402A:0xFF80601D,true);heading.addView(summary,sm);content.addView(heading,margins(-1,-2,0,0,0,dp(18)));return;}
        LinearLayout row=(LinearLayout)android.view.LayoutInflater.from(requireContext()).inflate(R.layout.view_farm_detail_header,fixedHeader,false);LinearLayout.LayoutParams params=(LinearLayout.LayoutParams)row.getLayoutParams();params.setMargins(0,0,0,dp(18));row.setLayoutParams(params);TextView title=row.findViewById(R.id.farmDetailTitle);title.setText("RCN details");android.widget.ImageButton back=row.findViewById(R.id.farmDetailBack);back.setContentDescription("Back to Inventory");back.setOnClickListener(v->close());android.widget.ImageButton edit=row.findViewById(R.id.farmDetailEdit),more=row.findViewById(R.id.farmDetailMore);edit.setVisibility(canEdit?View.VISIBLE:View.GONE);more.setVisibility(canEdit?View.VISIBLE:View.GONE);edit.setContentDescription("Edit RCN lot");more.setContentDescription("Lot actions");edit.setOnClickListener(v->editRcn());wireMore(more);flattenButton(back);flattenButton(edit);flattenButton(more);fixedHeader.addView(row);
    }
    private android.widget.ImageButton headerIcon(int icon,String description){android.widget.ImageButton b=new android.widget.ImageButton(requireContext());b.setImageResource(icon);b.setColorFilter(0xFF1C1B1A);b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);b.setPadding(dp(12),dp(12),dp(12),dp(12));b.setBackgroundResource(R.drawable.bg_farm_action_circle);b.setContentDescription(description);flattenButton(b);return b;}
    private void putawayAction(LinearLayout card){SessionManager sm=new SessionManager(requireContext());UserEntity.UserRole r=sm.getUserRole();if(!(r==UserEntity.UserRole.FORKLIFT_OPERATOR||r==UserEntity.UserRole.OPERATOR||sm.isNdcSupervisor()||r==UserEntity.UserRole.MANAGER||r==UserEntity.UserRole.CEO||r==UserEntity.UserRole.OWNER))return;Button b=button("Putaway",false);b.setOnClickListener(v->{if(getActivity() instanceof PlantHubActivity)((PlantHubActivity)getActivity()).onPutawayBatchSelected(String.valueOf(batch.getId()));else android.widget.Toast.makeText(requireContext(),"Open Plant → Warehouse to put away this lot.",android.widget.Toast.LENGTH_SHORT).show();});card.addView(b,margins(-1,dp(44),0,dp(4),0,dp(8)));}
    private void flattenButton(View button){button.setElevation(0f);button.setStateListAnimator(null);}
    private void editRcn(){com.afrinuts.farmos.ui.quality.QualityBatchDialog.newEditInstance(batch.getFarmId(),batch.getId()).show(getParentFragmentManager(),"edit_rcn_quality");}
    private void wireMore(View anchor){anchor.setOnClickListener(v->{androidx.appcompat.widget.PopupMenu menu=new androidx.appcompat.widget.PopupMenu(requireContext(),anchor);menu.getMenu().add("Refresh lot details").setOnMenuItemClickListener(item->{load();return true;});menu.show();});}
    private void hero(boolean qc){LinearLayout c=card();c.setPadding(dp(20),dp(20),dp(20),dp(20));c.setBackground(round(0xFFFFFFFF,28));LinearLayout top=new LinearLayout(requireContext());top.setGravity(Gravity.CENTER_VERTICAL);TextView icon=text(null,"♧",24,0xFF0A5530,true);icon.setGravity(Gravity.CENTER);icon.setBackground(round(0xFFE3F0E7,999));top.addView(icon,new LinearLayout.LayoutParams(dp(54),dp(54)));LinearLayout identity=new LinearLayout(requireContext());identity.setOrientation(LinearLayout.VERTICAL);identity.setPadding(dp(12),0,0,0);identity.addView(text(null,com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),WarehouseProgramme.of(batch)),21,0xFF1C1B1A,true));identity.addView(text(null,batch.getBatchNumber(),11,0xFF706B62,false));identity.addView(text(null,supplier,15,0xFF59544C,false));top.addView(identity,new LinearLayout.LayoutParams(0,-2,1));c.addView(top);LinearLayout pills=new LinearLayout(requireContext());pill(pills,"●  In store",0xFFE3F0E7,0xFF0A5530,false);if(!qc)pill(pills,queueStatusKnown&&inQueue?"FIFO "+fifo+" of "+total+(fifoBreach?" · BREACH":""):"FIFO —",fifoBreach?0xFFF8E4DD:0xFFFFFFFF,fifoBreach?0xFFB3402A:0xFF3D3A35,true);c.addView(pills,margins(-1,-2,0,dp(14),0,dp(12)));divider(c);LinearLayout facts=new LinearLayout(requireContext());if(!qc)facts.addView(fact("INTAKE WEIGHT",fmt(batch.getWeightKg())+" kg"),new LinearLayout.LayoutParams(0,-2,1));facts.addView(fact("GRADE",BatchGradeDisplay.intake(batch)),new LinearLayout.LayoutParams(0,-2,1));c.addView(facts);content.addView(c);}
    private void sectionHead(LinearLayout c,String a,String b){LinearLayout h=new LinearLayout(requireContext());h.addView(text(null,a,18,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));h.addView(text(null,b,14,0xFF59544C,true));c.addView(h,margins(-1,-2,0,0,0,dp(tablet?12:6)));}
    private void row(LinearLayout c,String a,String b){row(c,a,b,true);}
    private void supplierRow(LinearLayout c,String value){LinearLayout r=new LinearLayout(requireContext());r.setGravity(Gravity.CENTER_VERTICAL);TextView label=text(null,"Supplier",14,0xFF59544C,false);r.addView(label,new LinearLayout.LayoutParams(-2,-2));TextView v=text(null,value,14,0xFF1C1B1A,true);v.setSingleLine(true);v.setEllipsize(android.text.TextUtils.TruncateAt.END);v.setGravity(Gravity.END);LinearLayout.LayoutParams valueParams=new LinearLayout.LayoutParams(0,-2,1);valueParams.leftMargin=dp(12);r.addView(v,valueParams);c.addView(r,margins(-1,-2,0,dp(8),0,dp(8)));View line=new View(requireContext());line.setBackgroundColor(0xFFECE2D0);c.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}
    private void row(LinearLayout c,String a,String b,boolean showDivider){LinearLayout r=new LinearLayout(requireContext());r.setGravity(Gravity.CENTER_VERTICAL);if(tablet)r.setPadding(dp(2),dp(13),dp(2),dp(13));TextView l=text(null,a,14,0xFF59544C,false);r.addView(l,new LinearLayout.LayoutParams(0,-2,1));TextView v=text(null,b,14,0xFF1C1B1A,true);v.setGravity(Gravity.END);LinearLayout.LayoutParams vp=margins(-2,-2,tablet?dp(14):0,0,0,0);r.addView(v,vp);c.addView(r,margins(-1,-2,tablet?0:0,dp(tablet?0:8),0,showDivider?(tablet?0:dp(8)):0));if(showDivider){View line=new View(requireContext());line.setBackgroundColor(0xFFECE2D0);c.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}}
    private LinearLayout card(){LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(20),dp(tablet?20:18),dp(20),dp(tablet?20:18));c.setBackground(round(tablet?0xFFF6F1E7:0xFFFFFFFF,24));return c;}
    private View stat(String l,String v,boolean primary){
        if(tablet) return tabletStat(l,v,primary);
        LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(14),dp(14),dp(14),dp(14));c.setBackground(round(primary?0xFF0E6B3C:0xFFFFFFFF,24));
        c.addView(text(null,l,14,primary?0xFFDCECE2:0xFF59544C,true));
        if(primary&&v.endsWith(" kg")){
            SpannableString styled=new SpannableString(v);int start=v.length()-2;styled.setSpan(new RelativeSizeSpan(.68f),start,v.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);styled.setSpan(new StyleSpan(Typeface.NORMAL),start,v.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);TextView amount=text(null,"",24,0xFFFFFFFF,true);amount.setText(styled);amount.setSingleLine(true);amount.setEllipsize(android.text.TextUtils.TruncateAt.END);amount.setPadding(0,dp(8),0,0);c.addView(amount);
        }else{
            TextView value=text(null,v,24,primary?0xFFFFFFFF:0xFF1C1B1A,true);value.setPadding(0,dp(6),0,0);
            int suffixStart=v.indexOf(" days");if(suffixStart<0)suffixStart=v.indexOf(" day");if(suffixStart<0)suffixStart=v.indexOf(" of ");
            if(suffixStart>=0){SpannableString styled=new SpannableString(v);int start=suffixStart+(v.startsWith(" of ",suffixStart)?1:0);styled.setSpan(new RelativeSizeSpan(.68f),start,v.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);styled.setSpan(new StyleSpan(Typeface.NORMAL),start,v.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);value.setText(styled);}
            c.addView(value);
        }
        return c;
    }
    private View tabletStat(String label,String value,boolean primary){
        LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(18),dp(18),dp(14),dp(16));c.setBackground(round(primary?0xFF0E6B3C:0xFFF6F1E7,22));
        c.addView(text(null,label,14,primary?0xFFD4E7DB:0xFF706B62,true));
        SpannableString styled=new SpannableString(value);int suffix=value.indexOf(" kg");if(suffix<0)suffix=value.indexOf(" days");if(suffix<0)suffix=value.indexOf(" day");if(suffix<0)suffix=value.indexOf(" of ");
        if(suffix>=0){int start=value.startsWith(" of ",suffix)?suffix+1:suffix;styled.setSpan(new RelativeSizeSpan(value.startsWith(" of ",suffix)?.72f:.68f),start,value.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);styled.setSpan(new StyleSpan(Typeface.NORMAL),start,value.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
        TextView amount=text(null,styled.toString(),24,primary?0xFFFFFFFF:0xFF1C1B1A,true);if(suffix>=0){styled.setSpan(new RelativeSizeSpan(value.startsWith(" of ",suffix)?.72f:.68f),value.startsWith(" of ",suffix)?suffix+1:suffix,value.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);styled.setSpan(new StyleSpan(Typeface.NORMAL),value.startsWith(" of ",suffix)?suffix+1:suffix,value.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);amount.setText(styled);}amount.setPadding(0,dp(10),0,0);c.addView(amount);return c;
    }
    private View fact(String l,String v){LinearLayout x=new LinearLayout(requireContext());x.setOrientation(LinearLayout.VERTICAL);x.addView(text(null,l,12,0xFF59544C,true));x.addView(text(null,v,16,0xFF1C1B1A,true));return x;}
    private void divider(LinearLayout c){View v=new View(requireContext());v.setBackgroundColor(0xFFECE2D0);c.addView(v,margins(-1,dp(1),0,0,0,dp(10)));}
    private void pill(LinearLayout row,String s,int bg,int fg,boolean separated){TextView t=text(null,s,13,fg,true);t.setPadding(dp(12),dp(tablet?8:7),dp(12),dp(tablet?8:7));t.setBackground(round(bg,999));row.addView(t,margins(-2,-2,tablet&&separated?dp(8):0,0,tablet?0:dp(8),0));}
    private Button button(String s,boolean green){if(tablet){com.google.android.material.button.MaterialButton b=new com.google.android.material.button.MaterialButton(requireContext());b.setText(s);b.setAllCaps(false);b.setTextSize(20);b.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));b.setTextColor(green?0xFFFFFFFF:0xFF1C1B1A);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(green?0xFF0E6B3C:0xFFF3EAD8));b.setCornerRadius(dp(999));b.setInsetTop(0);b.setInsetBottom(0);b.setPadding(0,0,0,0);b.setStrokeWidth(0);b.setRippleColor(android.content.res.ColorStateList.valueOf(0x220E6B3C));b.setElevation(0);b.setStateListAnimator(null);return b;}Button b=new Button(requireContext());b.setText(s);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(null,Typeface.BOLD);b.setTextColor(green?0xFFFFFFFF:0xFF1C1B1A);b.setBackground(round(green?0xFF0E6B3C:0xFFF3EAD8,999));b.setElevation(0);b.setStateListAnimator(null);return b;}
    private void close(){if(getActivity() instanceof InventoryDetailActivity)getActivity().finish();else if(getActivity() instanceof PlantHubActivity)((PlantHubActivity)getActivity()).clearInventorySelection();}
    private void openBatchDetails(){if(batch==null||getActivity()==null)return;android.content.Intent intent=new android.content.Intent(requireContext(),com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.class);intent.putExtra(com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.EXTRA_OPEN_BATCH_ID,batch.getId());startActivity(intent);}
    private String age(long t){long d=Math.max(0,(System.currentTimeMillis()-t)/86400000L);return d==0?"Today":d+(tablet&&d==1?" day":" days");}private String date(long t){return new SimpleDateFormat("d MMM yyyy",Locale.getDefault()).format(t);}private String fmt(double n){return NumberFormat.getIntegerInstance(Locale.US).format(Math.round(n));}private boolean empty(String s){return s==null||s.trim().isEmpty();}
    private TextView text(ViewGroup ignored,String s,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(s==null?"—":s);t.setTextSize(tablet?size*1.16f:size);t.setTextColor(color);if(tablet){t.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(requireContext(),bold?R.font.manrope_bold:R.font.manrope_regular));t.setIncludeFontPadding(false);}else{if(bold)t.setTypeface(null,Typeface.BOLD);t.setPadding(0,dp(3),0,dp(3));}return t;}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}private LinearLayout.LayoutParams margins(int w,int h,int l,int t,int r,int b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h);p.setMargins(l,t,r,b);return p;}private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
}
