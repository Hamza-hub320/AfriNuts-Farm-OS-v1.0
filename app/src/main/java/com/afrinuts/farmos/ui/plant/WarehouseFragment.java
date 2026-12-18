package com.afrinuts.farmos.ui.plant;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.FirebaseFirestore;
import java.util.*;

/** Directed warehouse putaway, picking and audited movement. */
public class WarehouseFragment extends Fragment {
    private static final String[] ZONES={"RCN","STAGING","FINISHED","HELD","DISPATCH"};
    private static final String[] ZONE_LABELS={"RCN store","Processing staging","Finished kernels","Held / quarantine","Dispatch"};
    private AppDatabase db; private SessionManager session; private long farmId=1; private LinearLayout mapColumn,detailColumn,detailHeaderHost; private ScrollView mapScroll,detailScroll; private WarehouseLocationEntity selected; private String proposedLocationCode,pickedLocationCode;
    private final List<WarehouseLocationEntity> locations=new ArrayList<>(); private final List<WarehouseMoveEntity> movementHistory=new ArrayList<>(); private final Map<Long,StageRecordEntity> latest=new HashMap<>(),gradeStages=new HashMap<>(); private final Map<Long,QualityBatchEntity> batches=new HashMap<>(); private final Map<Long,BatchTraceabilityEntity> traceabilityByBatch=new HashMap<>(); private final Map<String,com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch> saleOffersByBatch=new HashMap<>(); private final com.afrinuts.farmos.data.remote.PortalApiClient portalApiClient=new com.afrinuts.farmos.data.remote.PortalApiClient(); private boolean saleOffersRequested; private Map<String,Set<String>> approvedAssignments=new HashMap<>();
    private boolean tablet;
    private String overviewBusinessRoles;
    private List<WarehouseProcessingPickEntity> processingPicks=Collections.emptyList();
    private final Map<Long,List<WarehousePartEntity>> partsByBatch=new HashMap<>();
    private final Map<String,WarehousePartEntity> partsByCode=new HashMap<>();
    private com.google.firebase.firestore.ListenerRegistration partListener;
    private static final String REJECT_BLOCK_REASON="REJECT — not Ready stock. Farmer re-delivery or conditioning + re-grade first.";
    private static final String REJECT_STATE="REJECT — not Ready stock";
    private static boolean validRegrade(QualityBatchEntity b){
        return b!=null&&(b.getRegradeGrade()==QualityBatchEntity.QualityGrade.PREMIUM||b.getRegradeGrade()==QualityBatchEntity.QualityGrade.STANDARD);
    }
    static boolean isRejectRcn(QualityBatchEntity b){
        return b!=null&&b.isRcn()&&b.getQualityGrade()==QualityBatchEntity.QualityGrade.REJECT&&!validRegrade(b);
    }
    private boolean rejectInReady(WarehouseLocationEntity l,QualityBatchEntity b){
        return l!=null&&isRejectRcn(b)&&Arrays.asList("RCN","STAGING","FINISHED","DISPATCH").contains(l.getZone());
    }
    private boolean canClearReject(){
        UserEntity.UserRole role=session.getUserRole();
        return (role==UserEntity.UserRole.OWNER||role==UserEntity.UserRole.CEO||role==UserEntity.UserRole.MANAGER)
                &&AccessMap.canUseFab("WAREHOUSE_CONFIRM",role,businessRoles());
    }
    private boolean phoneDetailVisible, restoringMap;
    private int mapScrollY, renderGeneration;
    private com.google.firebase.firestore.ListenerRegistration locationListener,moveListener;
    private String pendingPutawayId;
    private final Runnable notificationRefresh=()->{if(isAdded() && mapColumn!=null)render();};
    private final Map<Long,Integer> recordedBags=new HashMap<>();
    private void recordBags(StageRecordEntity stage,long batchId){
        if(stage.getStage()!=1)return;
        try{
            int count=com.google.gson.JsonParser.parseString(stage.getStageDataJson()).getAsJsonObject().get("Bag count").getAsInt();
            if(count>0)recordedBags.put(batchId,count);
        }catch(Exception ignored){}
    }
    private int recordedUnits(QualityBatchEntity b){
        Integer local=recordedBags.get(b.getId());if(local!=null)return local;
        // A directed event can carry the physical count from the remote batch record.
        Map<Integer,Integer> counts=new HashMap<>();Map<Integer,Double> weights=new HashMap<>();int total=0;
        for(com.google.firebase.firestore.DocumentSnapshot e:com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents()){
            if(!"PUTAWAY".equals(e.getString("type"))||!String.valueOf(b.getId()).equals(String.valueOf(e.get("batchId")))
                    ||!Boolean.FALSE.equals(e.getBoolean("estimatedUnits"))||!"bags".equals(e.getString("unit")))continue;
            Long index=e.getLong("partIndex"),parts=e.getLong("totalParts"),units=e.getLong("units");
            Object kg=e.get("kg");
            if(index==null||parts==null||units==null||units<=0||!(kg instanceof Number))continue;
            total=parts.intValue();counts.put(index.intValue(),units.intValue());weights.put(index.intValue(),((Number)kg).doubleValue());
        }
        if(total<=0||counts.size()!=total)return 0;
        int count=0;double kg=0;
        for(int i=1;i<=total;i++){if(!counts.containsKey(i))return 0;count+=counts.get(i);kg+=weights.get(i);}
        return Math.abs(kg-batchWeight(b))<0.01?count:0;
    }
    private int plannedUnits(QualityBatchEntity b){
        if(isPacked(b)&&latest.get(b.getId())!=null)return WarehouseConsolidation.cartons(latest.get(b.getId()));
        int count=recordedUnits(b);
        return count>0?count:(int)Math.max(1,Math.round(batchWeight(b)/WarehouseSplitPlanner.STANDARD_JUTE_BAG_KG));
    }
    private static boolean matchesTaskType(WarehouseTask row,com.google.firebase.firestore.DocumentSnapshot e){
        if(!String.valueOf(row.batch.getId()).equals(String.valueOf(e.get("batchId"))))return false;
        String type=e.getString("type");
        if("PUTAWAY".equals(type) != "PUTAWAY".equals(row.kind))return false;
        if("DISPATCH".equals(type) && !row.detail.toLowerCase(Locale.ROOT).contains("dispatch"))return false;
        if("EXIT".equals(type) && !row.detail.toLowerCase(Locale.ROOT).contains("disposal"))return false;
        if("PICK".equals(type) && !row.detail.toLowerCase(Locale.ROOT).contains("staging")
                && !row.title.contains("Processing"))return false;
        return true;
    }
    private static boolean matchesEvent(WarehouseTask row,com.google.firebase.firestore.DocumentSnapshot e){
        if(!matchesTaskType(row,e))return false;
        Long part=e.getLong("partIndex");
        return row.partIndex==(part==null?1:part.intValue());
    }
    private boolean notified(WarehouseTask row){
        for(com.google.firebase.firestore.DocumentSnapshot e:
                com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents())
            if(matchesEvent(row,e))return true;
        return false;
    }
    private String pendingMapZone;
    public void openWarehouseMap(String zone) {
        pendingMapZone=zone==null||zone.isEmpty()?"RCN":zone;
        highlightedBatch=null;scrollToHighlighted=false;
        if(isAdded() && mapColumn!=null)render();
    }
    private String highlightedBatch, highlightedType, highlightedPart;
    private boolean scrollToHighlighted;
    private View pendingHighlightView;
    public void highlightTask(String batch,String type,String part) {
        selected=null;pendingMapZone=null;highlightedBatch=batch;highlightedType=type;highlightedPart=part;scrollToHighlighted=true;
        if(isAdded() && mapColumn!=null)render();
    }
    private boolean matchesNotification(WarehouseTask row) {
        if(highlightedBatch==null || !highlightedBatch.equals(String.valueOf(row.batch.getId())))return false;
        String kind="PUTAWAY".equals(highlightedType)?"PUTAWAY":"PICK";
        if(!kind.equals(row.kind))return false;
        if("DISPATCH".equals(highlightedType) && !row.detail.contains("dispatch"))return false;
        if("EXIT".equals(highlightedType) && !row.detail.contains("disposal"))return false;
        if("PICK".equals(highlightedType) && !row.detail.contains("staging") && !row.title.contains("Processing"))return false;
        if(highlightedPart==null)return true;
        try{return row.partIndex==Integer.parseInt(highlightedPart);}catch(NumberFormatException ignored){return false;}
    }
    public void openSetup(){showSetup();}
    public void openPutawayForBatch(String batchId){pendingPutawayId=batchId;if(!locations.isEmpty())openPendingPutaway();}
    public static WarehouseFragment newInstance(long farmId){WarehouseFragment f=new WarehouseFragment();Bundle b=new Bundle();b.putLong("farm_id",farmId);f.setArguments(b);return f;}

    /** Physical RCN pick confirmation used by the existing Send to Processing FIFO flow. */
    public static void confirmProcessingPick(Activity host,QualityBatchEntity batch,Runnable onConfirmed){
        confirmProcessingPick(host,batch,null,onConfirmed);
    }
    public static void confirmProcessingPick(Activity host,QualityBatchEntity batch,String pickReason,Runnable onConfirmed){
        if(batch.isRcn()&&!batch.isInspected()){Toast.makeText(host,"Awaiting intake QC",Toast.LENGTH_LONG).show();return;}
        if(isRejectRcn(batch)){Toast.makeText(host,REJECT_BLOCK_REASON,Toast.LENGTH_LONG).show();return;}
        SessionManager session=new SessionManager(host);
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole())){Toast.makeText(host,"Your role cannot confirm warehouse picks.",Toast.LENGTH_SHORT).show();return;}
        AppDatabase db=AppDatabase.getInstance(host.getApplicationContext());
        new Thread(()->{
            List<WarehousePartEntity> parts=db.warehouseDao().batchParts(batch.getFarmId(),batch.getId());
            if(!parts.isEmpty()){
                for(WarehousePartEntity part:parts)if(!part.confirmed){host.runOnUiThread(()->Toast.makeText(host,"Confirm all putaway parts first.",Toast.LENGTH_LONG).show());return;}
                List<WarehouseLocationEntity> all=db.warehouseDao().locations(batch.getFarmId());
                Set<String> reserved=new HashSet<>();Map<String,WarehouseLocationEntity> bins=new HashMap<>();
                for(WarehouseLocationEntity bin:all)bins.put(bin.getCode(),bin);
                for(WarehousePartEntity part:db.warehouseDao().parts(batch.getFarmId()))reserved.add(part.code);
                for(WarehousePartEntity part:parts){WarehouseLocationEntity bin=bins.get(part.code);
                    if(bin==null||!"RCN".equals(bin.getZone())||!Objects.equals(bin.getCurrentBatchId(),batch.getId())){
                        host.runOnUiThread(()->Toast.makeText(host,"Source location changed.",Toast.LENGTH_LONG).show());return;}}
                String programme=WarehouseProgramme.of(batch);
                List<WarehouseLocationEntity> dest=WarehousePartMoves.destinations(parts,all,"STAGING",programme,reserved);
                String shift=currentShift(db,batch),who=session.getUserName();
                host.runOnUiThread(()->{
                    if(dest.isEmpty()){Toast.makeText(host,"Set up eligible staging bins for the whole batch.",Toast.LENGTH_LONG).show();return;}
                    Runnable confirm=()->WarehouseSupervisorOverride.authorize(host,session,
                        pickReason==null?"FIFO directed pick — processing":pickReason,reason->new Thread(()->{
                            boolean ok=commitParts(db,batch,parts,dest,"STAGING",who,shift,reason,false,session);
                            host.runOnUiThread(()->{if(ok)onConfirmed.run();else Toast.makeText(host,"Bins changed. Refresh and retry.",Toast.LENGTH_LONG).show();});
                        }).start());
                    if(parts.size()>1){
                        StringJoiner codes=new StringJoiner(" + ");for(WarehouseLocationEntity bin:dest)codes.add(bin.getCode());
                        new WarehouseMultiBinSheets(host).pick(who+" · "+shift,"LOT-"+batch.getBatchNumber()+" · "+programme+" · "+parts.stream().mapToInt(p->p.bags).sum()+" bags · "+batch.getWeightKg()+" kg",
                                pickReason==null?"FIFO head":"Recovery to staging",false,parts,bins,"Processing staging — "+codes,confirm);
                    }else{
                        LinearLayout form=new LinearLayout(host);form.setOrientation(1);
                        TextView info=new TextView(host);info.setText("Pick from "+parts.get(0).code+"\nDeliver to "+dest.get(0).getCode());info.setTextSize(16);info.setPadding(20,20,20,20);form.addView(info);
                        WarehouseSheet.show(host,"Directed picking",who+" · "+shift,form,"Cancel","Confirm pick",d->{confirm.run();return true;});
                    }
                });return;
            }
            if(batch.getLocationCode()==null||batch.getLocationCode().trim().isEmpty()){host.runOnUiThread(()->Toast.makeText(host,"No warehouse location — confirm putaway first",Toast.LENGTH_LONG).show());return;}
            WarehouseLocationEntity source=db.warehouseDao().location(batch.getLocationCode());
            String activeShift=currentShift(db,batch);
            List<WarehouseLocationEntity> all=db.warehouseDao().locations(batch.getFarmId());
            String programme=WarehouseProgramme.of(batch);
            List<WarehouseLocationEntity> targets=new ArrayList<>();
            for(WarehouseLocationEntity l:all){
                if(!"STAGING".equals(l.getZone())||l.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(l.getStatus()))continue;
                if(l.getCapacityKg()<batch.getWeightKg())continue;
                if(!WarehouseProgramme.fits(l,programme,all))continue;
                boolean heldBay=false;for(WarehouseLocationEntity other:all)if(Objects.equals(other.getBay(),l.getBay())&&"HELD".equals(other.getZone())&&other.getCurrentBatchId()!=null){heldBay=true;break;}
                if(!heldBay)targets.add(l);
            }
            targets.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
            if(host.isFinishing())return;
            host.runOnUiThread(()->{
                if(source==null){Toast.makeText(host,"The lot’s warehouse location could not be found. Refresh Warehouse and try again.",Toast.LENGTH_LONG).show();return;}
                if(!"RCN".equals(source.getZone())){Toast.makeText(host,"This lot is not in an RCN store location.",Toast.LENGTH_LONG).show();return;}
                if(targets.isEmpty()){Toast.makeText(host,"Set up an eligible Processing staging bin before picking.",Toast.LENGTH_LONG).show();return;}
                WarehouseLocationEntity target=targets.get(0);Context c=host;LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
                TextView batchView=new TextView(c);batchView.setText("LOT-"+(batch.getBatchNumber()==null?batch.getId():batch.getBatchNumber().replaceFirst("^LOT-",""))+" · "+programme+" · "+(batch.getQualityGrade()==null?"—":batch.getQualityGrade().getDisplayName())+" · "+String.format(Locale.US,"%,.0f",batch.getWeightKg())+" kg");batchView.setTextSize(16);batchView.setPadding(20,18,20,18);batchView.setBackgroundColor(0xFFF6F1E7);form.addView(batchView);
                TextView sourceView=new TextView(c);sourceView.setText("PICK FROM BIN\n"+source.getCode()+"\nRCN store · FIFO head — oldest lot in store");sourceView.setTextSize(16);sourceView.setPadding(24,20,24,20);sourceView.setBackgroundColor(0xFFE2F0E7);form.addView(sourceView,new LinearLayout.LayoutParams(-1,-2));
                TextView deliver=new TextView(c);deliver.setText("Deliver to\nLine intake — Stage 1 of 9, Intake / storage · "+target.getCode());deliver.setTextSize(16);deliver.setPadding(20,18,20,18);deliver.setBackgroundColor(0xFFF6F1E7);form.addView(deliver);
                WarehouseSheet.show(host,"Directed picking",session.getUserName()+" · "+activeShift,form,"Cancel","Confirm pick",dialog->{
                    WarehouseSupervisorOverride.authorize(host,session,pickReason==null?"FIFO directed pick — processing":pickReason,reason->{
                    if(!WarehouseSupervisorOverride.valid(session,reason))return;
                    long now=System.currentTimeMillis();new Thread(()->{
                    boolean moved;try{moved=db.warehouseDao().relocate(source.getCode(),target.getCode(),batch.getId(),now);}catch(Exception e){moved=false;}
                    if(!moved){host.runOnUiThread(()->Toast.makeText(host,"The source or destination changed. Refresh and retry.",Toast.LENGTH_LONG).show());return;}
                    batch.setLocationCode(target.getCode());batch.setUpdatedAt(now);batch.setSynced(false);db.qualityBatchDao().update(batch);syncBatchLocation(batch);
                    WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),batch.getFarmId(),batch.getId(),source.getCode(),target.getCode(),reason,session.getUserName(),activeShift,now,false);db.warehouseDao().addMove(move);
                    syncWarehouseLocation(batch.getFarmId(),db,db.warehouseDao().location(target.getCode()));syncWarehouseLocation(batch.getFarmId(),db,db.warehouseDao().location(source.getCode()));syncWarehouseMove(batch.getFarmId(),move);host.runOnUiThread(onConfirmed);
                }).start();});return true;});
            });
        }).start();
    }
    private static void syncWarehouseLocation(long farmId,AppDatabase db,WarehouseLocationEntity l){try{Map<String,Object> m=new HashMap<>();m.put("code",l.getCode());m.put("zone",l.getZone());m.put("bay",l.getBay());m.put("rack",l.getRack());m.put("level",l.getLevel());m.put("capacityKg",l.getCapacityKg());m.put("programmeRestriction",l.getProgrammeRestriction());m.put("status",l.getStatus());m.put("currentBatchId",l.getCurrentBatchId());m.put("updatedAt",l.getUpdatedAt());FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId)).collection("warehouse_locations").document(l.getCode()).set(m).addOnSuccessListener(v->new Thread(()->db.warehouseDao().markLocationSynced(l.getCode())).start());}catch(Exception ignored){}}
    private static void syncWarehouseMove(long farmId,WarehouseMoveEntity x){try{Map<String,Object> m=new HashMap<>();m.put("batchId",x.getBatchId());m.put("fromCode",x.getFromCode());m.put("toCode",x.getToCode());m.put("reason",x.getReason());m.put("movedBy",x.getMovedBy());m.put("shift",x.getShift());m.put("movedAt",x.getMovedAt());FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId)).collection("location_moves").document(x.getId()).set(m);}catch(Exception ignored){}}
    private static void syncBatchLocation(QualityBatchEntity batch){try{String collection=batch.isKernel()?"kernel_quality_batches":"rcn_quality_batches";FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(batch.getFarmId())).collection(collection).document(String.valueOf(batch.getId())).update("locationCode",batch.getLocationCode());}catch(Exception ignored){}}

    private final android.os.Handler saleRefreshHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable saleRefresh=new Runnable(){@Override public void run(){
        if(!isAdded())return;
        if(saleOffersRequested){saleOffersRequested=false;loadSaleOffers();}
        saleRefreshHandler.postDelayed(this,60000);
    }};
    @Override public void onStart(){super.onStart();com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.observeTasks(notificationRefresh);listenRemote();saleOffersRequested=false;
        if(AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))loadSaleOffers();
        saleRefreshHandler.postDelayed(saleRefresh,60000);}
    @Override public void onStop(){com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.stopObservingTasks(notificationRefresh);super.onStop();saleRefreshHandler.removeCallbacks(saleRefresh);if(locationListener!=null){locationListener.remove();locationListener=null;}if(moveListener!=null){moveListener.remove();moveListener=null;}if(partListener!=null){partListener.remove();partListener=null;}}
    private void listenRemote(){if(!isAdded())return;try{FirebaseFirestore fs=FirebaseFirestore.getInstance();
        partListener=fs.collection("farms").document(String.valueOf(farmId)).collection("warehouse_parts").addSnapshotListener((snap,error)->{
            if(error!=null||snap==null||snap.getMetadata().isFromCache())return;
            new Thread(()->{for(com.google.firebase.firestore.DocumentChange change:snap.getDocumentChanges()){
                try{if(change.getType()==com.google.firebase.firestore.DocumentChange.Type.REMOVED){db.warehouseDao().deletePart(change.getDocument().getId());continue;}
                    WarehousePartEntity part=new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(change.getDocument().getData()),WarehousePartEntity.class);
                    if(part!=null&&part.code!=null&&part.id!=null)db.warehouseDao().putPart(part);
                }catch(Exception ignored){}
            }if(isAdded())requireActivity().runOnUiThread(this::load);}).start();
        });String f=String.valueOf(farmId);locationListener=fs.collection("farms").document(f).collection("warehouse_locations").addSnapshotListener((snap,error)->{if(error!=null||snap==null)return;if(snap.isEmpty())return;new Thread(()->{for(com.google.firebase.firestore.DocumentChange ch:snap.getDocumentChanges()){com.google.firebase.firestore.DocumentSnapshot d=ch.getDocument();String code=d.getId();if(ch.getType()==com.google.firebase.firestore.DocumentChange.Type.REMOVED){db.warehouseDao().deleteEmptyLocation(code);continue;}Map<String,Object> m=d.getData();if(m==null)continue;try{long updated=m.get("updatedAt") instanceof Number?((Number)m.get("updatedAt")).longValue():0;WarehouseLocationEntity old=db.warehouseDao().location(code);if(old!=null&&old.getUpdatedAt()>=updated)continue;Number cap=(Number)m.get("capacityKg"),lev=(Number)m.get("level"),batch=(Number)m.get("currentBatchId");WarehouseLocationEntity x=new WarehouseLocationEntity(code,farmId,(String)m.get("zone"),(String)m.get("bay"),(String)m.get("rack"),lev==null?1:lev.intValue(),cap==null?0:cap.doubleValue(),(String)m.get("programmeRestriction"),(String)m.get("status"),batch==null?null:batch.longValue(),updated,true);db.warehouseDao().putLocation(x);}catch(Exception ignored){}}if(isAdded())requireActivity().runOnUiThread(this::load);}).start();});moveListener=fs.collection("farms").document(f).collection("location_moves").addSnapshotListener((snap,error)->{if(error!=null||snap==null)return;new Thread(()->{for(com.google.firebase.firestore.DocumentChange ch:snap.getDocumentChanges()){Map<String,Object> m=ch.getDocument().getData();if(m==null)continue;try{Number bid=(Number)m.get("batchId"),at=(Number)m.get("movedAt");if(bid==null||at==null)continue;db.warehouseDao().addMove(new WarehouseMoveEntity(ch.getDocument().getId(),farmId,bid.longValue(),(String)m.get("fromCode"),(String)m.get("toCode"),(String)m.get("reason"),(String)m.get("movedBy"),(String)m.getOrDefault("shift","Shift A"),at.longValue(),true));}catch(Exception ignored){}}}).start();});}catch(Exception ignored){}}

    private boolean removeLegacyDemoLocations(List<WarehouseLocationEntity> current){
        if(current.size()!=40)return false;
        Map<String,WarehouseLocationEntity> byCode=new HashMap<>();for(WarehouseLocationEntity l:current)byCode.put(l.getCode(),l);
        List<String> expected=new ArrayList<>();
        for(String bay:new String[]{"A","B"})for(int rack=1;rack<=4;rack++)for(int level=1;level<=2;level++)expected.add(String.format(Locale.ROOT,"RCN-%s-%02d-%d",bay,rack,level));
        for(int rack=1;rack<=3;rack++)for(int level=1;level<=2;level++)expected.add(String.format(Locale.ROOT,"STG-A-%02d-%d",rack,level));
        for(int rack=1;rack<=4;rack++)for(int level=1;level<=2;level++)expected.add(String.format(Locale.ROOT,"FIN-A-%02d-%d",rack,level));
        for(int rack=1;rack<=2;rack++)for(int level=1;level<=2;level++)expected.add(String.format(Locale.ROOT,"HELD-A-%02d-%d",rack,level));
        for(int rack=1;rack<=3;rack++)for(int level=1;level<=2;level++)expected.add(String.format(Locale.ROOT,"DSP-A-%02d-%d",rack,level));
        for(String code:expected){WarehouseLocationEntity l=byCode.get(code);if(l==null||l.getCurrentBatchId()!=null||l.isSynced())return false;double expectedCapacity=code.startsWith("RCN-")?6000:code.startsWith("STG-")||code.startsWith("DSP-")?2500:1500;if(l.getCapacityKg()!=expectedCapacity)return false;}
        for(String code:expected)db.warehouseDao().deleteEmptyLocation(code);
        return true;
    }


    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state){
        Context c=requireContext(); db=AppDatabase.getInstance(c); session=new SessionManager(c); farmId=getArguments()==null?1:getArguments().getLong("farm_id",1); tablet=getResources().getConfiguration().smallestScreenWidthDp>=600&&!driver();
        LinearLayout root=new LinearLayout(c);root.setOrientation(tablet?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);root.setPadding(dp(8),dp(4),dp(8),dp(8));root.setBackgroundColor(0x00FFFFFF);
        // The pager can restore keyboard focus to the fragment root after a dialog closes.
        // Android's default focus drawable otherwise shades the entire Warehouse pane.
        if(android.os.Build.VERSION.SDK_INT>=26)root.setDefaultFocusHighlightEnabled(false);
        root.setFocusableInTouchMode(true);
        mapScroll=new ScrollView(c);if(android.os.Build.VERSION.SDK_INT>=26)mapScroll.setDefaultFocusHighlightEnabled(false);mapScroll.setClipToPadding(false);mapScroll.setPadding(0,0,0,dp(160));mapColumn=new LinearLayout(c);mapColumn.setOrientation(LinearLayout.VERTICAL);mapScroll.addView(mapColumn);
        if(tablet){
            LinearLayout mapPane=new LinearLayout(c);mapPane.setOrientation(LinearLayout.VERTICAL);
            mapPane.setBackground(bg(0xFFF6F1E7,26,0));mapPane.setClipToOutline(true);
            root.addView(mapPane,new LinearLayout.LayoutParams(0,-1,0.58f));
            mapPane.addView(mapScroll,new LinearLayout.LayoutParams(-1,0,1));
            mapScroll.setPadding(dp(8),dp(8),dp(8),dp(8));
            // Let the map scroll behind the floating action button. The bottom
            // inset keeps the final card reachable when the map is scrolled down.
            if(AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles()))
                mapScroll.setPadding(dp(8),dp(8),dp(8),dp(76));
            View gap=new View(c);root.addView(gap,new LinearLayout.LayoutParams(dp(16),1));LinearLayout detailPane=new LinearLayout(c);detailPane.setOrientation(LinearLayout.VERTICAL);detailPane.setBackground(bg(0xFFFFFFFF,26,0));detailPane.setClipToOutline(true);root.addView(detailPane,new LinearLayout.LayoutParams(0,-1,0.42f));detailHeaderHost=new LinearLayout(c);detailHeaderHost.setOrientation(LinearLayout.VERTICAL);detailHeaderHost.setVisibility(View.GONE);detailPane.addView(detailHeaderHost,new LinearLayout.LayoutParams(-1,-2));detailScroll=new ScrollView(c);detailScroll.setFillViewport(true);detailScroll.setClipToPadding(false);detailColumn=new LinearLayout(c);detailColumn.setOrientation(LinearLayout.VERTICAL);detailScroll.addView(detailColumn);detailPane.addView(detailScroll,new LinearLayout.LayoutParams(-1,0,1));}
        else{detailColumn=null;detailScroll=null;detailHeaderHost=new LinearLayout(c);detailHeaderHost.setOrientation(LinearLayout.VERTICAL);detailHeaderHost.setVisibility(View.GONE);root.addView(detailHeaderHost,new LinearLayout.LayoutParams(-1,-2));root.addView(mapScroll,new LinearLayout.LayoutParams(-1,0,1));}
        load(); return root;
    }

    @Override public void onViewCreated(@NonNull View view,@Nullable Bundle state){
        super.onViewCreated(view,state);
        db.qualityBatchDao().getBatchesByFarmIdLiveData(farmId).observe(getViewLifecycleOwner(), rows->{
            if(isAdded())load();
        });
        db.processingPickDao().observe(farmId).observe(getViewLifecycleOwner(),rows->{
            processingPicks=rows==null?Collections.emptyList():rows;
            if(isAdded())load();
        });
        if(android.os.Build.VERSION.SDK_INT>=26)view.post(()->{
            // ViewPager2 wraps fragment views in a focusable container. Its default
            // focus highlight covers the whole page when a dialog returns focus.
            View current=view;
            while(current!=null){
                current.setDefaultFocusHighlightEnabled(false);
                if(current instanceof androidx.viewpager2.widget.ViewPager2)break;
                android.view.ViewParent parent=current.getParent();
                current=parent instanceof View?(View)parent:null;
            }
        });
    }

    private void load(){android.app.Activity host=getActivity();if(host==null)return;new Thread(()->{DisposalExits.prepare(host.getApplicationContext(),farmId,session);List<WarehouseLocationEntity> initialLocations=db.warehouseDao().locations(farmId);if(removeLegacyDemoLocations(initialLocations))initialLocations=db.warehouseDao().locations(farmId);List<WarehouseLocationEntity> ls=initialLocations;List<QualityBatchEntity> bs=db.qualityBatchDao().getBatchesByFarmId(farmId);List<BatchTraceabilityEntity> traces=db.batchTraceabilityDao().getByFarmId(farmId);List<StageRecordEntity> ss=db.stageRecordDao().getAll();List<WarehouseMoveEntity> moves=db.warehouseDao().moves(farmId);List<WarehousePartEntity> parts=db.warehouseDao().parts(farmId);
        for(QualityBatchEntity b:bs)if(b.getSupplierId()!=null){SupplierEntity supplier=db.supplierDao().getSupplierById(b.getSupplierId());if(supplier!=null){b.setSupplierName(supplier.getName());b.setSupplierCooperativeName(supplier.getCooperativeName());}}Map<Long,StageRecordEntity> lm=new HashMap<>(),gm=new HashMap<>();Set<Long> ids=new HashSet<>();for(QualityBatchEntity b:bs)ids.add(b.getId());for(StageRecordEntity s:ss){try{long bid=Long.parseLong(s.getBatchId());if(!ids.contains(bid))continue;StageRecordEntity old=lm.get(bid);if(old==null||s.getStage()>old.getStage()||(s.getStage()==old.getStage()&&s.getDate()>old.getDate()))lm.put(bid,s);if(s.getStage()==8){StageRecordEntity grade=gm.get(bid);if(grade==null||s.getDate()>grade.getDate())gm.put(bid,s);}}catch(Exception ignored){}}
        host.runOnUiThread(()->{if(!isAdded())return;recordedBags.clear();for(StageRecordEntity stage:ss)try{recordBags(stage,Long.parseLong(stage.getBatchId()));}catch(Exception ignored){}partsByBatch.clear();partsByCode.clear();for(WarehousePartEntity part:parts){partsByBatch.computeIfAbsent(part.batchId,k->new ArrayList<>()).add(part);partsByCode.put(part.code,part);}
        locations.clear();locations.addAll(ls);movementHistory.clear();movementHistory.addAll(moves);batches.clear();for(QualityBatchEntity b:bs)batches.put(b.getId(),b);traceabilityByBatch.clear();for(BatchTraceabilityEntity trace:traces)if(trace.getQualityBatchId()!=null)traceabilityByBatch.put(trace.getQualityBatchId(),trace);latest.clear();latest.putAll(lm);gradeStages.clear();gradeStages.putAll(gm);render();if(pendingPutawayId!=null)openPendingPutaway();});}).start(); }

    private void render(){
        if(mapColumn==null)return;
        boolean wasPhoneDetail=phoneDetailVisible;
        int previousY=mapScroll.getScrollY();
        if(!wasPhoneDetail&&!restoringMap)mapScrollY=previousY;
        phoneDetailVisible=selected!=null&&detailColumn==null;
        int generation=++renderGeneration;
        if(requireActivity() instanceof PlantHubActivity)((PlantHubActivity)requireActivity()).setWarehouseDetailVisible(selected!=null&&!tablet);
        if(detailHeaderHost!=null){detailHeaderHost.removeAllViews();detailHeaderHost.setVisibility(selected==null||tablet?View.GONE:View.VISIBLE);}
        if(mapScroll!=null&&detailColumn==null)mapScroll.setPadding(mapScroll.getPaddingLeft(),mapScroll.getPaddingTop(),mapScroll.getPaddingRight(),dp(selected==null?160:0));
        mapColumn.removeAllViews();if(detailColumn!=null)detailColumn.removeAllViews();
        if(selected!=null&&detailColumn!=null){
            detailColumn.setGravity(Gravity.TOP);
            LinearLayout surface=new LinearLayout(requireContext());surface.setOrientation(LinearLayout.VERTICAL);
            int inset=narrowTablet()?8:16;surface.setPadding(dp(inset),dp(inset),dp(inset),0);
            detailColumn.addView(surface,new LinearLayout.LayoutParams(-1,-2));
            renderDetail(surface,selected);detailScroll.post(()->detailScroll.scrollTo(0,0));
        }
        else if(tablet&&detailColumn!=null){
            detailColumn.setGravity(Gravity.CENTER);
            TextView empty=text("Select a bin to view details",16,0xFF59544C,true);
            empty.setGravity(Gravity.CENTER);detailColumn.addView(empty,new LinearLayout.LayoutParams(-1,-2));
        }
        if(phoneDetailVisible){renderDetail(mapColumn,selected);restoreMapScroll(wasPhoneDetail?previousY:0,generation,false);return;}
        if(session.getUserRole()==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER)mapColumn.addView(text("Held view · other zones read-only",13,0xFF625D55,true),margin(-1,-2,4,0,0,6));
        if(driver()){
            renderTasks(mapColumn);
        }else{
            renderSummary(mapColumn);
            renderTasks(mapColumn);
            for(String zone:ZONES)renderZone(mapColumn,zone);
        }
        restoreMapScroll(mapScrollY,generation,true);
        if(pendingMapZone!=null){
            String zone=pendingMapZone;pendingMapZone=null;
            View target=mapColumn.findViewWithTag("warehouse-zone:"+zone);
            if(target!=null)mapScroll.postDelayed(()->{
                if(mapScroll==null||target.getParent()==null)return;
                android.graphics.Rect r=new android.graphics.Rect(0,0,target.getWidth(),target.getHeight());
                mapScroll.offsetDescendantRectToMyCoords(target,r);mapScroll.smoothScrollTo(0,r.top);
            },150);
        }
    }
    private void restoreMapScroll(int y,int generation,boolean map){
        ScrollView scroll=mapScroll;
        restoringMap=map;
        android.view.ViewTreeObserver observer=scroll.getViewTreeObserver();
        observer.addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener(){
            @Override public void onGlobalLayout(){
                if(scroll.getViewTreeObserver().isAlive())scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                if(scroll!=mapScroll||generation!=renderGeneration)return;
                int targetY=y;
                if(map && pendingHighlightView!=null && pendingHighlightView.getParent()!=null){
                    View target=pendingHighlightView;pendingHighlightView=null;scrollToHighlighted=false;
                    android.graphics.Rect r=new android.graphics.Rect(0,0,target.getWidth(),target.getHeight());
                    scroll.offsetDescendantRectToMyCoords(target,r);
                    targetY=Math.max(0,r.top-dp(12));
                }
                final int destination=targetY;
                scroll.scrollTo(0,destination);
                scroll.postOnAnimation(()->{
                    if(scroll!=mapScroll||generation!=renderGeneration)return;
                    scroll.scrollTo(0,destination);
                    restoringMap=false;
                });
            }
        });
        scroll.requestLayout();
    }
    private void markMapLocation(String code,boolean proposed){if(proposed)proposedLocationCode=code;else pickedLocationCode=code;int y=mapScroll==null?0:mapScroll.getScrollY();render();if(mapScroll!=null)mapScroll.post(()->mapScroll.scrollTo(0,y));}
    private void clearMapMarks(){proposedLocationCode=null;pickedLocationCode=null;if(!isAdded()||mapColumn==null)return;int y=mapScroll==null?0:mapScroll.getScrollY();render();if(mapScroll!=null)mapScroll.post(()->mapScroll.scrollTo(0,y));}
    private void renderSummary(LinearLayout host){
        LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(16),dp(16),dp(16));
        int total=locations.size(),occupied=occupiedCount(),held=heldCount();double kg=0;for(WarehouseLocationEntity l:locations)if(l.getCurrentBatchId()!=null){QualityBatchEntity b=batches.get(l.getCurrentBatchId());if(b!=null)kg+=binWeight(l,b);}
        LinearLayout title=new LinearLayout(requireContext());title.setGravity(Gravity.CENTER_VERTICAL);title.addView(text("Warehouse map",18,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));TextView count=text(occupied+" OF "+total+" BINS",12,0xFF80601D,true);count.setGravity(Gravity.CENTER);count.setPadding(dp(12),dp(6),dp(12),dp(6));count.setBackground(bg(0xFFF3EAD8,999,0));title.addView(count);c.addView(title);
        c.addView(text(occupied+" bins occupied · "+Math.max(0,total-occupied)+" empty · "+held+" held · "+fmt(kg)+" kg stored. One batch per bin.",14,0xFF625D55,false),margin(-1,-2,0,8,0,0));
        View divider=new View(requireContext());divider.setBackgroundColor(0xFFECE2CF);c.addView(divider,margin(-1,1,0,12,0,10));
        LinearLayout legend=new LinearLayout(requireContext());legend.setOrientation(LinearLayout.VERTICAL);
        LinearLayout legendTop=new LinearLayout(requireContext());legendTop.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout legendBottom=new LinearLayout(requireContext());legendBottom.setGravity(Gravity.CENTER_VERTICAL);
        String[] names={"ORG","CONV","Held","Empty","Proposed putaway"};int[] colors={0xFFE2F0E7,0xFFF3EAD8,0xFFF9E3DE,0xFFF7F3E9,0xFFFFFFFF};int[] strokes={0xFF0E6B3C,0xFFC9A96B,0xFFB3402A,0xFFD8CBB5,0xFF0E6B3C};
        FlowLegend flow=tablet?new FlowLegend(requireContext()):null;
        for(int i=0;i<names.length;i++){LinearLayout item=new LinearLayout(requireContext());item.setGravity(Gravity.CENTER_VERTICAL);
            View swatch=new View(requireContext());swatch.setBackground(indicator(colors[i],strokes[i],i>=3));
            item.addView(swatch,new LinearLayout.LayoutParams(dp(14),dp(14)));
            item.addView(text(names[i],12,0xFF3F3B35,true),margin(-2,-2,5,0,0,0));
            if(tablet)flow.addView(item);else{item.setPadding(0,0,dp(12),0);(i<3?legendTop:legendBottom).addView(item);}
        }
        if(tablet)c.addView(flow);else{legend.addView(legendTop);legend.addView(legendBottom,margin(-1,-2,0,8,0,0));c.addView(legend);}
    }
    private final class FlowLegend extends ViewGroup {
        FlowLegend(Context c){super(c);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int width=MeasureSpec.getSize(widthSpec),x=0,y=0,row=0;
            for(int i=0;i<getChildCount();i++){
                View v=getChildAt(i);measureChild(v,MeasureSpec.makeMeasureSpec(width,MeasureSpec.AT_MOST),heightSpec);
                int w=v.getMeasuredWidth(),h=v.getMeasuredHeight();
                if(x>0&&x+w>width){y+=row+dp(6);x=0;row=0;}
                x+=w+dp(12);row=Math.max(row,h);
            }
            setMeasuredDimension(width,resolveSize(y+row,heightSpec));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            int x=0,y=0,row=0;
            for(int i=0;i<getChildCount();i++){
                View v=getChildAt(i);int w=v.getMeasuredWidth(),h=v.getMeasuredHeight();
                if(x>0&&x+w>r-l){y+=row+dp(6);x=0;row=0;}
                v.layout(x,y,x+w,y+h);x+=w+dp(12);row=Math.max(row,h);
            }
        }
    }
    private void renderTasks(LinearLayout host){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(14),dp(16),dp(14));
        LinearLayout title=new LinearLayout(requireContext());title.setGravity(Gravity.CENTER_VERTICAL);title.addView(text("Today’s tasks",17,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));title.addView(text(taskCount()+" open",13,0xFF625D55,true));c.addView(title);
        if(!driver())c.addView(text(taskBreakdown(),13,0xFF625D55,false),margin(-1,-2,0,4,0,8));
        if(saleLookupError!=null)c.addView(text("Sale lookup unavailable — "+saleLookupError,13,0xFFB3402A,false),margin(-1,-2,0,0,0,8));
        List<WarehouseTask> rows=collectTasks();
        rows.sort(Comparator.comparing((WarehouseTask row)->!highlightedDriver(row)).thenComparing((WarehouseTask row)->row.blocked).thenComparingInt(row->"PUTAWAY".equals(row.kind)?0:"PICK".equals(row.kind)?1:2).thenComparing(row->row.batch.getProcessingDate()).thenComparing(row->String.valueOf(row.batch.getBatchNumber())));
        for(int i=0;i<rows.size();i++){
            WarehouseTask row=rows.get(i);
            int before=c.getChildCount();
            if(driver())driverTaskRow(c,row,i<rows.size()-1);
            else taskRow(c,row.kind,row.title,row.detail,row.batch,row.blocked,notified(row),row.action,i<rows.size()-1);
            boolean isNew=driver()?highlightedDriver(row):notified(row);
            if(isNew || matchesNotification(row)){
                View selectedRow=c.getChildAt(before);
                selectedRow.setBackground(row.blocked?bg(0xFFF8E2DC,16,0xFFB3402A):bg(0xFFE2F0E7,16,0xFF0E6B3C));
                if(scrollToHighlighted && mapScroll!=null){
                    pendingHighlightView=selectedRow;
                }
            }
        }
        if(taskCount()==0&&rows.isEmpty())c.addView(text("No open warehouse tasks",13,0xFF8C867C,false),margin(-1,-2,0,8,0,0));
    }
    /** The same directed rows drive the header, Overview and the task list. */
    private boolean invalidUnconfirmedPlan(QualityBatchEntity b,List<WarehousePartEntity> parts){
        if(parts==null||parts.isEmpty())return false;
        boolean invalid=false;
        for(WarehousePartEntity p:parts){
            if(p.confirmed)return false;
            if(p.code.startsWith("PENDING-"))continue;
            WarehouseLocationEntity bin=null;
            for(WarehouseLocationEntity l:locations)if(l.getCode().equals(p.code)){bin=l;break;}
            if(bin==null||!Objects.equals(targetZone(b),bin.getZone())||!restrictionFits(bin,programme(b)))invalid=true;
        }
        return invalid;
    }
    private List<WarehouseTask> collectTasks() {
        List<WarehouseTask> rows=new ArrayList<>();
        Map<QualityBatchEntity,WarehouseLocationEntity> proposals=allocatePutawayProposals();
        Set<String> reserved=new HashSet<>();
        for(WarehouseLocationEntity l:proposals.values())if(l!=null)reserved.add(l.getCode());
        for(QualityBatchEntity batch:unlocatedBatches()){
            WarehouseLocationEntity proposal=proposals.get(batch);
            List<WarehousePartEntity> parts=partsByBatch.get(batch.getId());
            if(invalidUnconfirmedPlan(batch,parts))parts=null;
            if(parts!=null&&!partsComplete(batch.getId())){
                int done=0;for(WarehousePartEntity p:parts)if(p.confirmed)done++;
                for(WarehousePartEntity p:parts)if(!p.confirmed){
                    WarehouseLocationEntity planned=null;
                    if(p.code.startsWith("PENDING-")){
                        for(WarehouseLocationEntity l:splitCandidates(batch))
                            if(!reserved.contains(l.getCode())&&l.getCapacityKg()+0.000001>=p.kg){planned=l;break;}
                    }else for(WarehouseLocationEntity l:locations)if(p.code.equals(l.getCode())){planned=l;break;}
                    final WarehouseLocationEntity destination=planned;
                    boolean blocked=planned==null||planned.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(planned.getStatus())
                            ||planned.getCapacityKg()+0.000001<p.kg||!Objects.equals(targetZone(batch),planned.getZone())
                            ||!restrictionFits(planned,programme(batch));
                    if(!blocked)reserved.add(planned.getCode());
                    String code=blocked?"":planned.getCode();
                    String detail=p.bags+" "+(isPacked(batch)?"cartons":"bags")+" · "+fmt(p.kg)+" kg · "+done+" of "+parts.size()+" confirmed · "
                            +(blocked?"Needs an "+programme(batch)+" "+labelZone(targetZone(batch))+" bin":code);
                    rows.add(new WarehouseTask("PUTAWAY",shortBatchId(batch.getBatchNumber())+" · "+p.partIndex+" of "+p.totalParts,
                            detail,batch,blocked,()->{
                                if(blocked){toast(detail);return;}
                                if(p.code.startsWith("PENDING-"))confirmPendingPart(batch,p,destination);
                                else confirmPart(batch,p);
                            }).part(p.partIndex,p.totalParts,p.bags,p.kg,code,false));
                }
                continue;
            }
            boolean split=proposal==null&&canSplit(batch);
            if(split){
                List<WarehouseLocationEntity> candidates=splitCandidates(batch);
                candidates.removeIf(l->reserved.contains(l.getCode()));
                int count=plannedUnits(batch);
                List<WarehouseSplitPlanner.Part> plan=WarehouseSplitPlanner.allocate(candidates,count,batchWeight(batch));
                if(plan.size()>1){
                    for(int i=0;i<plan.size();i++){
                        WarehouseSplitPlanner.Part p=plan.get(i);reserved.add(p.bin.getCode());
                        String detail=(i+1)+" of "+plan.size()+" · "+p.bags+(isPacked(batch)?" cartons":" bags")
                                +" · "+fmt(p.kg)+" kg → "+p.bin.getCode()+" · Proposed split";
                        rows.add(new WarehouseTask("PUTAWAY",shortBatchId(batch.getBatchNumber())+" · "+(i+1)+" of "+plan.size(),
                                detail,batch,false,()->openSplitPart(batch,p.bin.getCode(),plan.indexOf(p)+1,plan.size())).part(i+1,plan.size(),p.bags,p.kg,p.bin.getCode(),!isPacked(batch)&&recordedUnits(batch)==0));
                    }
                    continue;
                }
            }
            if(proposal==null&&!split&&!inProcess(batch)&&targetZone(batch)!=null&&!isRejectRcn(batch)){
                List<WarehouseLocationEntity> free=splitCandidates(batch);
                free.removeIf(l->reserved.contains(l.getCode()));
                List<WarehouseLocationEntity> capacity=new ArrayList<>();
                for(WarehouseLocationEntity l:locations)if(Objects.equals(targetZone(batch),l.getZone())
                        &&restrictionFits(l,programme(batch))&&readyHeldCompatible(l,batch)
                        &&!"blocked".equalsIgnoreCase(l.getStatus())&&l.getCapacityKg()>0)capacity.add(l);
                List<WarehouseSplitPlanner.Part> partial=WarehouseSplitPlanner.partial(free,capacity,plannedUnits(batch),batchWeight(batch));
                if(partial.size()>1){
                    for(int i=0;i<partial.size();i++){
                        final int index=i;WarehouseSplitPlanner.Part p=partial.get(i);
                        boolean blocked=p.bin==null;
                        if(!blocked)reserved.add(p.bin.getCode());
                        String detail=p.bags+(isPacked(batch)?" cartons":" bags")+" · "+fmt(p.kg)+" kg → "+
                                (blocked?"Needs an "+programme(batch)+" "+labelZone(targetZone(batch))+" bin":p.bin.getCode());
                        rows.add(new WarehouseTask("PUTAWAY",shortBatchId(batch.getBatchNumber())+" · "+(i+1)+" of "+partial.size(),
                                detail,batch,blocked,()->{if(blocked)toast(detail);else confirmPartialPlan(batch,partial,index);})
                                .part(i+1,partial.size(),p.bags,p.kg,blocked?"":p.bin.getCode(),!isPacked(batch)&&recordedUnits(batch)==0));
                    }
                    continue;
                }
            }
            boolean blocked=proposal==null&&!split;
            String detail=split?"Split putaway required":blocked?putawayBlockReason(batch):"Directed to "+proposal.getCode()+" — confirm or override";
            rows.add(new WarehouseTask("PUTAWAY",shortBatchId(batch.getBatchNumber())+" · "+fmt(batchWeight(batch))+" kg",detail,batch,blocked,
                    ()->{if(split)openSplit(batch);else if(proposal==null)toast(detail);else proposePutaway(batch,proposal);})
                    .part(1,1,plannedUnits(batch),batchWeight(batch),proposal==null?"":proposal.getCode(),!isPacked(batch)&&recordedUnits(batch)==0));
        }
        addTriggeredPicks(rows);
        return rows;
    }
    private WarehouseLocationEntity pickSource(QualityBatchEntity batch,boolean dispatch){
        String zone=dispatch?"FINISHED":"RCN";
        WarehouseLocationEntity primary=locationFor(batch);
        if(primary!=null&&zone.equals(primary.getZone()))return primary;
        // The occupied bin is authoritative when a legacy locationCode is stale.
        List<WarehouseLocationEntity> matches=new ArrayList<>();
        for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone())&&Objects.equals(l.getCurrentBatchId(),batch.getId())
                &&!"blocked".equalsIgnoreCase(l.getStatus()))matches.add(l);
        matches.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        return matches.isEmpty()?null:matches.get(0);
    }
    private boolean hasPickSource(QualityBatchEntity batch,boolean dispatch){return pickSource(batch,dispatch)!=null;}
    private boolean awaitingIntakeQc(QualityBatchEntity b) {
        return b!=null&&b.isRcn()&&!b.isInspected()&&!b.isKernel()
                &&latest.get(b.getId())==null&&!"FAIL".equalsIgnoreCase(b.getKernelQcVerdict());
    }
    private boolean awaitingKernelQc(QualityBatchEntity b) {
        if (b==null || !isPacked(b)) return false;
        String verdict=b.getKernelQcVerdict();
        return !("PASS".equalsIgnoreCase(verdict)||"FAIL".equalsIgnoreCase(verdict));
    }
    private List<QualityBatchEntity> unlocatedBatches(){
        Map<Long,QualityBatchEntity> waiting=new LinkedHashMap<>();
        for(QualityBatchEntity b:batches.values())
            if(!disposed(b)&&!inProcess(b)&&strandedPackedDestination(b)==null&&!awaitingIntakeQc(b)&&!awaitingKernelQc(b)&&!dispatchedOut(b)&&(!partsByBatch.containsKey(b.getId())||!partsComplete(b.getId()))&&(b.getLocationCode()==null||b.getLocationCode().trim().isEmpty()))waiting.put(b.getId(),b);
        // Packed cartons remain in packing until Kernel QC directs Finished or Held putaway.
        for(QualityBatchEntity b:batches.values()){
            if(disposed(b)||!isPacked(b)||awaitingKernelQc(b)||dispatchedOut(b)||strandedPackedDestination(b)!=null)continue;
            if(partsByBatch.containsKey(b.getId())&&!partsComplete(b.getId())){waiting.put(b.getId(),b);continue;}
            boolean staging=false,finished=false;
            for(WarehouseLocationEntity l:locations)if(Objects.equals(l.getCurrentBatchId(),b.getId())){
                if("STAGING".equals(l.getZone()))staging=true;
                if("FINISHED".equals(l.getZone())||"HELD".equals(l.getZone())||"DISPATCH".equals(l.getZone()))finished=true;
            }
            if(staging&&!finished)waiting.put(b.getId(),b);
        }
        // A code alone does not establish occupancy. Reconcile FIFO candidates
        // against the actual bin so stale pointers also receive putaway tasks.
        for(boolean dispatch:new boolean[]{false,true})
            for(QualityBatchEntity b:fifoQueue(dispatch))
                if(!disposed(b)&&!inProcess(b)&&strandedPackedDestination(b)==null&&!awaitingIntakeQc(b)&&!awaitingKernelQc(b)&&!hasPickSource(b,dispatch)&&(!partsByBatch.containsKey(b.getId())||partsComplete(b.getId())))waiting.put(b.getId(),b);
        List<QualityBatchEntity> out=new ArrayList<>(waiting.values());
        out.sort(Comparator.comparingLong(QualityBatchEntity::getProcessingDate).thenComparing(QualityBatchEntity::getBatchNumber,Comparator.nullsLast(String::compareTo)).thenComparingLong(QualityBatchEntity::getId));
        return out;
    }
    private boolean inProcess(QualityBatchEntity b){
        StageRecordEntity stage=latest.get(b.getId());return stage!=null&&stage.getStage()>=1&&stage.getStage()<=8;
    }
    private int unlocatedCount(){return unlocatedBatches().size();}
    private List<QualityBatchEntity> fifoQueue(boolean dispatch){
        List<QualityBatchEntity> q=new ArrayList<>();
        for(QualityBatchEntity b:batches.values()){
            if(disposed(b)||"FAIL".equalsIgnoreCase(b.getKernelQcVerdict())||dispatchedOut(b)||(partsByBatch.containsKey(b.getId())&&!partsComplete(b.getId())))continue;
            WarehouseLocationEntity location=locationFor(b);
            String zone=location==null?"":location.getZone();
            // Lots already delivered downstream have left this FIFO queue.
            if("DISPATCH".equals(zone))continue;
            if(dispatch){
                if(isPacked(b)&&"PASS".equalsIgnoreCase(b.getKernelQcVerdict()))q.add(b);
            }else if(isRcn(b)&&latest.get(b.getId())==null&&b.isSaleable()
                    &&!"STAGING".equals(zone)&&!"FINISHED".equals(zone)&&!"HELD".equals(zone))q.add(b);
        }
        q.sort(Comparator.comparingLong((QualityBatchEntity b)->dispatch?queueDate(b,"FINISHED"):queueDate(b,"RCN")).thenComparing(QualityBatchEntity::getBatchNumber,Comparator.nullsLast(String::compareTo)).thenComparingLong(QualityBatchEntity::getId));
        return q;
    }
    private boolean disposed(QualityBatchEntity batch){
        if(batch==null)return false;
        if(DisposalExits.disposal(latest.get(batch.getId()))!=null)return true;
        List<WarehousePartEntity> parts=partsByBatch.get(batch.getId());
        if(parts!=null)for(WarehousePartEntity part:parts)if(DisposalExits.pending(part))return true;
        for(WarehouseMoveEntity move:movementHistory)if(move.getBatchId()==batch.getId()
                &&move.getReason()!=null&&move.getReason().startsWith("Disposal exit"))return true;
        return false;
    }
    private boolean dispatchedOut(QualityBatchEntity batch){
        // Set Export approval can stamp the trace before the pallets leave the warehouse.
        return WarehouseLocationDisplay.dispatched(batch.getId(),movementHistory);
    }
    private void addTriggeredPicks(List<WarehouseTask> rows){
        // A recorded disposal directs each remaining physical Held pallet out.
        // This also recovers older disposed lots whose bins were never cleared.
        for(QualityBatchEntity batch:batches.values()){
            if(!disposed(batch))continue;
            List<WarehouseLocationEntity> bins=DisposalExits.heldBins(locations,batch.getId());
            for(int i=0;i<bins.size();i++){
                WarehouseLocationEntity bin=bins.get(i);
                WarehousePartEntity part=partsByCode.get(bin.getCode());
                int index=part==null?i+1:part.partIndex,total=part==null?bins.size():part.totalParts;
                String quantity=part==null||part.kg<=0?"": " · "+part.bags+" cartons · "+fmt(part.kg)+" kg";
                boolean blocked=part==null||!DisposalExits.pending(part);
                rows.add(new WarehouseTask("PICK",shortBatchId(batch.getBatchNumber())+" · Disposal · "+index+" of "+total,
                        "Pick from "+bin.getCode()+" for disposal · "+index+" of "+total+quantity
                                +(blocked?" · Part record changed — refresh":""),
                        batch,blocked,()->{if(blocked)toast("Bins changed. Refresh and retry.");else showDisposalExit(batch,bin);}).part(index,total,part==null?0:part.bags,part==null?0:part.kg,bin.getCode(),false));
            }
        }
        for(WarehouseProcessingPickEntity p:processingPicks){
            if(!"PENDING".equals(p.status)&&!"BLOCKED".equals(p.status))continue;
            QualityBatchEntity b=batches.get(p.batchId);if(b==null||disposed(b))continue;
            boolean blocked="BLOCKED".equals(p.status);
            String detail=p.partIndex+" of "+p.totalParts+" · "+p.sourceBin+" → "+
                (blocked?"Needs "+programme(b)+" Processing staging":p.stagingBin)+" · "+
                (p.bags>0?p.bags+" bags · ":"")+fmt(p.kg)+" kg";
            rows.add(new WarehouseTask("PICK",shortBatchId(b.getBatchNumber())+" · Processing",detail,b,blocked,()->
                {if(blocked)ProcessingPicks.replan(requireActivity(),p.requestId,this::load);
                 else ProcessingPicks.confirm(requireActivity(),p.id,this::load);}).part(p.partIndex,p.totalParts,p.bags,p.kg,p.stagingBin,false));
        }
        for(QualityBatchEntity b:batches.values()){
            if(disposed(b))continue;
            WarehouseLocationEntity dest=strandedPackedDestination(b);
            if(dest!=null)rows.add(new WarehouseTask("PUTAWAY",shortBatchId(b.getBatchNumber())+" · Clear staging",
                    "Lot packed in "+dest.getCode()+" — reconcile stranded bins and parts",b,false,()->offerPackedRecovery(b,dest)));
        }
        for(QualityBatchEntity batch:batches.values()) {
            StageRecordEntity stage=latest.get(batch.getId());
            WarehouseLocationEntity source=locationFor(batch);
            if(disposed(batch)||processingPicks.stream().anyMatch(p->p.batchId==batch.getId()&&("PENDING".equals(p.status)||"BLOCKED".equals(p.status)))||!batch.isRcn()||stage==null||stage.getStage()<1||stage.getStage()>=9
                    ||source==null||!"RCN".equals(source.getZone())||isRejectRcn(batch)||dispatchedOut(batch))continue;
            rows.add(new WarehouseTask("PICK",shortBatchId(batch.getBatchNumber())+" · Recover to staging",
                    "Move remaining RCN bins to Processing staging · existing Stage "+stage.getStage()+" retained",
                    batch,false,()->confirmProcessingPick(requireActivity(),batch,"Recovery to processing staging",
                    ()->{load();toast("Moved to staging — existing stage retained");})));
        }
        for(boolean packed:new boolean[]{false,true}){
            List<QualityBatchEntity> queue=fifoQueue(packed);
            for(QualityBatchEntity batch:queue){
                WarehouseLocationEntity from=pickSource(batch,packed);
                com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=approvedOfferFor(batch);
                if(strandedPackedDestination(batch)!=null||from==null||!hasPickSource(batch,packed)||offer==null)continue;
                boolean override=queue.get(0).getId()!=batch.getId();
                boolean blocked=override&&!canOverrideDispatch();
                List<WarehouseLocationEntity> occupied=dispatchBins(batch,packed);
                List<WarehousePartEntity> parts=completeParts(batch);
                for(int i=0;i<occupied.size();i++){
                    WarehouseLocationEntity bin=occupied.get(i);
                    WarehousePartEntity part=null;
                    for(WarehousePartEntity p:parts)if(p.code.equals(bin.getCode())){part=p;break;}
                    String detail=(occupied.size()>1?(i+1)+" of "+occupied.size()+" · ":"")
                            +"Pick from "+bin.getCode()+" for dispatch · "+offer.buyerName+" · "+offer.offerReference;
                    if(part!=null)detail+=" · "+part.bags+(packed?" cartons":" bags")+" · "+fmt(part.kg)+" kg";
                    else detail+=" · "+fmt(batchWeight(batch))+" kg";
                    if(override)detail+=" · FIFO override required";
                    rows.add(new WarehouseTask("PICK",shortBatchId(batch.getBatchNumber())+" · Sale dispatch"
                            +(occupied.size()>1?" · "+(i+1)+" of "+occupied.size():""),detail,batch,blocked,
                            ()->{if(blocked)toast("A supervisor must approve the FIFO override");else showDispatchPick(batch,bin);})
                            .part(i+1,occupied.size(),part==null?0:part.bags,part==null?0:part.kg,bin.getCode(),false));
                }
            }
        }
        // Approved sales must remain visible even when a prerequisite prevents a pick.
        for(QualityBatchEntity batch:batches.values()){
            com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=approvedOfferFor(batch);
            if(disposed(batch)||offer==null||dispatchedOut(batch))continue;
            WarehouseLocationEntity current=locationFor(batch);
            if(current!=null&&"DISPATCH".equals(current.getZone()))continue;
            boolean packed=isPacked(batch);
            boolean already=false;for(WarehouseTask row:rows)if("PICK".equals(row.kind)&&row.batch.getId()==batch.getId()){already=true;break;}
            if(already)continue;
            String why;
            if("FAIL".equalsIgnoreCase(batch.getKernelQcVerdict()))why="Held — Kernel QC FAIL";
            else if(packed&&!"PASS".equalsIgnoreCase(batch.getKernelQcVerdict()))why="Kernel QC PASS required";
            else if(strandedPackedDestination(batch)!=null)why="Clear staging — lot packed first";
            else if(partsByBatch.containsKey(batch.getId())&&!partsComplete(batch.getId()))why="Confirm all putaway parts first";
            else if(pickSource(batch,packed)==null)why="No occupied "+(packed?"Finished":"RCN")+" source bin";
            else why="Lot is outside the eligible FIFO queue";
            rows.add(new WarehouseTask("PICK",shortBatchId(batch.getBatchNumber())+" · Sale dispatch",
                    "Blocked: "+why+" · "+offer.buyerName+" · "+offer.offerReference,batch,true,()->{}));
        }
    }
    private List<WarehouseLocationEntity> dispatchBins(QualityBatchEntity batch,boolean packed){
        String zone=packed?"FINISHED":"RCN";
        List<WarehouseLocationEntity> bins=new ArrayList<>();
        for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone())
                &&Objects.equals(l.getCurrentBatchId(),batch.getId())&&!"blocked".equalsIgnoreCase(l.getStatus()))bins.add(l);
        bins.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        return bins;
    }
    private boolean canOverrideDispatch(){
        UserEntity.UserRole role=session.getUserRole();
        return role==UserEntity.UserRole.SUPERVISOR||AccessMap.canManageWarehouseLocation(role,businessRoles());
    }
    /** Read-only projection using the same task rules as the Warehouse header. */
    public interface OverviewCountsCallback {
        void onCounts(int occupied, int tasks);
        void onUnavailable();
    }
    private static WarehouseFragment taskSnapshot(Context app,long farmId,String businessRoles) {
                AppDatabase db = AppDatabase.getInstance(app);
                long id = farmId;
                WarehouseFragment snapshot = new WarehouseFragment();
                snapshot.session = new SessionManager(app);
                snapshot.overviewBusinessRoles = businessRoles == null ? "" : businessRoles;
                snapshot.farmId = id;
                snapshot.locations.addAll(db.warehouseDao().locations(id));
                snapshot.movementHistory.addAll(db.warehouseDao().moves(id));
                snapshot.processingPicks = db.processingPickDao().all(id);
                for (QualityBatchEntity batch : db.qualityBatchDao().getBatchesByFarmId(id))
                    snapshot.batches.put(batch.getId(), batch);
                for (WarehousePartEntity part : db.warehouseDao().parts(id)) {
                    snapshot.partsByBatch.computeIfAbsent(part.batchId, k -> new ArrayList<>()).add(part);
                    snapshot.partsByCode.put(part.code, part);
                }
                for (StageRecordEntity stage : db.stageRecordDao().getAll()) {
                    try {
                        long batchId = Long.parseLong(stage.getBatchId());
                        if (!snapshot.batches.containsKey(batchId)) continue;
                        snapshot.recordBags(stage,batchId);
                        StageRecordEntity old = snapshot.latest.get(batchId);
                        if (old == null || stage.getStage() > old.getStage()
                                || (stage.getStage() == old.getStage() && stage.getDate() > old.getDate()))
                            snapshot.latest.put(batchId, stage);
                    } catch (NumberFormatException ignored) { }
                }
        return snapshot;
    }
    /** Filter notices against the very same local directed rows used by Today's tasks. */
    public interface NoticeProjection {
        void accept(List<com.google.firebase.firestore.DocumentSnapshot> notices,int count,Map<String,Map<String,String>> overrides);
    }
    public static void actionableNotices(Context context,long farmId,String roles,
            List<com.google.firebase.firestore.DocumentSnapshot> notices,java.util.concurrent.Executor executor,
            NoticeProjection result){
        Context app=context.getApplicationContext();
        executor.execute(()->{
            try{
                WarehouseFragment snapshot=taskSnapshot(app,farmId,roles);
                Runnable publish=()->{
                    List<WarehouseTask> tasks=snapshot.collectTasks();
                    List<com.google.firebase.firestore.DocumentSnapshot> matches=new ArrayList<>();
                    int actionableParts=0;
                    Map<String,Map<String,String>> overrides=new HashMap<>();
                    for(WarehouseTask row:tasks){
                        boolean hasTask=false;
                        for(com.google.firebase.firestore.DocumentSnapshot doc:notices)
                            if(matchesTaskType(row,doc)){hasTask=true;break;}
                        // Count each directed physical part once, including a legacy split
                        // whose second event has not yet been backfilled by the server.
                        if(hasTask)actionableParts++;
                        com.google.firebase.firestore.DocumentSnapshot best=null;
                        for(com.google.firebase.firestore.DocumentSnapshot doc:notices){
                            if(!matchesEvent(row,doc))continue;
                            boolean blocked=Boolean.TRUE.equals(doc.getBoolean("blocked"));
                            boolean bestBlocked=best!=null&&Boolean.TRUE.equals(best.getBoolean("blocked"));
                            Long at=doc.getLong("createdAt"),prev=best==null?null:best.getLong("createdAt");
                            if(best==null || (bestBlocked&&!blocked) || (bestBlocked==blocked &&
                                    ((at!=null&&(prev==null||at>prev)) ||
                                    (Objects.equals(at,prev)&&doc.getId().compareTo(best.getId())>0))))best=doc;
                        }
                        if(best!=null&&!matches.contains(best)){
                            matches.add(best);
                            if("PUTAWAY".equals(row.kind)){
                                Map<String,String> values=new HashMap<>();
                                String prog=WarehouseProgramme.of(row.batch);
                                values.put("programme",prog);
                                values.put("lot",com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.shortLot(row.batch.getBatchNumber(),prog));
                                values.put("to",row.destination);
                                values.put("blocked",String.valueOf(row.blocked));
                                if(row.blocked)values.put("reason","Needs an "+prog+" "+snapshot.labelZone(snapshot.targetZone(row.batch))+" bin");
                                values.put("partIndex",String.valueOf(row.partIndex));
                                values.put("totalParts",String.valueOf(row.totalParts));
                                values.put("kg",String.valueOf(row.kg));
                                values.put("unit",snapshot.isPacked(row.batch)?"cartons":"bags");
                                values.put("units",String.valueOf(row.units));
                                values.put("estimatedUnits",String.valueOf(row.estimated));
                                int count=snapshot.recordedUnits(row.batch);
                                if(!snapshot.isPacked(row.batch)&&count>0){
                                    values.put("units",String.valueOf(count/row.totalParts+(row.partIndex<=count%row.totalParts?1:0)));
                                    values.put("estimatedUnits","false");
                                }
                                overrides.put(best.getId(),values);
                            }
                        }
                    }
                    result.accept(matches,actionableParts,overrides);
                };
                publish.run();
                snapshot.portalApiClient.listWarehouseDispatches(farmId,
                    new com.afrinuts.farmos.data.remote.PortalApiClient.SaleOffersCallback(){
                        @Override public void onSuccess(List<com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch> offers){
                            executor.execute(()->{
                                if(offers!=null)for(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer:offers){
                                    if(isBlank(offer.batchId)||isBlank(offer.buyerId))continue;
                                    snapshot.saleOffersByBatch.put(snapshot.batchKey(offer.batchId),offer);
                                    snapshot.approvedAssignments.computeIfAbsent(offer.buyerId,k->new HashSet<>()).add(offer.batchId);
                                }
                                publish.run();
                            });
                        }
                        @Override public void onError(String message){}
                    });
            }catch(Exception e){result.accept(Collections.emptyList(),0,Collections.emptyMap());}
        });
    }
    public static void loadOverviewCounts(Context context, long farmId, java.util.concurrent.Executor executor,
                                          String businessRoles, OverviewCountsCallback callback) {
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            try {
                WarehouseFragment snapshot = taskSnapshot(app,farmId,businessRoles);
                long id=farmId;
                int occupied = 0;
                for (WarehouseLocationEntity bin : snapshot.locations)
                    if (bin.getCurrentBatchId() != null) occupied++;
                final int occupiedCount = occupied;
                // Warehouse renders local work first, then adds approved dispatches when loaded.
                callback.onCounts(occupiedCount, snapshot.taskCount());
                snapshot.portalApiClient.listWarehouseDispatches(id,
                    new com.afrinuts.farmos.data.remote.PortalApiClient.SaleOffersCallback() {
                        @Override public void onSuccess(List<com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch> offers) {
                            try {
                                executor.execute(() -> {
                                    try {
                                        if (offers != null) for (com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer : offers) {
                                            if (isBlank(offer.batchId) || isBlank(offer.buyerId)) continue;
                                            snapshot.saleOffersByBatch.put(snapshot.batchKey(offer.batchId), offer);
                                            snapshot.approvedAssignments.computeIfAbsent(offer.buyerId, k -> new HashSet<>()).add(offer.batchId);
                                        }
                                        callback.onCounts(occupiedCount, snapshot.taskCount());
                                    } catch (Exception e) { callback.onUnavailable(); }
                                });
                            } catch (java.util.concurrent.RejectedExecutionException e) { callback.onUnavailable(); }
                        }
                        @Override public void onError(String message) { /* Keep the local Warehouse count. */ }
                    });
            } catch (Exception e) { callback.onUnavailable(); }
        });
    }

    private int triggeredPickCount(){
        List<WarehouseTask> rows=new ArrayList<>();addTriggeredPicks(rows);int count=0;
        for(WarehouseTask row:rows)if("PICK".equals(row.kind))count++;return count;
    }
    private WarehouseLocationEntity locationFor(QualityBatchEntity batch){if(batch==null||batch.getLocationCode()==null)return null;for(WarehouseLocationEntity l:locations)if(batch.getLocationCode().equals(l.getCode())&&Objects.equals(l.getCurrentBatchId(),batch.getId())&&!"blocked".equalsIgnoreCase(l.getStatus()))return l;return null;}
    private int putawayTaskCount(){int n=0;for(WarehouseTask row:collectTasks())if("PUTAWAY".equals(row.kind))n++;return n;}
    private int taskCount(){return collectTasks().size();}
    private String taskBreakdown(){int puts=0,picks=0;for(WarehouseTask row:collectTasks())if("PUTAWAY".equals(row.kind))puts++;else if("PICK".equals(row.kind))picks++;return puts+" putaway tasks · "+picks+" picks";}
    private static final class WarehouseTask{
        final String kind,title,detail;final QualityBatchEntity batch;final boolean blocked;final Runnable action;
        int partIndex=1,totalParts=1,units;double kg;String destination="";boolean estimated;
        WarehouseTask(String kind,String title,String detail,QualityBatchEntity batch,boolean blocked,Runnable action){
            this.kind=kind;this.title=title;this.detail=detail;this.batch=batch;this.blocked=blocked;this.action=action;
        }
        WarehouseTask part(int index,int total,int units,double kg,String destination,boolean estimated){
            this.partIndex=index;this.totalParts=total;this.units=units;this.kg=kg;
            this.destination=destination;this.estimated=estimated;return this;
        }
    }
    private boolean highlightedDriver(WarehouseTask row){
        if(!driver())return notified(row);
        if(highlightedBatch!=null)return matchesNotification(row);
        com.google.firebase.firestore.DocumentSnapshot newest=null;
        for(com.google.firebase.firestore.DocumentSnapshot e:com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents()){
            Long at=e.getLong("createdAt"),previous=newest==null?null:newest.getLong("createdAt");
            if(newest==null||(at!=null&&(previous==null||at>previous))||
                    (Objects.equals(at,previous)&&e.getId().compareTo(newest.getId())>0))newest=e;
        }
        return newest!=null&&matchesEvent(row,newest);
    }
    private boolean driver(){return session.getUserRole()==UserEntity.UserRole.FORKLIFT_OPERATOR;}
    private com.google.firebase.firestore.DocumentSnapshot noticeFor(WarehouseTask row){
        for(com.google.firebase.firestore.DocumentSnapshot e:
                com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents())
            if(matchesEvent(row,e))return e;
        return null;
    }
    private void driverTaskRow(LinearLayout host,WarehouseTask row,boolean divider){
        com.google.firebase.firestore.DocumentSnapshot event=noticeFor(row);
        java.util.Map<String,String> n=event==null?null:
            com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.from(event,session.getUserUid(),String.valueOf(farmId));
        String type=n!=null?com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.type(n):
            "PUTAWAY".equals(row.kind)?"Putaway":row.detail.toLowerCase(Locale.ROOT).contains("dispatch")?"Dispatch pick":"Pick";
        String lot=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.shortLot(row.batch.getBatchNumber(),programme(row.batch));
        LinearLayout item=new LinearLayout(requireContext());item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(12),dp(14),dp(12),dp(14));
        item.setMinimumHeight(dp(92));
        item.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout heading=new LinearLayout(requireContext());heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(type+" · "+lot,15,0xFF1C1B1A,true);
        title.setMaxWidth(Math.max(dp(110),getResources().getDisplayMetrics().widthPixels-dp(135)));
        heading.addView(title,new LinearLayout.LayoutParams(-2,-2));
        if(highlightedDriver(row)||row.blocked){
            TextView badge=text(row.blocked?"BLOCKED":"NEW",10,row.blocked?0xFFFFFFFF:0xFFFFFFFF,true);
            badge.setPadding(dp(8),dp(4),dp(8),dp(4));badge.setBackground(bg(row.blocked?0xFFB3402A:0xFF0E6B3C,999,0));
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.leftMargin=dp(6);heading.addView(badge,bp);
        }
        heading.addView(new View(requireContext()),new LinearLayout.LayoutParams(0,1,1));
        heading.addView(text("›",22,0xFF8C867C,false),new LinearLayout.LayoutParams(-2,-2));
        item.addView(heading);
        String detail;
        if("PUTAWAY".equals(row.kind)){
            Map<String,String> quantity=new HashMap<>();
            quantity.put("units",String.valueOf(row.units));quantity.put("unit",isPacked(row.batch)?"cartons":"bags");
            quantity.put("kg",String.valueOf(row.kg));quantity.put("estimatedUnits",String.valueOf(row.estimated));
            detail="Part "+row.partIndex+" of "+row.totalParts+" · "+com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.quantity(quantity)+" → "+
                    (row.destination.isEmpty()?"No bin yet":row.destination);
            if(row.blocked)detail+=" · Needs an "+programme(row.batch)+" "+labelZone(targetZone(row.batch))+" bin";
        }else if(n!=null){
            if(row.blocked)detail=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.value(n,"reason","No eligible bin");
            else detail=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.part(n)+" · "+
                com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.quantity(n)+" · "+
                ("PUTAWAY".equals(row.kind)?"→ "+com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeTo(n):
                com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeFrom(n)+" → "+
                com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeTo(n));
        }else{
            String all=row.title+" · "+row.detail;
            java.util.regex.Matcher part=java.util.regex.Pattern.compile("(\\d+ of \\d+)").matcher(all);
            java.util.regex.Matcher qty=java.util.regex.Pattern.compile("(\\d+ (?:bags|cartons))").matcher(all);
            java.util.regex.Matcher kg=java.util.regex.Pattern.compile("([\\d,]+(?:\\.\\d+)? kg)").matcher(all);
            java.util.regex.Matcher bin=java.util.regex.Pattern.compile("([A-Z]{3}-[A-Z]-\\d{2}-\\d)").matcher(row.detail);
            java.util.List<String> bits=new ArrayList<>();
            if(part.find())bits.add("Part "+part.group(1));
            if(qty.find())bits.add(qty.group(1));
            if(kg.find())bits.add(kg.group(1));
            detail=android.text.TextUtils.join(" · ",bits);
            if(bin.find())detail+=(detail.isEmpty()?"":" → ")+bin.group(1);
            if(row.blocked||detail.isEmpty())detail=row.detail.replace(" · Proposed split","").replace("Split putaway required","Needs eligible bins");
        }
        item.addView(text(detail,13,row.blocked?0xFFB3402A:0xFF59544C,false),margin(-1,-2,0,4,0,0));
        item.setOnClickListener(v->row.action.run());
        host.addView(item,new LinearLayout.LayoutParams(-1,-2));
        if(divider){View line=new View(requireContext());line.setBackgroundColor(0xFFECE2CF);host.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}
    }
    private void taskRow(LinearLayout host,String tag,String titleText,String detailText,QualityBatchEntity batch,
                         boolean blocked,boolean isNew,Runnable run,boolean showDivider){
        LinearLayout row=new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0,dp(8),0,dp(8));
        TextView pill=text(tag,11,blocked?0xFFB3402A:0xFF0E6B3C,true);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(10),dp(5),dp(10),dp(5));
        pill.setBackground(bg(blocked?0xFFF9E3DE:"MOVE".equals(tag)?0xFFF0ECE3:0xFFE2F0E7,999,0));
        row.addView(pill,margin(-2,-2,0,0,dp(10),0));
        LinearLayout textBlock=new LinearLayout(requireContext());
        textBlock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout badges=new LinearLayout(requireContext());
        badges.setGravity(Gravity.CENTER_VERTICAL);
        String type="FAIL".equalsIgnoreCase(batch.getKernelQcVerdict())?"HELD":isPacked(batch)?"KERNEL":"RAW";
        taskBadge(badges,type);taskBadge(badges,programme(batch));taskBadge(badges,warehouseGradeLabel(batch));
        textBlock.addView(badges,margin(-2,-2,0,0,0,3));
        LinearLayout heading=new LinearLayout(requireContext());
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(titleText,15,0xFF1C1B1A,true);
        title.setMaxWidth(Math.max(dp(90),getResources().getDisplayMetrics().widthPixels-dp(230)));
        heading.addView(title,new LinearLayout.LayoutParams(-2,-2));
        if(isNew || blocked){
            TextView badge=text(blocked?"BLOCKED":"NEW",10,0xFFFFFFFF,true);
            badge.setPadding(dp(7),dp(4),dp(7),dp(4));
            badge.setBackground(bg(blocked?0xFFB3402A:0xFF0E6B3C,999,0));
            heading.addView(badge,margin(-2,-2,dp(6),0,0,0));
        }
        textBlock.addView(heading,new LinearLayout.LayoutParams(-1,-2));
        textBlock.addView(text(detailText,13,blocked?0xFFB3402A:0xFF625D55,false));
        row.addView(textBlock,new LinearLayout.LayoutParams(0,-2,1));
        if(!blocked){
            row.addView(text("›",24,0xFF8C867C,false),margin(-2,-2,8,0,0,0));
            row.setOnClickListener(v->run.run());
        }else if("PUTAWAY".equals(tag)||"PICK".equals(tag))row.setOnClickListener(v->run.run());
        host.addView(row,new LinearLayout.LayoutParams(-1,-2));
        if(showDivider){
            View divider=new View(requireContext());divider.setBackgroundColor(0xFFECE2CF);
            host.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        }
    }
    private void taskBadge(LinearLayout host,String label){TextView badge=text(label,9,0xFF625D55,true);badge.setGravity(Gravity.CENTER);badge.setPadding(dp(5),dp(2),dp(5),dp(2));badge.setBackground(bg(0xFFF6F1E7,999,0));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.rightMargin=dp(4);host.addView(badge,p);}
    private String putawayBlockReason(QualityBatchEntity batch){if(isRejectRcn(batch))return REJECT_BLOCK_REASON;String zone=targetZone(batch),required="FAIL".equalsIgnoreCase(batch.getKernelQcVerdict())?"Needs HELD bin":"Needs "+programme(batch)+" "+("RCN".equals(zone)?"RCN":"FINISHED".equals(zone)?"Finished":"STAGING".equals(zone)?"Processing staging":zone)+" bin";boolean matching=false,smallEmpty=false,availableEmpty=false;for(WarehouseLocationEntity l:locations){if(!zone.equals(l.getZone())||"blocked".equalsIgnoreCase(l.getStatus())||!restrictionFits(l,programme(batch))||!readyHeldCompatible(l,batch))continue;matching=true;if(l.getCurrentBatchId()==null){if(l.getCapacityKg()<batchWeight(batch))smallEmpty=true;else availableEmpty=true;}}if(!matching)return required;if(availableEmpty)return "Eligible bin assigned to an earlier directed task";if(smallEmpty)return "Needs capacity ≥ "+fmt(batchWeight(batch))+" kg";return "Eligible bins are occupied or blocked";}
    private void renderZone(LinearLayout host,String zone){
        List<WarehouseLocationEntity> bins=new ArrayList<>();for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone()))bins.add(l);
        bins.sort(Comparator.comparing(WarehouseLocationEntity::getBay).thenComparingInt(x->numeric(x.getRack())).thenComparing(Comparator.comparingInt(WarehouseLocationEntity::getLevel).reversed()));
        LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setTag("warehouse-zone:"+zone);c.setPadding(dp(16),dp(16),dp(16),dp(16));
        if((session.getUserRole()==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER||session.getUserRole()==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.COMPLIANCE_OFFICER)&&!"HELD".equals(zone))c.setAlpha(.42f);
        int used=0;double stored=0;for(WarehouseLocationEntity l:bins)if(l.getCurrentBatchId()!=null){used++;QualityBatchEntity b=batches.get(l.getCurrentBatchId());if(b!=null)stored+=binWeight(l,b);}
        LinearLayout head=new LinearLayout(requireContext());head.setGravity(Gravity.CENTER_VERTICAL);head.addView(text(labelZone(zone),16,0xFF0E6B3C,true),new LinearLayout.LayoutParams(0,-2,1));head.addView(text(used+" of "+bins.size()+" bins · "+fmt(stored)+" kg",13,0xFF625D55,true));c.addView(head);
        TextView sub=text(zoneSubtitle(zone),13,0xFF625D55,false);c.addView(sub,margin(-1,-2,0,5,0,12));
        if(bins.isEmpty()){c.addView(text("No locations set up",13,0xFF8C867C,false));return;}
        TreeMap<String,List<WarehouseLocationEntity>> byBay=new TreeMap<>();for(WarehouseLocationEntity l:bins)byBay.computeIfAbsent(l.getBay(),k->new ArrayList<>()).add(l);
        for(Map.Entry<String,List<WarehouseLocationEntity>> bayEntry:byBay.entrySet())renderBay(c,zone,bayEntry.getKey(),bayEntry.getValue());
    }
    private String zoneSubtitle(String z){switch(z){case "RCN":return "Raw cashew in store — segregated by programme";case "STAGING":return "Work-in-progress between processing stages";case "FINISHED":return "Packed kernels awaiting dispatch";case "HELD":return "Failed or suspect lots only — never picked, never mixed";default:return "Ready lots staged for dispatch";}}
    private void renderBay(LinearLayout parent,String zone,String bay,List<WarehouseLocationEntity> items){
        Set<String> designations=new HashSet<>();double minCapacity=Double.MAX_VALUE,maxCapacity=0;for(WarehouseLocationEntity l:items){designations.add(l.getProgrammeRestriction()==null?"ANY":l.getProgrammeRestriction().toUpperCase(Locale.ROOT));minCapacity=Math.min(minCapacity,l.getCapacityKg());maxCapacity=Math.max(maxCapacity,l.getCapacityKg());}String designation=designations.size()>1?"MIXED":designations.isEmpty()||"ANY".equals(designations.iterator().next())?"EITHER PROGRAMME":designations.iterator().next();
        String capacityLabel=minCapacity<maxCapacity?fmt(minCapacity)+"–"+fmt(maxCapacity)+" kg/bin":fmt(maxCapacity)+" kg/bin";LinearLayout bayHead=new LinearLayout(requireContext());bayHead.setGravity(Gravity.CENTER_VERTICAL);bayHead.addView(text("BAY "+bay+" · "+designation,12,0xFF625D55,true),new LinearLayout.LayoutParams(0,-2,1));bayHead.addView(text(capacityLabel,12,0xFF625D55,true));parent.addView(bayHead,margin(-1,-2,0,10,0,4));
        TreeSet<String> racks=new TreeSet<>(Comparator.comparingInt(this::numeric));for(WarehouseLocationEntity l:items)racks.add(l.getRack());
        LinearLayout grid=parent;
        if(tablet){
            HorizontalScrollView scroll=new HorizontalScrollView(requireContext());scroll.setFillViewport(true);
            grid=new LinearLayout(requireContext());grid.setOrientation(LinearLayout.VERTICAL);
            grid.setMinimumWidth(dp(30+92*racks.size()));
            scroll.addView(grid,new HorizontalScrollView.LayoutParams(-2,-2));
            parent.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        }
        LinearLayout rackHeader=new LinearLayout(requireContext());rackHeader.addView(new TextView(requireContext()),new LinearLayout.LayoutParams(dp(30),dp(20)));for(String rack:racks){TextView t=text(String.format(Locale.ROOT,"%02d",numeric(rack)),12,0xFF8C867C,true);t.setGravity(Gravity.CENTER);rackHeader.addView(t,new LinearLayout.LayoutParams(0,dp(20),1));}grid.addView(rackHeader);
        TreeSet<Integer> levels=new TreeSet<>(Comparator.reverseOrder());for(WarehouseLocationEntity l:items)levels.add(l.getLevel());
        for(int level:levels){LinearLayout row=new LinearLayout(requireContext());row.setGravity(Gravity.CENTER_VERTICAL);TextView levelLabel=text("L"+level,11,0xFF8C867C,true);levelLabel.setGravity(Gravity.CENTER);row.addView(levelLabel,new LinearLayout.LayoutParams(dp(30),dp(86)));for(String rack:racks){WarehouseLocationEntity found=null;for(WarehouseLocationEntity l:items)if(l.getRack().equals(rack)&&l.getLevel()==level)found=l;View cell=found==null?new View(requireContext()):binCell(found);cell.setMinimumHeight(dp(86));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1);lp.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(cell,lp);}grid.addView(row);}
    }
    private static final class CapacityBar extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float fraction;
        private final int fillColor;
        CapacityBar(Context context,double fraction,int fillColor){
            super(context);
            this.fraction=(float)fraction;
            this.fillColor=fillColor;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);
            float width=getWidth(),height=getHeight(),radius=height/2f;
            paint.setColor(0xFFDCD5C8);
            canvas.drawRoundRect(0,0,width,height,radius,radius,paint);
            if(fraction>0){
                float end=width*fraction;
                paint.setColor(fillColor);
                float fillRadius=Math.min(radius,end/2f);
                canvas.drawRoundRect(0,0,end,height,fillRadius,fillRadius,paint);
            }
        }
    }
    private View binCell(WarehouseLocationEntity l){QualityBatchEntity b=l.getCurrentBatchId()==null?null:batches.get(l.getCurrentBatchId());LinearLayout cell=new LinearLayout(requireContext());cell.setGravity(Gravity.CENTER_VERTICAL);cell.setOrientation(LinearLayout.VERTICAL);cell.setPadding(dp(6),dp(5),dp(6),dp(4));boolean proposed=l.getCode().equals(proposedLocationCode),picked=l.getCode().equals(pickedLocationCode),empty=b==null;int fill=empty?0xFFF7F3E9:"HELD".equals(l.getZone())?0xFFF9E3DE:"ORG".equals(programme(b))?0xFFE2F0E7:0xFFF3EAD8;int border="HELD".equals(l.getZone())?0xFFB3402A:"ORG".equalsIgnoreCase(l.getProgrammeRestriction())?0xFF0E6B3C:"CONV".equalsIgnoreCase(l.getProgrammeRestriction())?0xFFC9A96B:0xFFD8CBB5;GradientDrawable cellBg=empty?indicator(fill,0xFFD8CBB5,true):bg(fill,12,border);if(selected!=null&&l.getCode().equals(selected.getCode()))cellBg.setStroke(dp(2),0xFF1C1B1A);
        else if(proposed)cellBg.setStroke(dp(2),0xFF0E6B3C,dp(4),dp(3));else if(picked)cellBg.setStroke(dp(2),0xFF1C1B1A);cell.setBackgroundTintList(null);cell.setBackground(cellBg);cell.setAlpha(1f);
        cell.setSelected(false);cell.setActivated(false);cell.setStateListAnimator(null);
        if(android.os.Build.VERSION.SDK_INT>=26)cell.setDefaultFocusHighlightEnabled(false);
        TextView code=text(shortCode(l.getCode()),10,proposed?0xFF0E6B3C:0xFF625D55,true);code.setSingleLine(true);code.setEllipsize(android.text.TextUtils.TruncateAt.END);cell.addView(code);TextView lot=text(b==null?("blocked".equalsIgnoreCase(l.getStatus())?"Blocked":"Empty"):"LOT-"+shortCellLotId(b.getBatchNumber()),11,b==null?0xFF8C867C:0xFF1C1B1A,true);lot.setSingleLine(true);lot.setEllipsize(android.text.TextUtils.TruncateAt.END);cell.addView(lot);if(b!=null){TextView grade=text(locationGradeLabel(l,b),9,"HELD — FAIL".equals(locationGradeLabel(l,b))?0xFFB3402A:0xFF625D55,true);grade.setSingleLine(true);grade.setEllipsize(android.text.TextUtils.TruncateAt.END);cell.addView(grade);WarehousePartEntity part=partsByCode.get(l.getCode());if(part!=null&&part.confirmed&&part.totalParts>1)cell.addView(text(part.partIndex+" of "+part.totalParts,9,0xff0e6b3c,true));}TextView weight=text((b==null?fmt(l.getCapacityKg()):fmt(binWeight(l,b)))+" kg",10,0xFF625D55,false);weight.setSingleLine(true);cell.addView(weight);if(b!=null){
            double fraction=l.getCapacityKg()>0?Math.max(0,Math.min(1,binWeight(l,b)/l.getCapacityKg())):0;
            int barColor="HELD".equals(l.getZone())?0xFF74301F:"ORG".equals(programme(b))?0xFF0E6B3C:0xFF806323;
            cell.addView(new CapacityBar(requireContext(),fraction,barColor),margin(-1,7,0,5,0,0));
        }
        if(proposed){TextView mark=text("PROPOSED",9,0xFFFFFFFF,true);mark.setBackground(bg(0xFF0E6B3C,99,0));mark.setPadding(dp(5),dp(2),dp(5),dp(2));cell.addView(mark);}
        cell.setOnClickListener(v->{selected=l;render();});return cell;}
    private String shortCellLotId(String value){if(value==null)return "—";String raw=value.replaceFirst("^LOT-","");String[] parts=raw.split("-");return parts.length>1?parts[parts.length-1]:raw;}
    private String shortCode(String code){String[] p=code.split("-");return p.length>=4?p[1]+"-"+p[2]+"-"+p[3]:code;}
    private void renderDetail(LinearLayout target,WarehouseLocationEntity l){
        QualityBatchEntity b=l.getCurrentBatchId()==null?null:batches.get(l.getCurrentBatchId());
        if(!tablet){
        LinearLayout header=(LinearLayout)android.view.LayoutInflater.from(requireContext()).inflate(com.afrinuts.farmos.R.layout.view_farm_detail_header,detailHeaderHost,false);LinearLayout.LayoutParams headerParams=(LinearLayout.LayoutParams)header.getLayoutParams();headerParams.height=dp(72);headerParams.bottomMargin=dp(20);headerParams.setMargins(0,headerParams.topMargin,0,headerParams.bottomMargin);header.setLayoutParams(headerParams);TextView title=header.findViewById(com.afrinuts.farmos.R.id.farmDetailTitle);title.setText("Location details");android.widget.ImageButton back=header.findViewById(com.afrinuts.farmos.R.id.farmDetailBack),edit=header.findViewById(com.afrinuts.farmos.R.id.farmDetailEdit),more=header.findViewById(com.afrinuts.farmos.R.id.farmDetailMore);back.setContentDescription("Back to Warehouse");back.setOnClickListener(v->{selected=null;render();});boolean canManage=AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles());boolean canDelete=AccessMap.canManageWarehouseLocation(session.getUserRole(),businessRoles());edit.setVisibility(canManage?View.VISIBLE:View.GONE);edit.setContentDescription("Edit location");edit.setOnClickListener(v->showSetup(l));more.setBackgroundResource(com.afrinuts.farmos.R.drawable.bg_farm_action_circle);more.setContentDescription("Location actions");more.setOnClickListener(v->{if(!canManage&&!canDelete){toast("Location actions are restricted to management");return;}showLocationActions(more,l,canManage,canDelete);});detailHeaderHost.addView(header);
        }
        if(tablet)renderTabletHeader(target,l,b);
        else {
        LinearLayout hero=card(target,0xFFFFFFFF,28,()->{});hero.setPadding(dp(22),dp(24),dp(22),dp(24));LinearLayout heroTop=new LinearLayout(requireContext());heroTop.setGravity(Gravity.CENTER_VERTICAL);ImageView icon=new ImageView(requireContext());icon.setImageResource(com.afrinuts.farmos.R.drawable.ic_warehouse);icon.setColorFilter(0xFF0E6B3C);icon.setContentDescription("Warehouse location");icon.setPadding(dp(14),dp(14),dp(14),dp(14));icon.setBackground(bg(0xFFE2F0E7,999,0));heroTop.addView(icon,new LinearLayout.LayoutParams(dp(54),dp(54)));LinearLayout heroText=new LinearLayout(requireContext());heroText.setOrientation(LinearLayout.VERTICAL);heroText.setPadding(dp(12),0,0,0);TextView code=text(l.getCode(),22,0xFF1C1B1A,true);heroText.addView(code);TextView locationPath=text(labelZone(l.getZone())+" · Bay "+l.getBay()+" · Rack "+l.getRack()+" · Level "+l.getLevel(),14,0xFF625D55,false);LinearLayout.LayoutParams pathParams=new LinearLayout.LayoutParams(-1,-2);pathParams.topMargin=dp(4);heroText.addView(locationPath,pathParams);heroTop.addView(heroText,new LinearLayout.LayoutParams(0,-2,1));hero.addView(heroTop);LinearLayout pills=new LinearLayout(requireContext());pills.setGravity(Gravity.CENTER_VERTICAL);pills.setPadding(0,dp(14),0,dp(10));pill(pills,b==null?"Empty":"Occupied",b==null?0xFFF3EAD8:0xFFE2F0E7,false);if(b!=null){String gradeLabel=locationGradeLabel(l,b);pill(pills,gradeLabel,"HELD — FAIL".equals(gradeLabel)||isRejectRcn(b)?0xFFF9E3DE:0xFFE2F0E7,false);}String designation=programmeDesignation(l);pill(pills,"Either programme".equals(designation)?"Either":designation,"ORG".equalsIgnoreCase(l.getProgrammeRestriction())?0xFFE2F0E7:0xFFF3EAD8,false);if(b==null||!Objects.equals(zoneState(l,b),locationGradeLabel(l,b)))pill(pills,zoneState(l,b),rejectInReady(l,b)||"HELD".equals(l.getZone())?0xFFF9E3DE:"FINISHED".equals(l.getZone())?0xFFE2F0E7:0xFFFFFFFF,"Ready".equals(zoneState(l,b)));hero.addView(pills);View div=new View(requireContext());div.setBackgroundColor(0xFFECE2CF);hero.addView(div,new LinearLayout.LayoutParams(-1,dp(1)));LinearLayout facts=new LinearLayout(requireContext());facts.setPadding(0,dp(14),0,0);facts.addView(fact("PROGRAMME",programmeDesignation(l)),new LinearLayout.LayoutParams(0,-2,1));facts.addView(fact("BATCH IN BIN",b==null?"None":"LOT-"+shortId(b.getBatchNumber())),new LinearLayout.LayoutParams(0,-2,1));hero.addView(facts);
        }
        LinearLayout stats=new LinearLayout(requireContext());stats.setOrientation(LinearLayout.HORIZONTAL);addStat(stats,weightLabel(l,b),fmt(b==null?0:binWeight(l,b))+" kg",true);addStat(stats,"Capacity",fmt(l.getCapacityKg())+" kg",false);int occupancy=l.getCapacityKg()<=0||b==null?0:(int)Math.round(binWeight(l,b)*100/l.getCapacityKg());addStat(stats,"Occupancy",occupancy+"%",false);target.addView(stats,margin(-1,-2,0,10,0,10));
        LinearLayout batchCard=card(target,detailCardColor(),24,()->{});batchCard.setPadding(dp(16),dp(16),dp(16),dp(16));line(batchCard,"Batch in bin",b==null?"Empty":"1 batch",17);if(b==null){value(batchCard,"Status","Empty — ready for directed putaway");}else{value(batchCard,"Batch","LOT-"+shortId(b.getBatchNumber()));
        if(tablet)value(batchCard,"Supplier",isBlank(b.getSupplierName())?"Not recorded":b.getSupplierName());
        value(batchCard,"Programme · grade",programme(b)+" · "+locationGradeLabel(l,b));value(batchCard,"Weight",fmt(binWeight(l,b))+" kg");if("RCN".equals(l.getZone())){value(batchCard,"Age in store",age(b.getProcessingDate()));value(batchCard,"Received date",date(b.getProcessingDate()));value(batchCard,"FIFO position",fifoPosition(b,"RCN"));}else if("STAGING".equals(l.getZone())){StageRecordEntity stage=latest.get(b.getId());value(batchCard,"Current stage",stage==null?"—":"Stage "+stage.getStage()+" of 9");value(batchCard,"Next stage",stage==null?"—":"Stage "+(stage.getStage()+1));value(batchCard,"Age in staging",age(b.getProcessingDate()));}else if("HELD".equals(l.getZone())){value(batchCard,"Kernel QC","FAIL");value(batchCard,"Failure reason",failureReason(b));value(batchCard,"Corrective action","See Kernel QC record");value(batchCard,"Age in quarantine",age(b.getProcessingDate()));}else{value(batchCard,"Kernel QC",b.getKernelQcVerdict()==null?"—":b.getKernelQcVerdict());value(batchCard,"Packed date",latest.get(b.getId())==null?"—":date(latest.get(b.getId()).getDate()));if("DISPATCH".equals(l.getZone())){BatchTraceabilityEntity trace=traceabilityByBatch.get(b.getId());com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=saleOfferFor(b);offer=approvedOfferFor(b);if(offer==null){value(batchCard,"Sale record","Sale record not found — do not dispatch");}else{value(batchCard,"Buyer",offer.buyerName);value(batchCard,"Sale Offer",offer.offerReference);}value(batchCard,"Dispatch date",trace!=null&&trace.getExportDate()!=null?date(trace.getExportDate()):latest.get(b.getId())==null?"—":date(latest.get(b.getId()).getDate()));}else value(batchCard,"FIFO position",fifoPosition(b,"FINISHED"));}}
        List<View> otherBinLinks=new ArrayList<>();
        WarehousePartEntity detailPart=partsByCode.get(l.getCode());
        if(b!=null&&"STAGING".equals(l.getZone())&&detailPart!=null&&detailPart.totalParts==1){
            value(batchCard,"Part",detailPart.partIndex+" of "+detailPart.totalParts);
        }
        if(b!=null&&detailPart!=null&&detailPart.confirmed&&detailPart.totalParts>1){
            value(batchCard,"Part",detailPart.partIndex+" of "+detailPart.totalParts);
            if(!partsComplete(b.getId()))value(batchCard,"Storage status","Part-confirmed");
            value(batchCard,"Batch total",fmt(batchWeight(b))+" kg");
            for(WarehousePartEntity other:partsByBatch.get(b.getId()))if(!other.id.equals(detailPart.id)){
                value(batchCard,"Other bin",other.code+" · "+other.bags+(isPacked(b)?" cartons · ":" bags · ")+fmt(other.kg)+" kg");
                TextView link=text("Open "+other.code,14,0xFF0E6B3C,true);
                link.setOnClickListener(v->{for(WarehouseLocationEntity loc:locations)if(loc.getCode().equals(other.code)){selected=loc;render();break;}});
                otherBinLinks.add(link);
            }
        }
        if(batchCard.getChildCount()>0)batchCard.removeViewAt(batchCard.getChildCount()-1);
        for(View link:otherBinLinks)batchCard.addView(link);
        if(b!=null&&AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles()))addPrintedLabels(target,l,b,detailPart);
        if(b==null&&AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles()))addEmptyRackPlate(target,l);
        LinearLayout record=card(target,detailCardColor(),24,()->{});record.setPadding(dp(16),dp(16),dp(16),dp(16));line(record,"Location record",rejectInReady(l,b)?REJECT_STATE:"HELD".equals(l.getZone())?"Held":"Ready",17);value(record,"Code",l.getCode());value(record,"Zone · bay · rack · level",labelZone(l.getZone())+" · "+l.getBay()+" · "+l.getRack()+" · "+l.getLevel());value(record,"Programme designation",programmeDesignation(l));value(record,"State",rejectInReady(l,b)?REJECT_STATE:"HELD".equals(l.getZone())?"Held":"Ready");value(record,"Capacity",fmt(l.getCapacityKg())+" kg");value(record,"Rule","One batch per bin");record.removeViewAt(record.getChildCount()-1);
        LinearLayout history=card(target,detailCardColor(),24,()->{});history.setPadding(dp(16),dp(16),dp(16),dp(16));line(history,"Movement history",movementCount(l)+" records",17);List<WarehouseMoveEntity> movesFor=historyFor(l);
        for(WarehouseMoveEntity m:movesFor){
            QualityBatchEntity mb=batches.get(m.getBatchId());
            boolean release=isSourceRelease(m)&&l.getCode().equals(m.getFromCode());
            value(history,date(m.getMovedAt())+" · "+m.getShift(),release?"Release":movementKind(m));
            if(m.getBatchId()!=0){
                String label=mb==null?"LOT-"+m.getBatchId():"LOT-"+shortId(mb.getBatchNumber());
                if(mb!=null&&!release){
                    StageRecordEntity stage=latest.get(mb.getId());
                    int cartons=stage==null?0:WarehouseConsolidation.cartons(stage);
                    boolean part=m.getReason()!=null&&(m.getReason().contains(" of ")||m.getReason().contains("Split putaway"));
                    String quantity=null;
                    if(part){
                        java.util.regex.Matcher match=java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)?) (bags|cartons) · ([\\d.,]+) kg").matcher(m.getReason());
                        if(match.find())quantity=match.group(1)+" "+match.group(2)+" · "+match.group(3)+" kg";
                    }
                    label+=" · "+(quantity!=null?quantity:(part?"lot total ":"")+fmt(batchWeight(mb))+" kg"
                            +(isPacked(mb)&&cartons>0?" / "+cartons+" cartons":""));
                }
                value(history,"Batch",label);
            }
            if(m.getFromCode()!=null&&m.getToCode()!=null)value(history,"Movement",m.getFromCode()+" → "+m.getToCode());
            value(history,"Confirmed by",m.getMovedBy());
            if(m.getReason()!=null){
                String reason=m.getReason();
                if(release&&!reason.startsWith("Staging released on ")&&!reason.startsWith("Source released on ")){
                    int count=0,index=0;
                    List<String> codes=new ArrayList<>();
                    for(WarehouseMoveEntity other:movementHistory)if(other.getBatchId()==m.getBatchId()
                            &&other.getMovedAt()==m.getMovedAt()&&Objects.equals(other.getToCode(),m.getToCode())
                            &&isSourceRelease(other))codes.add(other.getFromCode());
                    Collections.sort(codes);count=codes.size();index=codes.indexOf(m.getFromCode())+1;
                    if(count>0&&index>0&&mb!=null){
                        StageRecordEntity stage=latest.get(mb.getId());int cartons=stage==null?0:WarehouseConsolidation.cartons(stage);
                        reason="Staging released on "+(m.getToCode().startsWith("HELD-")?"Held":"Finished")
                                +" putaway · source "+index+" of "+count+" · lot total "+fmt(batchWeight(mb))+" kg"
                                +(cartons>0?" / "+cartons+" cartons":"");
                    }
                }
                value(history,"Reason",reason);
            }
        }
        if(!movesFor.isEmpty())history.removeViewAt(history.getChildCount()-1);
        LinearLayout actions=new LinearLayout(requireContext());actions.setOrientation(LinearLayout.HORIZONTAL);
        if(!tablet){
            Button backAction=button("Back to Warehouse",false);actions.addView(backAction,new LinearLayout.LayoutParams(0,dp(52),1));
            backAction.setOnClickListener(v->{selected=null;render();});
        }
        if(b!=null&&canOpenFullDetail(b)){
            Button full=button("Full detail",false);
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,dp(52),1);
            fp.leftMargin=dp(tablet?0:8);actions.addView(full,fp);
            full.setOnClickListener(v->openFullDetail(b));
        }
        if(b!=null&&disposed(b)){
            if("HELD".equals(l.getZone())&&AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())){
                Button exit=button("Confirm disposal exit",true);
                LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(0,dp(52),1);ep.leftMargin=dp(tablet?0:8);actions.addView(exit,ep);
                exit.setOnClickListener(v->showDisposalExit(b,l));
            }
        }else if(rejectInReady(l,b)){
            if(canClearReject()){
                Button clear=button("Clear location — REJECT",true);
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(52),1);cp.leftMargin=dp(tablet?0:8);actions.addView(clear,cp);
                clear.setOnClickListener(v->showClearReject(b,l));
            }
        }else if(b!=null&&("FINISHED".equals(l.getZone())||"DISPATCH".equals(l.getZone()))&&approvedOfferFor(b)==null){
            if("DISPATCH".equals(l.getZone()))actions.addView(text("Sale record not found — do not dispatch",14,0xFFB3402A,true));
        }else if(b!=null&&(("HELD".equals(l.getZone())&&AccessMap.canRecordKernelQc(session.getUserRole(),businessRoles()))||(!"HELD".equals(l.getZone())&&AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())))){
            String action="STAGING".equals(l.getZone())?(inProcess(b)?"Release to calibration":isPacked(b)?"Clear staging — lot packed":"Move batch"):
                    "RCN".equals(l.getZone())&&approvedOfferFor(b)!=null?"Pick for dispatch":
                    "RCN".equals(l.getZone())||"STAGING".equals(l.getZone())?"Move batch":"FINISHED".equals(l.getZone())?"Pick for dispatch":"HELD".equals(l.getZone())?"Re-record Kernel QC":"Confirm dispatch";
            Button primary=button(action,true);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(0,dp(52),1);ap.leftMargin=dp(tablet?0:8);actions.addView(primary,ap);
            if(tablet){primary.setSingleLine(true);androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(primary,10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
            primary.setOnClickListener(v->{if("Release to calibration".equals(action))showStagingRelease(b,l);else if("Clear staging — lot packed".equals(action)){WarehouseLocationEntity dest=strandedPackedDestination(b);if(dest!=null)offerPackedRecovery(b,dest);else toast("Packed lot is awaiting putaway");}else if("Move batch".equals(action))showMove(b,l);else if("Pick for dispatch".equals(action))showDispatchPick(b,l);else if("Confirm dispatch".equals(action))confirmDispatch(b,l);else if("Re-record Kernel QC".equals(action)){com.afrinuts.farmos.ui.quality.KernelQcDialog dialog=com.afrinuts.farmos.ui.quality.KernelQcDialog.newInstance(b.getFarmId(),b.getId());dialog.show(getParentFragmentManager(),"KernelQcDialog");}});
        }
        if(actions.getChildCount()>0)target.addView(actions,margin(-1,-2,0,12,0,16));
    }
    private String detailKind(QualityBatchEntity b){return isPacked(b)?"FINISHED":inProcess(b)?"WIP":"RCN";}
    private boolean canOpenFullDetail(QualityBatchEntity b){
        return AccessMap.canOpenScreen("InventoryDetailActivity",session.getUserRole(),businessRoles());
    }
    private void openFullDetail(QualityBatchEntity b){
        if(!canOpenFullDetail(b))return;
        android.content.Intent intent=new android.content.Intent(requireContext(),InventoryDetailActivity.class);
        intent.putExtra(InventoryDetailActivity.EXTRA_BATCH_ID,String.valueOf(b.getId()));
        intent.putExtra(InventoryDetailActivity.EXTRA_KIND,detailKind(b));
        startActivity(intent);
    }
    private void renderTabletHeader(LinearLayout target,WarehouseLocationEntity l,QualityBatchEntity b){
        LinearLayout hero=card(target,0xFFFFFFFF,24,()->{});
        int inset=narrowTablet()?4:16;hero.setPadding(dp(inset),dp(inset),dp(inset),dp(inset));
        LinearLayout top=new LinearLayout(requireContext());top.setGravity(Gravity.CENTER_VERTICAL);
        TextView code=text(l.getCode(),13,0xFF0E6B3C,true);
        top.addView(code,new LinearLayout.LayoutParams(0,-2,1));
        boolean manage=AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles());
        boolean delete=session.getUserRole()==UserEntity.UserRole.OWNER||session.getUserRole()==UserEntity.UserRole.CEO||session.getUserRole()==UserEntity.UserRole.MANAGER;
        if(manage){
            ImageButton edit=tabletAction(com.afrinuts.farmos.R.drawable.ic_farm_edit,"Edit location");
            top.addView(edit,margin(narrowTablet()?32:40,narrowTablet()?32:40,0,0,narrowTablet()?4:8,0));edit.setOnClickListener(v->showSetup(l));
        }
        if(manage||delete){
            ImageButton more=tabletAction(com.afrinuts.farmos.R.drawable.ic_farm_more,"Location actions");
            top.addView(more,margin(narrowTablet()?32:40,narrowTablet()?32:40,0,0,0,0));more.setOnClickListener(v->showLocationActions(more,l,manage,delete));
        }
        hero.addView(top);
        hero.addView(text(labelZone(l.getZone())+" · Bay "+l.getBay(),22,0xFF1C1B1A,true),margin(-1,-2,0,4,0,0));
        hero.addView(text("Rack "+l.getRack()+" · Level "+l.getLevel(),14,0xFF625D55,false),margin(-1,-2,0,4,0,0));
        LinearLayout chips=new LinearLayout(requireContext());chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.setPadding(0,dp(10),0,0);
        String designation=programmeDesignation(l);
        pill(chips,"Either programme".equals(designation)?"Either":designation,
                "ORG".equalsIgnoreCase(l.getProgrammeRestriction())?0xFFE2F0E7:0xFFF3EAD8,false);
        String state=rejectInReady(l,b)?REJECT_STATE:"HELD".equals(l.getZone())?"Held":"Ready";
        pill(chips,state.toUpperCase(Locale.ROOT),!"Ready".equals(state)?0xFFF9E3DE:0xFFFFFFFF,true);
        hero.addView(chips);
    }
    private ImageButton tabletAction(int icon,String description){
        ImageButton button=new ImageButton(requireContext());
        button.setImageResource(icon);button.setBackgroundResource(com.afrinuts.farmos.R.drawable.bg_farm_action_circle);
        button.setColorFilter(0xFF1C1B1A);button.setPadding(dp(10),dp(10),dp(10),dp(10));
        button.setContentDescription(description);return button;
    }
    private void showDisposalExit(QualityBatchEntity batch,WarehouseLocationEntity bin){
        WarehousePartEntity part=partsByCode.get(bin.getCode());
        int index=part==null?1:part.partIndex,total=part==null?DisposalExits.heldBins(locations,batch.getId()).size():part.totalParts;
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(requireContext(),"Batch · "+index+" of "+total,
                readOnly(requireContext(),shortBatchId(batch.getBatchNumber())+(part==null?"":" · "+part.bags+" cartons · "+fmt(part.kg)+" kg"))));
        form.addView(field(requireContext(),"From Held bin",readOnly(requireContext(),bin.getCode())));
        form.addView(field(requireContext(),"Destination",readOnly(requireContext(),"Dispatch / destruction")));
        form.addView(text("Confirm when this pallet leaves the bin. The disposal and finance loss remain in the audit record.",14,0xFF625D55,false));
        WarehouseSheet.show(requireActivity(),"Disposal exit",operatorSubtitle(batch),form,"Cancel","Confirm exit",dialog->{
            android.content.Context app=requireContext().getApplicationContext();
            WarehouseSupervisorOverride.authorize(requireActivity(),session,"Disposal exit",reason->{
                new Thread(()->{
                    try{DisposalExits.confirm(app,farmId,batch.getId(),bin.getCode(),session,reason);
                        if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast("Disposal pallet cleared");});
                    }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->{toast(e.getMessage());load();});}
                }).start();
            });return true;
        });
    }
    private void showStagingRelease(QualityBatchEntity batch,WarehouseLocationEntity bin){
        WarehousePartEntity part=partsByCode.get(bin.getCode());
        int index=part==null?1:part.partIndex,total=part==null?1:part.totalParts;
        double kg=part==null?batch.getWeightKg():part.kg;
        String bags=part==null?"":part.bags+" bags · ";
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(requireContext(),"Batch · "+index+" of "+total,
                readOnly(requireContext(),shortBatchId(batch.getBatchNumber())+" · "+programme(batch)+" · "+bags+fmt(kg)+" kg")));
        form.addView(field(requireContext(),"From bin",readOnly(requireContext(),bin.getCode())));
        form.addView(field(requireContext(),"Destination",readOnly(requireContext(),"Calibration infeed · Stage 2")));
        form.addView(text("This bin becomes empty and available for the next batch. Other pallets remain in their bins.",14,0xFF625D55,false));
        WarehouseSheet.show(requireActivity(),"Release to calibration",operatorSubtitle(batch),form,"Cancel","Confirm release",dialog->{
            android.content.Context app=requireContext().getApplicationContext();
            new Thread(()->{
                try{StagingReleases.release(app,farmId,batch.getId(),bin.getCode(),session);
                    if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast("Pallet released to calibration");});
                }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->{toast(e.getMessage());load();});}
            }).start();return true;
        });
    }
    private void addEmptyRackPlate(LinearLayout target,WarehouseLocationEntity bin){
        LinearLayout c=card(target,detailCardColor(),24,()->{});c.setPadding(dp(16),dp(16),dp(16),dp(16));
        line(c,"Printed labels","Rack plate only",17);value(c,"Rack plate",bin.getCode()+" · permanent, on the rack");
        c.removeViewAt(c.getChildCount()-1);
        UserEntity.UserRole role=session.getUserRole();
        if(AccessMap.canUseFab("WAREHOUSE_SETUP",role,businessRoles())||role==UserEntity.UserRole.SUPERVISOR){
            Button print=button("Reprint rack plate",false);c.addView(print,margin(-1,52,0,10,0,0));
            print.setOnClickListener(v->openRackPlate(bin));
        }
    }
    private void openRackPlate(WarehouseLocationEntity bin){
        new WarehouseMultiBinSheets(requireActivity()).rackPlate(bin,programmeDesignation(bin),()->{
            long now=System.currentTimeMillis();WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,0,bin.getCode(),bin.getCode(),"Rack plate printed or reprinted",session.getUserName(),currentShift(null),now,false);
            new Thread(()->{db.warehouseDao().addMove(move);uploadMove(move);if(isAdded())requireActivity().runOnUiThread(this::load);}).start();
        });
    }
    private void addPrintedLabels(LinearLayout target,WarehouseLocationEntity l,QualityBatchEntity b,WarehousePartEntity part){
        LinearLayout card=card(target,detailCardColor(),24,()->{});card.setPadding(dp(16),dp(16),dp(16),dp(16));
        line(card,"Printed labels",part!=null&&part.printedAt>0?"Batch label printed":"",17);
        value(card,"Rack plate",l.getCode()+" · permanent, on the rack");
        value(card,"Batch label",part==null||part.printedAt==0?"Not printed yet":part.partIndex+" of "+part.totalParts+" · "+date(part.printedAt)+" · "+part.printedShift);
        value(card,"Label contents","Batch · supplier · "+programme(b)+" · "+locationGradeLabel(l,b)+" · "+fmt(binWeight(l,b))+" kg · QR");
        card.removeViewAt(card.getChildCount()-1);
        if(!AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles()))return;
        LinearLayout row=new LinearLayout(requireContext());Button print=button("Print label",false);
        row.addView(print,new LinearLayout.LayoutParams(0,dp(52),1));
        print.setOnClickListener(v->openBinLabels(l,b,false));
        if(part!=null&&part.printedAt>0){Button again=button("Reprint label",true);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1);p.leftMargin=dp(8);row.addView(again,p);again.setOnClickListener(v->openBinLabels(l,b,true));}
        card.addView(row,margin(-1,-2,0,10,0,0));
    }
    private void openBinLabels(WarehouseLocationEntity l,QualityBatchEntity b,boolean reprint){
        List<WarehousePartEntity> existing=partsByBatch.get(b.getId());
        if(existing!=null&&!existing.isEmpty()){showLabels(b,existing,reprint,l.getCode());return;}
        new WarehouseMultiBinSheets(requireActivity()).countBags(operatorSubtitle(b),batchWeight(b),1,isPacked(b),
                isPacked(b)&&latest.get(b.getId())!=null?WarehouseConsolidation.cartons(latest.get(b.getId())):0,count->new Thread(()->{
            WarehousePartEntity p=new WarehousePartEntity(UUID.randomUUID().toString(),farmId,b.getId(),l.getCode(),1,1,count,batchWeight(b),true,System.currentTimeMillis(),session.getUserName(),currentShift(b),l.getCode(),"Existing location",0,null,null);
            try{db.runInTransaction(()->{if(!db.warehouseDao().batchParts(farmId,b.getId()).isEmpty())throw new IllegalStateException();db.warehouseDao().insertPart(p);});uploadPart(farmId,p);
                if(isAdded())requireActivity().runOnUiThread(()->{showLabels(b,Collections.singletonList(p),false,l.getCode());load();});
            }catch(Exception e){toast("Location changed. Refresh and try again.");}
        }).start());
    }
    private GradientDrawable indicator(int fill,int stroke,boolean dashed){GradientDrawable shape=new GradientDrawable();shape.setColor(fill);shape.setCornerRadius(dp(5));if(dashed)shape.setStroke(dp(2),stroke,dp(4),dp(3));else shape.setStroke(dp(2),stroke);return shape;}
    private void pill(LinearLayout host,String label,int color,boolean outline){if(label==null||label.trim().isEmpty())return;int fg=color==0xFFF9E3DE?0xFFB3402A:color==0xFFF7F3E9||color==0xFFFFFFFF?0xFF403C36:0xFF0E6B3C;TextView t=text(label,12,fg,true);if("Occupied".equals(label)){android.text.SpannableString occupied=new android.text.SpannableString("●  "+label);occupied.setSpan(new android.text.style.ForegroundColorSpan(0xFF0E6B3C),0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);occupied.setSpan(new android.text.style.RelativeSizeSpan(1.0f),0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);t.setText(occupied);}t.setGravity(Gravity.CENTER);t.setPadding(dp(12),0,dp(12),0);t.setBackground(bg(color,999,outline?0xFFE8DDC9:0));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(34));p.rightMargin=dp(8);host.addView(t,p);}
    private View fact(String label,String value){LinearLayout box=new LinearLayout(requireContext());box.setOrientation(LinearLayout.VERTICAL);box.addView(text(label,11,0xFF625D55,true));box.addView(text(value,16,0xFF1C1B1A,true));return box;}
    private boolean narrowTablet(){return tablet&&getResources().getConfiguration().screenWidthDp*0.42f<310;}
    private int detailCardColor(){return tablet?0xFFF2EDE4:0xFFFFFFFF;}
    private void addStat(LinearLayout host,String label,String value,boolean green){LinearLayout box=new LinearLayout(requireContext());box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(narrowTablet()?4:tablet?6:12),dp(14),dp(narrowTablet()?3:tablet?4:8),dp(14));box.setBackground(bg(green?0xFF0E6B3C:detailCardColor(),22,tablet?0:0xFFECE2CF));TextView statLabel=text(label,narrowTablet()?11:13,green?0xFFDDEFE4:0xFF625D55,true);
        if(narrowTablet()){statLabel.setSingleLine(true);statLabel.setHorizontallyScrolling(false);androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(statLabel,8,11,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
        box.addView(statLabel);TextView v=text(value,narrowTablet()?17:23,green?0xFFFFFFFF:0xFF1C1B1A,true);int suffix=value.endsWith(" kg")?value.length()-2:value.endsWith("%")?value.length()-1:-1;if(tablet){v.setSingleLine(true);v.setHorizontallyScrolling(false);androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(v,8,narrowTablet()?17:23,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
        if(suffix>=0){android.text.SpannableString styled=new android.text.SpannableString(value);styled.setSpan(new android.text.style.RelativeSizeSpan(.68f),suffix,value.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);styled.setSpan(new android.text.style.StyleSpan(Typeface.NORMAL),suffix,value.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);v.setText(styled);}LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(-1,-2);vp.topMargin=dp(7);box.addView(v,vp);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(120),1);p.setMargins(dp(2),0,dp(2),0);host.addView(box,p);}
    private String weightLabel(WarehouseLocationEntity l,QualityBatchEntity b){if("HELD".equals(l.getZone()))return "Held weight";if("FINISHED".equals(l.getZone())||"DISPATCH".equals(l.getZone()))return "Packed weight";return "Weight";}
    private String programmeDesignation(WarehouseLocationEntity l){return "ANY".equalsIgnoreCase(l.getProgrammeRestriction())?"Either programme":l.getProgrammeRestriction();}
    private String movementKind(WarehouseMoveEntity m){String labelReason=m.getReason()==null?"":m.getReason().toLowerCase(Locale.ROOT);if(labelReason.startsWith("disposal exit"))return "Disposal exit";if(labelReason.startsWith("released to calibration"))return "Release";if(labelReason.startsWith("rack plate"))return "Rack plate";if(labelReason.startsWith("label reprint"))return "Label reprint";if(labelReason.startsWith("label print"))return "Label print";if(m.getFromCode()!=null&&m.getToCode()==null)return m.getFromCode().startsWith("DSP-")?"Dispatch":"Clear location";if(m.getFromCode()==null)return "Putaway";String r=m.getReason()==null?"":m.getReason().toLowerCase(Locale.ROOT);if(r.contains("pick"))return "Pick";if(r.contains("dispatch"))return "Dispatch";return "Move";}
    private String zoneState(WarehouseLocationEntity l,QualityBatchEntity b){if(rejectInReady(l,b))return REJECT_STATE;if("HELD".equals(l.getZone()))return b==null?"Held":"HELD — FAIL";if("FINISHED".equals(l.getZone()))return b==null?"Ready":"QC PASS";if("STAGING".equals(l.getZone()))return b==null?"Ready":"Stage "+(latest.get(b.getId())==null?"1":latest.get(b.getId()).getStage())+" of 9";return "Ready";}
    private String age(long time){long days=Math.max(0,(System.currentTimeMillis()-time)/86400000L);return days==0?"Today":days+" days";}
    private String date(long time){return new java.text.SimpleDateFormat("d MMM yyyy",Locale.getDefault()).format(new Date(time));}
    private String fifoPosition(QualityBatchEntity batch,String zone){
        if(isRejectRcn(batch))return "Not in FIFO — REJECT";
        List<QualityBatchEntity> q=fifoQueue(!"RCN".equals(zone));
        for(int i=0;i<q.size();i++)if(q.get(i).getId()==batch.getId())return (i+1)+" of "+q.size()+("RCN".equals(zone)&&i==0?" — next to the line":"");
        return "—";
    }
    private boolean isSourceRelease(WarehouseMoveEntity m){
        if(m.getFromCode()==null||m.getToCode()==null)return false;
        String reason=m.getReason()==null?"":m.getReason();
        return reason.startsWith("Staging released on ")||reason.startsWith("Source released on ")
                ||reason.startsWith("Packed split putaway completed")
                ||(m.getFromCode().startsWith("STG-")&&(m.getToCode().startsWith("FIN-")||m.getToCode().startsWith("HELD-")));
    }
    private List<WarehouseMoveEntity> historyFor(WarehouseLocationEntity l){
        List<WarehouseMoveEntity> result=new ArrayList<>();
        Set<String> legacyDestinations=new HashSet<>();
        for(WarehouseMoveEntity m:movementHistory){
            boolean from=l.getCode().equals(m.getFromCode()),to=l.getCode().equals(m.getToCode());
            if(!from&&!to)continue;
            if(isSourceRelease(m)&&to&&!from){
                if(m.getReason()!=null&&m.getReason().startsWith("Packed split putaway completed"))continue;
                // Older consolidations have only source records. Present one destination entry.
                if(m.getReason()!=null&&!m.getReason().startsWith("Staging released on ")
                        &&!m.getReason().startsWith("Source released on ")){
                    String key=m.getBatchId()+":"+m.getToCode()+":"+m.getMovedAt();
                    if(legacyDestinations.add(key))result.add(new WarehouseMoveEntity(m.getId(),farmId,m.getBatchId(),
                            null,m.getToCode(),"Directed bin accepted".equals(m.getReason())
                                    ?"Directed putaway — proposed bin accepted (no override)":m.getReason(),
                            m.getMovedBy(),m.getShift(),m.getMovedAt(),m.isSynced()));
                }
                continue;
            }
            result.add(m);
        }
        result.sort(Comparator.comparingLong(WarehouseMoveEntity::getMovedAt).reversed());
        return result;
    }
    private int movementCount(WarehouseLocationEntity l){return historyFor(l).size();}

    private boolean partsComplete(long batchId){
        List<WarehousePartEntity> ps=partsByBatch.get(batchId);
        if(ps==null||ps.isEmpty())return false;
        for(WarehousePartEntity p:ps)if(!p.confirmed)return false;
        return ps.size()==ps.get(0).totalParts;
    }
    private double binWeight(WarehouseLocationEntity l,QualityBatchEntity b){
        WarehousePartEntity p=partsByCode.get(l.getCode());
        if(p!=null&&p.batchId==b.getId()&&p.confirmed)return p.kg;
        if(isPacked(b)&&"STAGING".equals(l.getZone())){
            List<WarehousePartEntity> plan=partsByBatch.get(b.getId());
            if(plan!=null&&!partsComplete(b.getId())){
                double remaining=batchWeight(b);for(WarehousePartEntity part:plan)if(part.confirmed)remaining-=part.kg;
                int sources=0;for(WarehouseLocationEntity bin:locations)
                    if("STAGING".equals(bin.getZone())&&Objects.equals(bin.getCurrentBatchId(),b.getId()))sources++;
                if(sources>0)return Math.max(0,remaining)/sources;
            }
        }
        return batchWeight(b);
    }
    private List<WarehouseLocationEntity> splitCandidates(QualityBatchEntity b){
        List<WarehouseLocationEntity> out=new ArrayList<>();String zone=targetZone(b);
        if(zone==null||isRejectRcn(b))return out;
        for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone())&&l.getCurrentBatchId()==null
                &&!partsByCode.containsKey(l.getCode())&&!"blocked".equalsIgnoreCase(l.getStatus())
                &&!processingReserved(l.getCode())&&l.getCapacityKg()>0&&restrictionFits(l,programme(b))&&readyHeldCompatible(l,b))out.add(l);
        return out;
    }
    private boolean canSplit(QualityBatchEntity b){
        if(inProcess(b)||awaitingIntakeQc(b)||awaitingKernelQc(b)||isRejectRcn(b))return false;
        List<WarehouseLocationEntity> bins=splitCandidates(b);
        return bins.size()>1&&bins.stream().mapToDouble(WarehouseLocationEntity::getCapacityKg).sum()+0.000001>=batchWeight(b);
    }
    private String operatorSubtitle(QualityBatchEntity b){return session.getUserName()+" · "+currentShift(b);}
    private void openSplitPart(QualityBatchEntity b,String code,int index,int total){
        if(disposed(b)||inProcess(b)||awaitingIntakeQc(b)||awaitingKernelQc(b))return;
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        String route=(isPacked(b)?"Packing area":"Intake")+" → "+code+" · "+index+" of "+total;
        if(recordedUnits(b)>0&&!isPacked(b)){
            showSplitProposal(b,recordedUnits(b));return;
        }
        new WarehouseMultiBinSheets(requireActivity()).countBags(operatorSubtitle(b)+" · "+route,
                batchWeight(b),2,isPacked(b),isPacked(b)&&latest.get(b.getId())!=null?
                    WarehouseConsolidation.cartons(latest.get(b.getId())):0,
                bags->showSplitProposal(b,bags));
    }
    private void openSplit(QualityBatchEntity b){
        if(disposed(b)){toast("Disposed lot — no putaway allowed.");return;}
        if(inProcess(b)){toast("This lot is in process. Release staging pallets from Location details.");return;}
        if(awaitingIntakeQc(b)){toast("Awaiting intake QC");return;}
        if(awaitingKernelQc(b)){toast("Awaiting Kernel QC");return;}
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        WarehouseMultiBinSheets sheets=new WarehouseMultiBinSheets(requireActivity());
        sheets.countBags(operatorSubtitle(b),batchWeight(b),2,isPacked(b),
                isPacked(b)&&latest.get(b.getId())!=null?WarehouseConsolidation.cartons(latest.get(b.getId())):0,
                bags->showSplitProposal(b,bags));
    }
    private void showSplitProposal(QualityBatchEntity b,int bags){
        List<WarehouseLocationEntity> candidates=splitCandidates(b);
        List<WarehouseSplitPlanner.Part> proposed=WarehouseSplitPlanner.allocate(candidates,bags,batchWeight(b));
        if(proposed.size()<2){toast("No eligible split can hold the counted packages");return;}
        List<List<WarehouseSplitPlanner.Part>> alternatives=new ArrayList<>();
        if(proposed.size()==2){
            Set<String> seen=new HashSet<>();seen.add(pairKey(proposed));
            for(int i=0;i<candidates.size();i++)for(int j=i+1;j<candidates.size();j++){
                List<WarehouseSplitPlanner.Part> pair=WarehouseSplitPlanner.allocate(Arrays.asList(candidates.get(i),candidates.get(j)),bags,batchWeight(b));
                if(pair.size()==2&&seen.add(pairKey(pair)))alternatives.add(pair);
            }
        }
        new WarehouseMultiBinSheets(requireActivity()).split(operatorSubtitle(b),shortBatchId(b.getBatchNumber()),programme(b),mainGrade(b),
                bags,batchWeight(b),isPacked(b),proposed,alternatives,(parts,reason)->saveSplitPlan(b,parts,reason));
    }
    private String pairKey(List<WarehouseSplitPlanner.Part> parts){
        List<String> codes=new ArrayList<>();for(WarehouseSplitPlanner.Part p:parts)codes.add(p.bin.getCode());Collections.sort(codes);return String.join("+",codes);
    }
    private static void uploadPart(long farmId,WarehousePartEntity part){
        try{Map<String,Object> m=new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(part),new com.google.gson.reflect.TypeToken<Map<String,Object>>(){}.getType());
            FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId)).collection("warehouse_parts").document(part.id).set(m);
        }catch(Exception ignored){}
    }
    private void saveSplitPlan(QualityBatchEntity b,List<WarehouseSplitPlanner.Part> proposed,String reason){
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper()){new Thread(()->saveSplitPlan(b,proposed,reason)).start();return;}
        String who=session.getUserName(),shift=currentShift(b);long now=System.currentTimeMillis();
        List<WarehousePartEntity> saved=new ArrayList<>();List<String> removedIds=new ArrayList<>();List<WarehouseMoveEntity> audit=new ArrayList<>();
        try{
            db.runInTransaction(()->{
                List<WarehousePartEntity> old=db.warehouseDao().batchParts(farmId,b.getId());
                if(!old.isEmpty()){
                    boolean replaceUnconfirmed=invalidUnconfirmedPlan(b,old);
                    if(!isPacked(b)&&!replaceUnconfirmed)throw new IllegalStateException();
                    for(WarehousePartEntity part:old){
                        if(replaceUnconfirmed)continue;
                        WarehouseLocationEntity source=db.warehouseDao().location(part.code);
                        if(!part.confirmed||source==null||!"STAGING".equals(source.getZone())
                                ||!Objects.equals(source.getCurrentBatchId(),b.getId()))throw new IllegalStateException();
                    }
                    for(WarehousePartEntity part:old)removedIds.add(part.id);
                    db.warehouseDao().deleteParts(farmId,b.getId());
                }
                for(int i=0;i<proposed.size();i++){
                    WarehouseSplitPlanner.Part p=proposed.get(i);WarehouseLocationEntity bin=db.warehouseDao().location(p.bin.getCode());
                    if(bin==null||db.processingPickDao().reserved(farmId).contains(bin.getCode())||bin.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(bin.getStatus())
                            ||db.processingPickDao().reserved(farmId).contains(bin.getCode())
                        ||!Objects.equals(targetZone(db.qualityBatchDao().getBatchById(b.getId())),bin.getZone())||!restrictionFits(bin,programme(b))||bin.getCapacityKg()+0.000001<p.kg)
                        throw new IllegalStateException();
                    WarehousePartEntity part=new WarehousePartEntity(UUID.randomUUID().toString(),farmId,b.getId(),bin.getCode(),i+1,proposed.size(),
                            p.bags,p.kg,false,0,null,shift,bin.getCode(),reason,0,null,null);
                    db.warehouseDao().insertPart(part);saved.add(part);
                    WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,b.getId(),null,bin.getCode(),
                            "Split proposal · "+(i+1)+" of "+proposed.size()+" · "+reason,who,shift,now,false);
                    db.warehouseDao().addMove(move);audit.add(move);
                }
            });
        }catch(Exception e){toast("A proposed bin changed. Refresh and try again.");load();return;}
        for(String id:removedIds)try{
            FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId))
                .collection("warehouse_parts").document(id).delete();
        }catch(Exception ignored){}
        for(WarehousePartEntity p:saved)uploadPart(farmId,p);for(WarehouseMoveEntity m:audit)uploadMove(m);
        load();toast("Split planned — confirm each bin in Today’s tasks");
    }
    private void confirmPartialPlan(QualityBatchEntity b,List<WarehouseSplitPlanner.Part> plan,int index){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        WarehouseSplitPlanner.Part p=plan.get(index);if(p.bin==null)return;
        WarehousePartEntity selectedPart=new WarehousePartEntity(UUID.randomUUID().toString(),farmId,b.getId(),p.bin.getCode(),
                index+1,plan.size(),p.bags,p.kg,false,0,null,currentShift(b),p.bin.getCode(),"Directed split",0,null,null);
        new WarehouseMultiBinSheets(requireActivity()).confirmPart(operatorSubtitle(b),
                shortBatchId(b.getBatchNumber())+" · "+programme(b)+" · "+p.bin.getCode(),selectedPart,p.bin,isPacked(b),
                reason->new Thread(()->{
                    if(!WarehouseSupervisorOverride.valid(session,reason))return;
                    List<WarehousePartEntity> created=new ArrayList<>(),removed=new ArrayList<>();
                    try{
                        db.runInTransaction(()->{
                            List<WarehousePartEntity> old=db.warehouseDao().batchParts(farmId,b.getId());
                            if(!old.isEmpty()){
                                if(!invalidUnconfirmedPlan(b,old))throw new IllegalStateException();
                                removed.addAll(old);db.warehouseDao().deleteParts(farmId,b.getId());
                            }
                            for(int i=0;i<plan.size();i++){
                                WarehouseSplitPlanner.Part x=plan.get(i);
                                String code=x.bin==null?"PENDING-"+b.getId()+"-"+(i+1):x.bin.getCode();
                                if(x.bin!=null){
                                    WarehouseLocationEntity fresh=db.warehouseDao().location(code);
                                    if(fresh==null||fresh.getCurrentBatchId()!=null||!restrictionFits(fresh,programme(b))
                                            ||fresh.getCapacityKg()+0.000001<x.kg)throw new IllegalStateException();
                                }
                                WarehousePartEntity part=i==index?selectedPart:new WarehousePartEntity(UUID.randomUUID().toString(),farmId,b.getId(),code,
                                        i+1,plan.size(),x.bags,x.kg,false,0,null,currentShift(b),x.bin==null?null:code,"Directed split",0,null,null);
                                db.warehouseDao().insertPart(part);created.add(part);
                            }
                        });
                        for(WarehousePartEntity old:removed)FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId)).collection("warehouse_parts").document(old.id).delete();
                        for(WarehousePartEntity part:created)uploadPart(farmId,part);
                        storePart(b,selectedPart,reason);
                    }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->{toast("Bins changed. Refresh and retry.");load();});}
                }).start());
    }
    private void confirmPendingPart(QualityBatchEntity b,WarehousePartEntity p,WarehouseLocationEntity dest){
        if(dest==null||!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        WarehousePartEntity proposed=new WarehousePartEntity(p.id,farmId,b.getId(),dest.getCode(),p.partIndex,p.totalParts,
                p.bags,p.kg,false,0,null,p.shift,dest.getCode(),p.reason,0,null,null);
        new WarehouseMultiBinSheets(requireActivity()).confirmPart(operatorSubtitle(b),
                shortBatchId(b.getBatchNumber())+" · "+programme(b)+" · "+dest.getCode(),proposed,dest,isPacked(b),
                reason->new Thread(()->{
                    if(!WarehouseSupervisorOverride.valid(session,reason))return;
                    try{
                        db.runInTransaction(()->{
                            WarehouseLocationEntity bin=db.warehouseDao().location(dest.getCode());
                            if(bin==null||bin.getCurrentBatchId()!=null||!restrictionFits(bin,programme(b))
                                    ||bin.getCapacityKg()+0.000001<p.kg)throw new IllegalStateException();
                            for(WarehousePartEntity x:db.warehouseDao().batchParts(farmId,b.getId()))
                                if(x.id.equals(p.id)&&!x.confirmed&&x.code.startsWith("PENDING-")){
                                    x.code=dest.getCode();x.proposal=x.code;db.warehouseDao().putPart(x);return;
                                }
                            throw new IllegalStateException();
                        });
                        uploadPart(farmId,proposed);storePart(b,proposed,reason);
                    }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->{toast("Bin changed. Refresh and retry.");load();});}
                }).start());
    }
    private void confirmPart(QualityBatchEntity b,WarehousePartEntity next){
        if(next==null||next.confirmed)return;
        WarehouseLocationEntity bin=null;for(WarehouseLocationEntity l:locations)if(l.getCode().equals(next.code))bin=l;
        if(bin==null){toast("Planned bin not found");return;}
        final WarehousePartEntity part=next;
        new WarehouseMultiBinSheets(requireActivity()).confirmPart(operatorSubtitle(b),
                (isPacked(b)?"Packing area":"Intake")+" → "+bin.getCode()+" · "+shortBatchId(b.getBatchNumber())+" · "+programme(b)+" · "+part.bags+(isPacked(b)?" cartons · ":" bags · ")+fmt(part.kg)+" kg",part,bin,isPacked(b),reason->storePart(b,part,reason));
    }
    private void storePart(QualityBatchEntity b,WarehousePartEntity part,String reason){
        if(!WarehouseSupervisorOverride.valid(session,reason))return;
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper()){new Thread(()->storePart(b,part,reason)).start();return;}
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        long now=System.currentTimeMillis();String who=session.getUserName(),shift=currentShift(b);
        List<WarehouseMoveEntity> sources=new ArrayList<>();List<String> released=new ArrayList<>();
        WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,b.getId(),null,part.code,
                "Split putaway · "+part.partIndex+" of "+part.totalParts+" · "+part.bags+(isPacked(b)?" cartons · ":" bags · ")+fmt(part.kg)+" kg · "+part.reason+" · "+reason,who,shift,now,false);
        try{
            db.runInTransaction(()->{
                WarehousePartEntity fresh=null;List<WarehousePartEntity> all=db.warehouseDao().batchParts(farmId,b.getId());
                for(WarehousePartEntity p:all)if(p.id.equals(part.id))fresh=p;
                WarehouseLocationEntity bin=db.warehouseDao().location(part.code);
                QualityBatchEntity current=db.qualityBatchDao().getBatchById(b.getId());
                if(current==null||DisposalExits.isDisposed(db,b.getId())||awaitingKernelQc(current)||fresh==null||fresh.confirmed||bin==null||bin.getCapacityKg()+0.000001<fresh.kg||!restrictionFits(bin,programme(b))
                        ||!Objects.equals(targetZone(current),bin.getZone())||db.warehouseDao().claimPart(part.code,b.getId(),now)!=1)throw new IllegalStateException();
                fresh.confirmed=true;fresh.confirmedAt=now;fresh.confirmedBy=who;fresh.shift=shift;db.warehouseDao().putPart(fresh);
                boolean complete=true;for(WarehousePartEntity p:all)if(!p.id.equals(part.id)&&!p.confirmed)complete=false;
                if(complete){
                    if(isPacked(b))for(WarehouseLocationEntity source:db.warehouseDao().locations(farmId))
                        if("STAGING".equals(source.getZone())&&Objects.equals(source.getCurrentBatchId(),b.getId())){
                            if(db.warehouseDao().releaseBatch(source.getCode(),b.getId(),now)!=1)throw new IllegalStateException();
                            released.add(source.getCode());
                            WarehouseMoveEntity audit=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,b.getId(),
                                source.getCode(),all.get(0).code,"Staging released on "+("HELD".equals(bin.getZone())?"Held":"Finished")
                                        +" split putaway · lot total "+fmt(batchWeight(b))+" kg / "+all.stream().mapToInt(p->p.bags).sum()+" cartons",who,shift,now,false);
                            db.warehouseDao().addMove(audit);sources.add(audit);
                        }
                    QualityBatchEntity batch=db.qualityBatchDao().getBatchById(b.getId());batch.setLocationCode(all.get(0).code);batch.setUpdatedAt(now);batch.setSynced(false);db.qualityBatchDao().update(batch);
                }
                db.warehouseDao().addMove(move);
            });
        }catch(Exception e){toast("The planned bin changed. Refresh and try again.");load();return;}
        part.confirmed=true;part.confirmedAt=now;part.confirmedBy=who;part.shift=shift;uploadPart(farmId,part);
        uploadLocation(db.warehouseDao().location(part.code));uploadMove(move);
        for(String code:released)uploadLocation(db.warehouseDao().location(code));
        for(WarehouseMoveEntity audit:sources)uploadMove(audit);
        QualityBatchEntity updated=db.qualityBatchDao().getBatchById(b.getId());syncBatchLocation(updated);
        List<WarehousePartEntity> all=db.warehouseDao().batchParts(farmId,b.getId());boolean complete=true;
        for(WarehousePartEntity p:all)if(!p.confirmed)complete=false;
        load();toast(complete?"All bins stored":"Part confirmed — remaining bins pending");
        if(isAdded())requireActivity().runOnUiThread(()->showLabels(updated,all,false,part.code));
    }
    private void showLabels(QualityBatchEntity b,List<WarehousePartEntity> parts,boolean reprint){showLabels(b,parts,reprint,null);}
    private void showLabels(QualityBatchEntity b,List<WarehousePartEntity> parts,boolean reprint,String focus){
        Map<String,WarehouseLocationEntity> bins=new HashMap<>();for(WarehouseLocationEntity l:locations)bins.put(l.getCode(),l);
        for(WarehousePartEntity p:parts)if(!bins.containsKey(p.code))return;
        QualityBatchEntity display=batches.getOrDefault(b.getId(),b);
        String supplier=display.getSupplierCooperativeName();if(isBlank(supplier))supplier=display.getSupplierName();
        new WarehouseMultiBinSheets(requireActivity()).labels(operatorSubtitle(b),b,parts,bins,programme(b),mainGrade(b),supplier,failureReason(b),isPacked(b),reprint,focus,(part,snapshot,again)->{
            long now=System.currentTimeMillis();String who=session.getUserName(),shift=currentShift(b);
            new Thread(()->{
                WarehousePartEntity fresh=null;for(WarehousePartEntity p:db.warehouseDao().batchParts(farmId,b.getId()))if(p.id.equals(part.id))fresh=p;
                if(fresh==null)return;
                fresh.printedAt=now;fresh.printedShift=shift;fresh.labelSnapshot=snapshot;db.warehouseDao().putPart(fresh);uploadPart(farmId,fresh);
                WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,b.getId(),part.code,part.code,
                        (again?"Label reprinted":"Label printed")+" · "+part.partIndex+" of "+part.totalParts,who,shift,now,false);
                db.warehouseDao().addMove(move);uploadMove(move);
                if(isAdded())requireActivity().runOnUiThread(this::load);
            }).start();
        });
    }

    private void choosePutaway(){List<QualityBatchEntity> waiting=unlocatedBatches();if(waiting.isEmpty()){toast("No unlocated lots");return;}proposePutaway(waiting.get(0),firstAvailableProposal(waiting.get(0),Collections.emptySet()));}
    private void openPendingPutaway(){String id=pendingPutawayId;pendingPutawayId=null;if(id==null)return;QualityBatchEntity b=null;try{b=batches.get(Long.parseLong(id));}catch(NumberFormatException ignored){}if(b==null)for(QualityBatchEntity candidate:batches.values())if(id.equals(candidate.getBatchNumber())){b=candidate;break;}if(b!=null){WarehouseLocationEntity proposal=firstAvailableProposal(b,Collections.emptySet());if(proposal==null&&canSplit(b))openSplit(b);else proposePutaway(b,proposal);}}
    private Map<QualityBatchEntity,WarehouseLocationEntity> allocatePutawayProposals(){Map<QualityBatchEntity,WarehouseLocationEntity> allocated=new LinkedHashMap<>();Set<String> reserved=new HashSet<>();for(QualityBatchEntity batch:unlocatedBatches()){WarehouseLocationEntity proposal=firstAvailableProposal(batch,reserved);allocated.put(batch,proposal);if(proposal!=null)reserved.add(proposal.getCode());}return allocated;}
    private WarehouseLocationEntity firstAvailableProposal(QualityBatchEntity batch,Set<String> reserved){if(inProcess(batch)||awaitingIntakeQc(batch)||awaitingKernelQc(batch)||isRejectRcn(batch))return null;for(WarehouseLocationEntity candidate:eligible(batch,targetZone(batch),programme(batch)))if(!reserved.contains(candidate.getCode()))return candidate;return null;}
    private void proposePutaway(QualityBatchEntity b){proposePutaway(b,firstAvailableProposal(b,Collections.emptySet()));}
    private void proposePutaway(QualityBatchEntity b,WarehouseLocationEntity assignedProposal){
        if(disposed(b)){toast("Disposed lot — no putaway allowed.");return;}
        if(inProcess(b)){toast("This lot is in process. Release staging pallets from Location details.");return;}
        if(awaitingIntakeQc(b)){toast("Awaiting intake QC");return;}
        if(awaitingKernelQc(b)){toast("Awaiting Kernel QC");return;}
        if(isRejectRcn(b)){toast(REJECT_BLOCK_REASON);return;}
        String zone=targetZone(b),prog=programme(b),state="HELD".equals(zone)?"Held":"Ready";
        List<WarehouseLocationEntity> eligible=eligible(b,zone,prog);if(assignedProposal==null){toast("No eligible bin — set up a "+labelZone(zone)+" location");return;}WarehouseLocationEntity proposal=null;for(WarehouseLocationEntity candidate:eligible)if(candidate.getCode().equals(assignedProposal.getCode())){proposal=candidate;break;}if(proposal==null){toast("That proposal is no longer eligible. Refresh Warehouse and try again.");return;}List<WarehouseLocationEntity> alternatives=new ArrayList<>();for(WarehouseLocationEntity l:eligible)if(!l.getCode().equals(proposal.getCode()))alternatives.add(l);
        final WarehouseLocationEntity selectedProposal=proposal;Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);form.addView(field(c,"Batch to store",batchSummaryField(c,b,prog,mainGrade(b),batchWeight(b))));
        LinearLayout proposed=new LinearLayout(c);proposed.setOrientation(LinearLayout.VERTICAL);proposed.setPadding(dp(16),dp(14),dp(16),dp(14));proposed.setBackground(bg(0xFFE2F0E7,20,0));proposed.addView(text("PROPOSED BIN",13,0xFF0E6B3C,true));TextView code=text(proposal.getCode(),23,0xFF1C1B1A,true);proposed.addView(code);String reasonLine="HELD".equals(zone)?"Held / quarantine · Held only · empty. Reserved for a failed lot.":labelZone(zone)+" · Bay "+proposal.getBay()+" · Rack "+proposal.getRack()+" · Level "+proposal.getLevel()+" — "+prog+" bay, "+state+", empty. Nearest eligible bin.";proposed.addView(text(reasonLine,14,0xFF244331,false));View bar=WarehouseMultiBinSheets.capacityBar(c,batchWeight(b)/proposal.getCapacityKg());proposed.addView(bar,new LinearLayout.LayoutParams(-1,dp(8)));proposed.addView(text(fmt(batchWeight(b))+" of "+fmt(proposal.getCapacityKg())+" kg",14,0xFF1C1B1A,true));form.addView(proposed,margin(-1,-2,0,14,0,14));
        String[] labels=new String[alternatives.size()+1];labels[0]="No override — use "+proposal.getCode();for(int i=0;i<alternatives.size();i++)labels[i+1]=alternatives.get(i).getCode()+" · "+programmeDesignation(alternatives.get(i))+" · "+state+" · empty";
        TextInputLayout overrideField=dropdownInput(c,labels);MaterialAutoCompleteTextView override=(MaterialAutoCompleteTextView)overrideField.getEditText();form.addView(field(c,"Override bin",overrideField));EditText reason=sheetInput(c,"Why not the proposed bin?",false);reason.setMinHeight(dp(82));reason.setGravity(Gravity.TOP|Gravity.START);reason.setSingleLine(false);View reasonField=field(c,"Reason (required if overriding)",reason);form.addView(reasonField);reasonField.setVisibility(View.GONE);override.setOnItemClickListener((parent,view,pos,id)->reasonField.setVisibility(pos==0?View.GONE:View.VISIBLE));
        String hintText="HELD".equals(zone)?"Only empty Held / quarantine bins are eligible for a Held lot. Ready bins never appear. An override and its reason are written to the audit trail.":"Only empty "+prog+" "+state+" bins are eligible. "+("HELD".equals(zone)?"Held lots stay in quarantine.":"Held bins, occupied bins and other programmes never appear.")+" An override and its reason are written to the audit trail.";TextView hint=text(hintText,13,0xFF8C867C,false);form.addView(hint,margin(-1,-2,0,10,0,0));
        WarehouseSupervisorOverride.Gate gate=new WarehouseSupervisorOverride.Gate(requireActivity(),session,form);
        markMapLocation(selectedProposal.getCode(),true);
        android.app.Dialog sheet=WarehouseSheet.show(requireActivity(),"Directed putaway",session.getUserName()+" · "+currentShift(b),form,"Cancel","Confirm putaway",dialog->{
            int pos=labelsIndex(override,labels);String why=reason.getText().toString().trim();
            if(pos>0&&why.isEmpty()){reason.setError("A reason is required for an override");return false;}
            String audit=gate.apply(pos==0?"Directed putaway — proposed bin accepted (no override)":why);
            if(audit==null)return false;
            WarehouseLocationEntity dest=pos==0?selectedProposal:alternatives.get(pos-1);
            moveBatchAuthorized(b,null,dest,audit);return true;
        },gate::bind);
        sheet.setOnDismissListener(d->clearMapMarks());
    }
    private View batchSummaryField(Context c,QualityBatchEntity b,String programme,String grade,double weight){LinearLayout box=new LinearLayout(c);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(14),dp(9),dp(14),dp(9));box.setBackground(bg(0xFFF6F1E7,16,0xFFE8DDC9));String full=b.getBatchNumber()==null?"LOT-"+b.getId():b.getBatchNumber();box.addView(text(shortBatchId(full)+" · "+programme+" · "+grade+" · "+fmt(weight)+" kg",15,0xFF1C1B1A,false));TextView fullId=text(full,11,0xFF625D55,false);box.addView(fullId);return box;}
    private String shortBatchId(String full){String id=shortId(full);return id.length()>18?"LOT-…"+id.substring(id.length()-8):id.startsWith("LOT-")?id:"LOT-"+id;}
    private int labelsIndex(MaterialAutoCompleteTextView input,String[] labels){String value=input.getText()==null?"":input.getText().toString();for(int i=0;i<labels.length;i++)if(labels[i].equals(value))return i;return 0;}
    private TextInputLayout dropdownInput(Context c,String[] values){TextInputLayout box=new TextInputLayout(c);box.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_FILLED);box.setBoxBackgroundColor(0xFFF6F1E7);box.setBoxCornerRadii(dp(16),dp(16),dp(16),dp(16));box.setEndIconMode(TextInputLayout.END_ICON_DROPDOWN_MENU);box.setHintEnabled(false);MaterialAutoCompleteTextView input=new MaterialAutoCompleteTextView(box.getContext());input.setTextSize(16);input.setTextColor(0xFF1C1B1A);input.setPadding(dp(14),0,dp(14),0);input.setAdapter(new ArrayAdapter<>(c,android.R.layout.simple_list_item_1,values));input.setText(values[0],false);input.setThreshold(0);input.setKeyListener(null);input.setDropDownBackgroundDrawable(bg(0xFFFFFFFF,16,0xFFE8DDC9));box.addView(input,new TextInputLayout.LayoutParams(-1,dp(52)));return box;}
    private TextView readOnly(Context c,String value){TextView t=text(value,15,0xFF1C1B1A,false);t.setPadding(dp(14),dp(12),dp(14),dp(12));t.setBackground(bg(0xFFF6F1E7,16,0xFFE8DDC9));return t;}
    /** The same batch identity follows every part. A failed claim rolls the entire pick back. */
    private static boolean commitParts(AppDatabase db,QualityBatchEntity batch,List<WarehousePartEntity> sources,
                                       List<WarehouseLocationEntity> destinations,String zone,String who,String shift,String reason,boolean dispatchOut,SessionManager session){
        if(!WarehouseSupervisorOverride.valid(session,reason))return false;
        long farm=batch.getFarmId(),now=System.currentTimeMillis();
        List<WarehouseMoveEntity> moves=new ArrayList<>();List<WarehousePartEntity> changed=new ArrayList<>();
        List<String> touched=new ArrayList<>();
        try{
            db.runInTransaction(()->{
                if(DisposalExits.isDisposed(db,batch.getId()))throw new IllegalStateException("Lot disposed");
                List<WarehousePartEntity> fresh=db.warehouseDao().batchParts(farm,batch.getId());
                if(fresh.size()!=sources.size()||(!dispatchOut&&destinations.size()!=fresh.size()))throw new IllegalStateException();
                long occupiedCount=db.warehouseDao().locations(farm).stream().filter(l->Objects.equals(l.getCurrentBatchId(),batch.getId())).count();
                if(occupiedCount!=fresh.size())throw new IllegalStateException("Occupied bins and parts disagree");
                Set<String> seen=new HashSet<>();
                for(int i=0;i<fresh.size();i++){
                    WarehousePartEntity p=fresh.get(i);
                    WarehouseLocationEntity from=db.warehouseDao().location(p.code);
                    if(!p.confirmed||!p.id.equals(sources.get(i).id)||from==null||!Objects.equals(from.getCurrentBatchId(),batch.getId()))throw new IllegalStateException();
                    if(dispatchOut){if(!"DISPATCH".equals(from.getZone()))throw new IllegalStateException();}
                    else{
                        WarehouseLocationEntity dest=db.warehouseDao().location(destinations.get(i).getCode());
                        String prog=WarehouseProgramme.of(batch);
                        if(dest==null||!zone.equals(dest.getZone())||dest.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(dest.getStatus())
                                ||dest.getCapacityKg()+0.000001<p.kg||!WarehouseProgramme.fits(dest,prog,db.warehouseDao().locations(farm))
                                ||db.processingPickDao().reserved(farm).contains(dest.getCode())||!seen.add(dest.getCode()))throw new IllegalStateException();
                        for(WarehousePartEntity reserved:db.warehouseDao().parts(farm))if(reserved.code.equals(dest.getCode()))throw new IllegalStateException();
                    }
                }
                db.warehouseDao().deleteParts(farm,batch.getId());
                for(int i=0;i<fresh.size();i++){
                    WarehousePartEntity p=fresh.get(i);String from=p.code;touched.add(from);
                    if(db.warehouseDao().releaseBatch(from,batch.getId(),now)!=1)throw new IllegalStateException();
                    String to=null;
                    if(!dispatchOut){
                        to=destinations.get(i).getCode();touched.add(to);
                        if(db.warehouseDao().claimPart(to,batch.getId(),now)!=1)throw new IllegalStateException();
                        p.code=to;p.proposal=to;p.confirmedAt=now;p.confirmedBy=who;p.shift=shift;
                        p.printedAt=0;p.printedShift=null;p.labelSnapshot=null;
                        db.warehouseDao().insertPart(p);changed.add(p);
                    }
                    WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farm,batch.getId(),from,to,
                            reason+" · "+p.partIndex+" of "+p.totalParts+" · "+p.bags+
                            ((batch.isKernel()||db.stageRecordDao().getByBatchId(String.valueOf(batch.getId())).stream().anyMatch(r->r.getStage()>=9))?" cartons · ":" bags · ")+p.kg+" kg",who,shift,now,false);
                    db.warehouseDao().addMove(move);moves.add(move);
                }
                QualityBatchEntity b=db.qualityBatchDao().getBatchById(batch.getId());
                if(b==null)throw new IllegalStateException();
                b.setLocationCode(dispatchOut?null:destinations.get(0).getCode());b.setUpdatedAt(now);b.setSynced(false);db.qualityBatchDao().update(b);
            });
            QualityBatchEntity b=db.qualityBatchDao().getBatchById(batch.getId());syncBatchLocation(b);
            for(String code:new HashSet<>(touched))syncWarehouseLocation(farm,db,db.warehouseDao().location(code));
            for(WarehouseMoveEntity m:moves)syncWarehouseMove(farm,m);
            for(WarehousePartEntity p:changed)uploadPart(farm,p);
            if(dispatchOut)for(WarehousePartEntity p:sources)FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("warehouse_parts").document(p.id).delete();
            return true;
        }catch(Exception e){return false;}
    }
    private Map<String,WarehouseLocationEntity> binsByCode(){Map<String,WarehouseLocationEntity> m=new HashMap<>();for(WarehouseLocationEntity l:locations)m.put(l.getCode(),l);return m;}
    private List<WarehousePartEntity> completeParts(QualityBatchEntity b){
        List<WarehousePartEntity> p=partsByBatch.get(b.getId());return p!=null&&p.size()>1&&partsComplete(b.getId())?p:Collections.emptyList();
    }
    private void pickAll(QualityBatchEntity b,List<WarehousePartEntity> parts,List<WarehouseLocationEntity> dest,String zone,String why,String reason){
        if(dest.isEmpty()&&!"OUT".equals(zone)){toast("Set up eligible destination bins for the whole batch");return;}
        StringJoiner codes=new StringJoiner(" + ");for(WarehouseLocationEntity l:dest)codes.add(l.getCode());
        String summary=shortBatchId(b.getBatchNumber())+" · "+programme(b)+" · "+mainGrade(b)+" · "+parts.stream().mapToInt(p->p.bags).sum()+(isPacked(b)?" cartons · ":" bags · ")+fmt(batchWeight(b))+" kg";
        new WarehouseMultiBinSheets(requireActivity()).pick(operatorSubtitle(b),summary,why,isPacked(b),parts,binsByCode(),
                "OUT".equals(zone)?"Dispatch out · "+reason:labelZone(zone)+" — "+codes,
                ()->WarehouseSupervisorOverride.authorize(requireActivity(),session,reason,auditReason->{
                    String who=session.getUserName(),shift=currentShift(b);new Thread(()->{
                    boolean ok=commitParts(db,b,parts,dest,zone,who,shift,auditReason,"OUT".equals(zone),session);
                    if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast(ok?"Whole batch confirmed":"Bins changed. Refresh and retry.");});
                }).start();}));
    }
    private boolean dispatchSource(QualityBatchEntity batch,WarehouseLocationEntity source){
        return source!=null&&((pickSource(batch,"FINISHED".equals(source.getZone()))!=null&&source.getCode().equals(pickSource(batch,"FINISHED".equals(source.getZone())).getCode())) || (partsByCode.containsKey(source.getCode())&&partsByCode.get(source.getCode()).batchId==batch.getId()&&partsByCode.get(source.getCode()).confirmed))
                &&("RCN".equals(source.getZone())||"FINISHED".equals(source.getZone()));
    }
    private void showDispatchPick(QualityBatchEntity batch,WarehouseLocationEntity source){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        if(!dispatchSource(batch,source)||approvedOfferFor(batch)==null){toast("Sale record not found — do not dispatch");return;}
        List<QualityBatchEntity> queue=fifoQueue("FINISHED".equals(source.getZone()));
        if(queue.isEmpty()){toast("No eligible FIFO lot");return;}
        if(queue.get(0).getId()!=batch.getId()){
            if(!canOverrideDispatch()){toast("A supervisor must approve the FIFO override");return;}
            FifoOverrideDialog.show(requireActivity(),batch,queue.get(0),true,
                    reason->showDispatchPickConfirmed(batch,source,"FIFO override: "+reason));
        }else showDispatchPickConfirmed(batch,source,null);
    }
    private void showDispatchPickConfirmed(QualityBatchEntity batch,WarehouseLocationEntity source,String override){
        com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=approvedOfferFor(batch);
        if(offer==null||!dispatchSource(batch,source)){toast("Sale record not found — do not dispatch");return;}
        List<WarehousePartEntity> parts=completeParts(batch);
        if(!parts.isEmpty()){
            List<WarehouseLocationEntity> dest=WarehousePartMoves.destinations(parts,locations,"DISPATCH",programme(batch),partsByCode.keySet());
            pickAll(batch,parts,dest,"DISPATCH",override==null?"FIFO head":"FIFO override","Dispatch pick · "+offer.buyerName+" · "+offer.offerReference+(override==null?"":" · "+override));return;
        }
        List<WarehouseLocationEntity> dests=eligible(batch,"DISPATCH",programme(batch));
        if(dests.isEmpty()){toast("Set up an eligible Dispatch bin first");return;}
        WarehouseLocationEntity dest=dests.get(0);
        Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(c,"Batch to pick — "+(override==null?"FIFO head":"FIFO override"),
                readOnly(c,shortBatchId(batch.getBatchNumber())+" · "+programme(batch)+" · "+mainGrade(batch)+" · "+fmt(batchWeight(batch))+" kg")));
        LinearLayout bin=new LinearLayout(c);bin.setOrientation(LinearLayout.VERTICAL);bin.setPadding(dp(16),dp(14),dp(16),dp(14));bin.setBackground(bg(0xFFE2F0E7,20,0));
        bin.addView(text("PICK FROM BIN",13,0xFF0E6B3C,true));bin.addView(text(source.getCode(),24,0xFF1C1B1A,true));
        bin.addView(text(labelZone(source.getZone())+" · Bay "+source.getBay()+" · Rack "+source.getRack()+" · Level "+source.getLevel(),14,0xFF244331,false));
        form.addView(bin,margin(-1,-2,0,12,0,12));
        form.addView(field(c,"Deliver to",readOnly(c,"Dispatch — "+dest.getCode())));
        form.addView(field(c,"Buyer",readOnly(c,offer.buyerName+" · "+offer.offerReference)));
        markMapLocation(source.getCode(),false);
        android.app.Dialog sheet=WarehouseSheet.show(requireActivity(),"Directed picking",session.getUserName()+" · "+currentShift(batch),form,"Cancel","Confirm pick",dialog->{
            com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch current=approvedOfferFor(batch);
            if(current==null||!current.offerReference.equals(offer.offerReference)){toast("Sale record not found — do not dispatch");return false;}
            moveBatch(batch,source,dest,"Dispatch pick · "+offer.buyerName+" · "+offer.offerReference+(override==null?"":" · "+override));return true;
        });
        sheet.setOnDismissListener(d->clearMapMarks());
    }
    private void confirmDispatch(QualityBatchEntity batch,WarehouseLocationEntity source){
        com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=approvedOfferFor(batch);
        if(offer==null){toast("Sale record not found — do not dispatch");return;}
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        List<WarehousePartEntity> parts=completeParts(batch);
        if(!parts.isEmpty()){pickAll(batch,parts,Collections.emptyList(),"OUT","Buyer "+offer.buyerName+" · "+offer.offerReference,"Dispatch → out · "+offer.buyerName+" · "+offer.offerReference);return;}
        Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(c,"Batch to dispatch",readOnly(c,shortBatchId(batch.getBatchNumber())+" · "+fmt(batchWeight(batch))+" kg")));
        form.addView(field(c,"From bin",readOnly(c,source.getCode())));
        form.addView(field(c,"Buyer / Sale Offer",readOnly(c,offer.buyerName+" · "+offer.offerReference)));
        WarehouseSheet.show(requireActivity(),"Confirm dispatch",session.getUserName()+" · "+currentShift(batch),form,"Cancel","Confirm dispatch",dialog->{
            if(approvedOfferFor(batch)==null){toast("Sale record not found — do not dispatch");return false;}
            WarehouseSupervisorOverride.authorize(requireActivity(),session,"Dispatch → out · "+offer.buyerName+" · "+offer.offerReference,
                    reason->dispatchOut(batch,source,offer,reason));return true;
        });
    }
    private void dispatchOut(QualityBatchEntity batch,WarehouseLocationEntity source,
                             com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer,String reason){
        if(!WarehouseSupervisorOverride.valid(session,reason))return;
        if(!"DISPATCH".equals(source.getZone())||locationFor(batch)==null||!source.getCode().equals(batch.getLocationCode()))return;
        List<WarehousePartEntity> tracked=partsByBatch.get(batch.getId());
        if(tracked!=null&&!tracked.isEmpty()){
            String who=session.getUserName(),shift=currentShift(batch);
            new Thread(()->{boolean ok=commitParts(db,batch,tracked,Collections.emptyList(),"OUT",who,shift,reason,true,session);
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast(ok?"Dispatch confirmed":"Bins changed. Refresh and retry.");});}).start();return;
        }
        String operator=session.getUserName(),shift=currentShift(batch);
        new Thread(()->{
            long now=System.currentTimeMillis();QualityBatchEntity[] saved={null};WarehouseMoveEntity[] audit={null};
            try{
                db.runInTransaction(()->{
                    QualityBatchEntity fresh=db.qualityBatchDao().getBatchById(batch.getId());
                    WarehouseLocationEntity bin=db.warehouseDao().location(source.getCode());
                    if(fresh==null||bin==null||!"DISPATCH".equals(bin.getZone())||!source.getCode().equals(fresh.getLocationCode())
                            ||db.warehouseDao().releaseBatch(source.getCode(),batch.getId(),now)!=1)
                        throw new IllegalStateException("Dispatch location changed");
                    fresh.setLocationCode(null);fresh.setUpdatedAt(now);fresh.setSynced(false);db.qualityBatchDao().update(fresh);
                    WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,batch.getId(),source.getCode(),null,
                            reason,operator,shift,now,false);
                    db.warehouseDao().addMove(move);saved[0]=fresh;audit[0]=move;
                });
                syncBatchLocation(saved[0]);uploadLocation(db.warehouseDao().location(source.getCode()));uploadMove(audit[0]);
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast("Dispatch confirmed");});
            }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->{toast("Dispatch location changed. Refresh and retry.");load();});}
        }).start();
    }
    private void showSinglePartMove(QualityBatchEntity b,WarehouseLocationEntity from,List<WarehousePartEntity> parts){
        WarehousePartEntity part=partsByCode.get(from.getCode());if(part==null)return;
        List<WarehouseLocationEntity> options=new ArrayList<>();
        for(WarehouseLocationEntity l:locations)if(from.getZone().equals(l.getZone())&&l.getCurrentBatchId()==null
                &&!partsByCode.containsKey(l.getCode())&&!"blocked".equalsIgnoreCase(l.getStatus())
                &&l.getCapacityKg()>=part.kg&&restrictionFits(l,programme(b))&&readyHeldCompatible(l,b))options.add(l);
        options.sort(Comparator.comparingDouble(WarehouseLocationEntity::getCapacityKg).thenComparing(WarehouseLocationEntity::getCode));
        if(options.isEmpty()){toast("No eligible destination for this part");return;}
        String[] labels=new String[options.size()];for(int i=0;i<labels.length;i++)labels[i]=options.get(i).getCode();
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(1);
        form.addView(field(requireContext(),"From bin",readOnly(requireContext(),part.code+" · "+part.partIndex+" of "+part.totalParts)));
        Spinner dest=picker(requireContext(),labels);form.addView(field(requireContext(),"To bin",dest));
        EditText reason=sheetInput(requireContext(),"Why is this part moving?",false);form.addView(field(requireContext(),"Reason (required)",reason));
        WarehouseSheet.show(requireActivity(),"Move one part",operatorSubtitle(b),form,"Cancel","Confirm move",d->{
            String why=reason.getText().toString().trim();if(why.isEmpty()){reason.setError("A reason is required");return false;}
            WarehouseLocationEntity to=options.get(Math.max(0,dest.getSelectedItemPosition()));
            WarehouseSupervisorOverride.authorize(requireActivity(),session,why,auditReason->{
                String who=session.getUserName(),shift=currentShift(b);
                if(!WarehouseSupervisorOverride.valid(session,auditReason))return;
                new Thread(()->{boolean ok=commitOnePart(db,b,part,to,who,shift,auditReason);
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast(ok?"Part moved":"Bins changed. Refresh and retry.");});}).start();
            });return true;
        });
    }
    private static boolean commitOnePart(AppDatabase db,QualityBatchEntity batch,WarehousePartEntity part,WarehouseLocationEntity target,String who,String shift,String reason){
        long farm=batch.getFarmId(),now=System.currentTimeMillis();WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farm,batch.getId(),part.code,target.getCode(),reason+" · "+part.partIndex+" of "+part.totalParts,who,shift,now,false);
        List<WarehousePartEntity> changed=new ArrayList<>();
        try{db.runInTransaction(()->{
            if(DisposalExits.isDisposed(db,batch.getId()))throw new IllegalStateException("Lot disposed");
            WarehousePartEntity fresh=null;for(WarehousePartEntity p:db.warehouseDao().batchParts(farm,batch.getId()))if(p.id.equals(part.id))fresh=p;
            WarehouseLocationEntity dest=db.warehouseDao().location(target.getCode()),source=db.warehouseDao().location(part.code);
            String prog=WarehouseProgramme.of(batch);
            if(fresh==null||!fresh.confirmed||!fresh.code.equals(part.code)||source==null||dest==null
                    ||!source.getZone().equals(dest.getZone())||dest.getCapacityKg()<fresh.kg
                    ||!WarehouseProgramme.fits(dest,prog,db.warehouseDao().locations(farm)))throw new IllegalStateException();
            for(WarehousePartEntity p:db.warehouseDao().parts(farm))if(p.code.equals(dest.getCode()))throw new IllegalStateException();
            if(db.processingPickDao().reserved(farm).contains(dest.getCode())||db.warehouseDao().releaseBatch(part.code,batch.getId(),now)!=1||db.warehouseDao().claimPart(dest.getCode(),batch.getId(),now)!=1)throw new IllegalStateException();
            fresh.code=dest.getCode();fresh.confirmedAt=now;fresh.confirmedBy=who;fresh.shift=shift;fresh.printedAt=0;fresh.printedShift=null;fresh.labelSnapshot=null;
            db.warehouseDao().putPart(fresh);changed.add(fresh);
            // Other labels name this bin too, so they need a fresh print after a move.
            for(WarehousePartEntity other:db.warehouseDao().batchParts(farm,batch.getId()))if(!other.id.equals(fresh.id)){
                other.printedAt=0;other.printedShift=null;other.labelSnapshot=null;db.warehouseDao().putPart(other);changed.add(other);
            }
            if(fresh.partIndex==1){QualityBatchEntity b=db.qualityBatchDao().getBatchById(batch.getId());b.setLocationCode(dest.getCode());b.setUpdatedAt(now);b.setSynced(false);db.qualityBatchDao().update(b);}
            db.warehouseDao().addMove(move);
        });
        for(WarehousePartEntity p:changed)uploadPart(farm,p);syncWarehouseLocation(farm,db,db.warehouseDao().location(part.code));syncWarehouseLocation(farm,db,db.warehouseDao().location(target.getCode()));syncWarehouseMove(farm,move);syncBatchLocation(db.qualityBatchDao().getBatchById(batch.getId()));return true;
        }catch(Exception e){return false;}
    }
    private void showMove(QualityBatchEntity b,WarehouseLocationEntity from){
        List<WarehousePartEntity> parts=completeParts(b);
        if(!parts.isEmpty()){
            List<WarehouseLocationEntity> dest=WarehousePartMoves.destinations(parts,locations,from.getZone(),programme(b),partsByCode.keySet());
            if(dest.isEmpty()){showSinglePartMove(b,from,parts);return;}
            LinearLayout form=new LinearLayout(requireContext());form.setOrientation(1);
            StringJoiner sourceCodes=new StringJoiner(" + "),destCodes=new StringJoiner(" + ");
            for(WarehousePartEntity p:parts)sourceCodes.add(p.code);for(WarehouseLocationEntity l:dest)destCodes.add(l.getCode());
            Button one=button("Move this part only",false);form.addView(one);
            form.addView(field(requireContext(),"From bins",readOnly(requireContext(),sourceCodes.toString())));
            form.addView(field(requireContext(),"To bins",readOnly(requireContext(),destCodes.toString())));
            EditText reason=sheetInput(requireContext(),"Why is this batch moving?",false);form.addView(field(requireContext(),"Reason (required)",reason));
            android.app.Dialog moveSheet=WarehouseSheet.show(requireActivity(),"Move batch",operatorSubtitle(b),form,"Cancel","Confirm move",d->{
                String why=reason.getText().toString().trim();if(why.isEmpty()){reason.setError("A reason is required");return false;}
                WarehouseSupervisorOverride.authorize(requireActivity(),session,why,auditReason->{
                    String who=session.getUserName(),shift=currentShift(b);
                    new Thread(()->{boolean ok=commitParts(db,b,parts,dest,from.getZone(),who,shift,auditReason,false,session);
                    if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast(ok?"Batch moved":"Occupied bins and parts changed. Refresh before moving.");});}).start();
                });return true;
            });
            one.setOnClickListener(v->{moveSheet.dismiss();showSinglePartMove(b,from,parts);});return;
        }if(isRejectRcn(b)){toast(REJECT_BLOCK_REASON);return;}if(from==null)return;List<WarehouseLocationEntity> options=new ArrayList<>();for(WarehouseLocationEntity l:locations)if(from.getZone().equals(l.getZone())&&!l.getCode().equals(from.getCode())&&l.getCurrentBatchId()==null&&!"blocked".equalsIgnoreCase(l.getStatus())&&l.getCapacityKg()>=batchWeight(b)&&restrictionFits(l,programme(b))&&readyHeldCompatible(l,b))options.add(l);options.sort(Comparator.comparingDouble(WarehouseLocationEntity::getCapacityKg).thenComparingInt(l->adjacencyScore(l,b,from.getZone())).thenComparing(WarehouseLocationEntity::getCode));if(options.isEmpty()){toast("No eligible empty bin with enough capacity");return;}String[] choices=new String[options.size()];for(int i=0;i<choices.length;i++)choices[i]=options.get(i).getCode()+" · "+programme(b)+" · "+("HELD".equals(options.get(i).getZone())?"Held":"Ready")+" · empty";Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);form.addView(field(c,"Batch to move",readOnly(c,shortBatchId(b.getBatchNumber())+" · "+programme(b)+" · "+mainGrade(b)+" · "+fmt(batchWeight(b))+" kg")));form.addView(field(c,"From bin",readOnly(c,from.getCode()+" · "+labelZone(from.getZone())+" · Bay "+from.getBay()+" · Rack "+from.getRack()+" · Level "+from.getLevel())));Spinner dest=picker(c,choices);form.addView(field(c,"To bin",dest));EditText reason=sheetInput(c,"Why is this batch moving?",false);reason.setMinHeight(dp(82));reason.setGravity(Gravity.TOP|Gravity.START);reason.setSingleLine(false);form.addView(field(c,"Reason (required)",reason));form.addView(text("Only eligible empty bins are listed — same programme, state, and sufficient capacity. Both bins’ movement histories record the reason.",13,0xFF8C867C,false),margin(-1,-2,0,10,0,0));WarehouseSheet.show(requireActivity(),"Move batch",session.getUserName()+" · "+currentShift(b),form,"Cancel","Confirm move",dialog->{String why=reason.getText().toString().trim();if(why.isEmpty()){reason.setError("A reason is required");return false;}moveBatch(b,from,options.get(Math.max(0,dest.getSelectedItemPosition())),why);return true;});}

    private void showClearReject(QualityBatchEntity batch,WarehouseLocationEntity location){
        if(!canClearReject()||!rejectInReady(location,batch))return;
        Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
        form.addView(readOnly(c,"This lot leaves Ready stock and returns to unlocated. Its PUTAWAY task will remain blocked until farmer re-delivery or conditioning and re-grade."));
        EditText reason=sheetInput(c,"Why is this location being cleared?",false);reason.setMinHeight(dp(82));reason.setGravity(Gravity.TOP|Gravity.START);reason.setSingleLine(false);
        form.addView(field(c,"Reason (required)",reason),margin(-1,-2,0,12,0,0));
        WarehouseSheet.show(requireActivity(),"Clear location — REJECT",location.getCode(),form,"Cancel","Clear location",dialog->{
            String why=reason.getText().toString().trim();if(why.isEmpty()){reason.setError("A reason is required");return false;}
            clearRejectLocation(batch,location,why);return true;
        });
    }
    private void clearRejectLocation(QualityBatchEntity batch,WarehouseLocationEntity location,String reason){
        if(!canClearReject()||reason.trim().isEmpty()||!rejectInReady(location,batch))return;
        String operator=session.getUserName(),shift=currentShift(batch);long currentFarm=farmId;
        new Thread(()->{
            long now=System.currentTimeMillis();
            try{
                WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),currentFarm,batch.getId(),location.getCode(),null,reason,operator,shift,now,false);
                QualityBatchEntity[] saved=new QualityBatchEntity[1];
                db.runInTransaction(()->{
                    QualityBatchEntity fresh=db.qualityBatchDao().getBatchById(batch.getId());
                    if(!isRejectRcn(fresh)||!location.getCode().equals(fresh.getLocationCode())||db.warehouseDao().releaseBatch(location.getCode(),batch.getId(),now)!=1)throw new IllegalStateException("Location changed");
                    fresh.setLocationCode(null);fresh.setUpdatedAt(now);fresh.setSynced(false);
                    db.qualityBatchDao().update(fresh);db.warehouseDao().addMove(move);saved[0]=fresh;
                });
                syncBatchLocation(saved[0]);uploadLocation(db.warehouseDao().location(location.getCode()));uploadMove(move);
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast("Reject location cleared");});
            }catch(Exception e){
                if(isAdded())requireActivity().runOnUiThread(()->{toast("Location changed. Refresh and try again.");load();});
            }
        }).start();
    }
    private void moveBatch(QualityBatchEntity b,WarehouseLocationEntity from,WarehouseLocationEntity to,String reason){
        WarehouseSupervisorOverride.authorize(requireActivity(),session,reason,auditReason->moveBatchAuthorized(b,from,to,auditReason));
    }
    private void moveBatchAuthorized(QualityBatchEntity b,WarehouseLocationEntity from,WarehouseLocationEntity to,String reason){
        if(!WarehouseSupervisorOverride.valid(session,reason))return;
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())){toast("You cannot confirm warehouse moves");return;}
        if(disposed(b)){toast("Disposed lot — no warehouse move allowed.");return;}
        if(isRejectRcn(b)){toast(REJECT_BLOCK_REASON);return;}
        if(awaitingKernelQc(b)||(from==null&&isPacked(b)&&!Objects.equals(targetZone(b),to.getZone()))){
            toast("Kernel QC changed. Refresh and review the putaway task.");load();return;
        }
        // Note 10 retained the generic first-source fallback. Packed putaway now
        // consolidates every occupied source into the selected physical bin.
        if(from==null&&("FINISHED".equals(to.getZone())||"HELD".equals(to.getZone()))&&isPacked(b)){
            consolidate(b,to,reason,false);return;
        }
        List<WarehousePartEntity> tracked=partsByBatch.get(b.getId());
        if(tracked!=null&&tracked.size()==1&&tracked.get(0).confirmed){
            if(from!=null&&!from.getCode().equals(tracked.get(0).code)){toast("Occupied bin and part disagree. Refresh before moving.");return;}
            String who=session.getUserName(),shift=currentShift(b);
            new Thread(()->{boolean ok=commitParts(db,b,tracked,Collections.singletonList(to),to.getZone(),who,shift,reason,false,session);
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast(ok?"Batch moved":"Bins changed. Refresh and retry.");});}).start();return;
        }
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())){toast("You cannot confirm warehouse moves");return;}
        if(to.getCurrentBatchId()!=null||batchWeight(b)>to.getCapacityKg()||!restrictionFits(to,programme(b))||!readyHeldCompatible(to,b)){toast("Destination is no longer eligible");return;}
        new Thread(()->{
            long now=System.currentTimeMillis();
            String[] sourceCode={from==null?null:from.getCode()};
            QualityBatchEntity[] saved={null};
            WarehouseMoveEntity[] recorded={null};
            try{
                db.runInTransaction(()->{
                    QualityBatchEntity fresh=db.qualityBatchDao().getBatchById(b.getId());
                    WarehouseLocationEntity dest=db.warehouseDao().location(to.getCode());
                    if(fresh==null||DisposalExits.isDisposed(db,b.getId())||isRejectRcn(fresh)||dest==null||dest.getCurrentBatchId()!=null
                            ||"blocked".equalsIgnoreCase(dest.getStatus())||batchWeight(fresh)>dest.getCapacityKg()
                            ||!restrictionFits(dest,programme(fresh)))throw new IllegalStateException("Destination changed");
                    // A stale location code may point at another lot, or the lot may
                    // occupy a blocked/wrong-zone bin. Release only its actual bin.
                    WarehouseLocationEntity actual=null;int occupied=0;
                    for(WarehouseLocationEntity l:db.warehouseDao().locations(farmId))
                        if(Objects.equals(l.getCurrentBatchId(),b.getId())){actual=l;occupied++;}
                    List<WarehousePartEntity> currentParts=db.warehouseDao().batchParts(farmId,b.getId());
                    if(occupied>1||currentParts.size()>1
                            ||(!currentParts.isEmpty()&&(occupied!=1||!currentParts.get(0).confirmed
                            ||actual==null||!actual.getCode().equals(currentParts.get(0).code))))
                        throw new IllegalStateException("Occupied bins and parts disagree; refresh or consolidate");
                    if(from!=null&&(actual==null||!from.getCode().equals(actual.getCode())))
                        throw new IllegalStateException("Source changed");
                    sourceCode[0]=actual==null?null:actual.getCode();
                    if(actual!=null){
                        if(db.warehouseDao().releaseBatch(actual.getCode(),b.getId(),now)!=1)
                            throw new IllegalStateException("Source changed");
                        if("blocked".equalsIgnoreCase(actual.getStatus()))
                            db.warehouseDao().occupy(actual.getCode(),null,"blocked",now);
                    }
                    if(db.processingPickDao().reserved(farmId).contains(dest.getCode())||db.warehouseDao().claimEmpty(dest.getCode(),b.getId(),now)!=1)
                        throw new IllegalStateException("Destination changed");
                    fresh.setLocationCode(dest.getCode());fresh.setUpdatedAt(now);fresh.setSynced(false);
                    db.qualityBatchDao().update(fresh);
                    WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,b.getId(),sourceCode[0],dest.getCode(),reason,session.getUserName(),currentShift(fresh),now,false);
                    db.warehouseDao().addMove(move);saved[0]=fresh;recorded[0]=move;
                });
            }catch(Exception e){
                if(isAdded())requireActivity().runOnUiThread(()->toast("Move blocked: source, destination or occupied parts changed. Refresh and retry."));
                return;
            }
            syncBatchLocation(saved[0]);
            WarehouseLocationEntity savedTo=db.warehouseDao().location(to.getCode());
            uploadLocation(savedTo);
            if(sourceCode[0]!=null)uploadLocation(db.warehouseDao().location(sourceCode[0]));
            uploadMove(recorded[0]);
            if(isAdded())requireActivity().runOnUiThread(()->{if(!isAdded())return;selected=savedTo;load();toast("Warehouse location updated");});
        }).start();
    }

    private void consolidate(QualityBatchEntity b,WarehouseLocationEntity destination,String reason,boolean recovery){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        String who=session.getUserName(),shift=currentShift(b);
        new Thread(()->{
            try{
                WarehouseConsolidation.Result result=WarehouseConsolidation.collapse(db,farmId,b.getId(),destination.getCode(),who,shift,reason,recovery);
                syncBatchLocation(result.batch);
                for(String code:result.touched)uploadLocation(db.warehouseDao().location(code));
                for(WarehouseMoveEntity move:result.moves)uploadMove(move);
                // Replace the old package documents together so stale raw parts cannot
                // reappear as independent pick sources during synchronization.
                try{
                    FirebaseFirestore fs=FirebaseFirestore.getInstance();
                    com.google.firebase.firestore.CollectionReference collection=fs.collection("farms")
                            .document(String.valueOf(farmId)).collection("warehouse_parts");
                    com.google.firebase.firestore.WriteBatch writes=fs.batch();
                    for(WarehousePartEntity old:result.removed)writes.delete(collection.document(old.id));
                    Map<String,Object> data=new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(result.part),
                            new com.google.gson.reflect.TypeToken<Map<String,Object>>(){}.getType());
                    writes.set(collection.document(result.part.id),data);
                    writes.commit();
                }catch(Exception ignored){}
                if(isAdded())requireActivity().runOnUiThread(()->{selected=destination;load();toast("Packed stock consolidated");});
            }catch(Exception e){
                if(isAdded())requireActivity().runOnUiThread(()->{toast("Cannot consolidate: "+e.getMessage());load();});
            }
        }).start();
    }

    private WarehouseLocationEntity strandedPackedDestination(QualityBatchEntity b){
        if(!isPacked(b)||awaitingKernelQc(b)||partsByBatch.containsKey(b.getId())&&!partsComplete(b.getId()))return null;
        String finalZone="FAIL".equalsIgnoreCase(b.getKernelQcVerdict())?"HELD":"FINISHED";
        WarehouseLocationEntity dest=null;int count=0;
        for(WarehouseLocationEntity l:locations)if(Objects.equals(l.getCurrentBatchId(),b.getId())){
            count++;
            if(finalZone.equals(l.getZone())){if(dest!=null)return null;dest=l;}
            else if(!"STAGING".equals(l.getZone()))return null;
        }
        if(dest==null||!dest.getCode().equals(b.getLocationCode()))return null;
        List<WarehousePartEntity> parts=partsByBatch.get(b.getId());
        if(count>1)return dest;
        if(parts!=null&&!parts.isEmpty()&&(parts.size()!=1||!dest.getCode().equals(parts.get(0).code)
                ||Math.abs(parts.get(0).kg-batchWeight(b))>0.000001))return dest;
        return null;
    }

    private void offerPackedRecovery(QualityBatchEntity b,WarehouseLocationEntity dest){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(requireContext(),"Packed batch",readOnly(requireContext(),shortBatchId(b.getBatchNumber())+" · "+fmt(batchWeight(b))+" kg")));
        form.addView(field(requireContext(),"Keep in",readOnly(requireContext(),dest.getCode())));
        form.addView(text("Clear stranded staging bins and replace stale parts with the packed carton record. Each released bin receives a movement record.",14,0xFF625D55,false),margin(-1,-2,0,12,0,0));
        WarehouseSheet.show(requireActivity(),"Clear staging — lot packed",operatorSubtitle(b),form,"Cancel","Confirm cleanup",dialog->{
            WarehouseSupervisorOverride.authorize(requireActivity(),session,"Clear staging — lot packed",
                reason->{if(WarehouseSupervisorOverride.valid(session,reason))consolidate(b,dest,reason,true);});return true;
        });
    }

    private boolean processingReserved(String code){
        for(WarehouseProcessingPickEntity p:processingPicks)if("PENDING".equals(p.status)&&Objects.equals(code,p.stagingBin))return true;
        return false;
    }
    private List<WarehouseLocationEntity> eligible(QualityBatchEntity b,String zone,String programme){List<WarehouseLocationEntity> out=new ArrayList<>();if(isRejectRcn(b)||zone==null)return out;for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone())&&l.getCurrentBatchId()==null&&!processingReserved(l.getCode())&&!partsByCode.containsKey(l.getCode())&&!("blocked".equalsIgnoreCase(l.getStatus()))&&l.getCapacityKg()>=batchWeight(b)&&restrictionFits(l,programme)&&readyHeldCompatible(l,b))out.add(l);out.sort(Comparator.comparingDouble(WarehouseLocationEntity::getCapacityKg).thenComparingInt(l->adjacencyScore(l,b,zone)).thenComparing(WarehouseLocationEntity::getCode));return out;}
    private int adjacencyScore(WarehouseLocationEntity candidate,QualityBatchEntity entering,String zone){QualityBatchEntity oldest=null;WarehouseLocationEntity anchor=null;for(WarehouseLocationEntity l:locations){if(!zone.equals(l.getZone())||l.getCurrentBatchId()==null)continue;QualityBatchEntity b=batches.get(l.getCurrentBatchId());if(b==null||!readyHeldCompatible(l,b))continue;StageRecordEntity s=latest.get(b.getId());boolean belongs="RCN".equals(zone)?isRcn(b)&&s==null:"STAGING".equals(zone)?s!=null&&s.getStage()<9:"HELD".equals(zone)?"FAIL".equalsIgnoreCase(b.getKernelQcVerdict()):isPacked(b);if(!belongs)continue;if(oldest==null||queueDate(b,zone)<queueDate(oldest,zone)||(queueDate(b,zone)==queueDate(oldest,zone)&&String.valueOf(b.getBatchNumber()).compareTo(String.valueOf(oldest.getBatchNumber()))<0)){oldest=b;anchor=l;}}if(anchor==null)return 0;int dist=Math.abs(numeric(anchor.getRack())-numeric(candidate.getRack()))*100+Math.abs(anchor.getLevel()-candidate.getLevel());if(!Objects.equals(anchor.getBay(),candidate.getBay()))dist+=10000;return dist;}
    private long queueDate(QualityBatchEntity b,String zone){if("FINISHED".equals(zone)||"DISPATCH".equals(zone)){StageRecordEntity s=latest.get(b.getId());if(s!=null)return s.getDate();}return b.getProcessingDate();}
    private int numeric(String s){try{return Integer.parseInt(s);}catch(Exception ignored){return 0;}}
    private boolean restrictionFits(WarehouseLocationEntity l,String p){return WarehouseProgramme.fits(l,p,locations);}
    private boolean readyHeldCompatible(WarehouseLocationEntity l,QualityBatchEntity b){if(isRejectRcn(b)&&!"HELD".equals(l.getZone()))return false;boolean batchHeld="FAIL".equalsIgnoreCase(b.getKernelQcVerdict());boolean destinationHeld="HELD".equals(l.getZone());if(batchHeld!=destinationHeld)return false;for(WarehouseLocationEntity x:locations){if(!Objects.equals(x.getZone(),l.getZone())||!Objects.equals(x.getBay(),l.getBay())||x.getCurrentBatchId()==null)continue;boolean otherHeld="HELD".equals(x.getZone());if(batchHeld!=otherHeld)return false;}return true;}
    private String targetZone(QualityBatchEntity b){if(disposed(b)||isRejectRcn(b)||awaitingKernelQc(b))return null;if("FAIL".equalsIgnoreCase(b.getKernelQcVerdict()))return "HELD";if(isPacked(b))return "FINISHED";StageRecordEntity s=latest.get(b.getId());if(s!=null&&s.getStage()>0&&s.getStage()<9)return null;return "RCN";}
    private boolean isRcn(QualityBatchEntity b){return b.isRcn();}
    private boolean isPacked(QualityBatchEntity b){StageRecordEntity s=latest.get(b.getId());return s!=null&&s.getStage()>=9||"KERNEL".equalsIgnoreCase(b.getProductType());}
    private String programme(QualityBatchEntity b){return WarehouseProgramme.of(b);}
    private double batchWeight(QualityBatchEntity b){StageRecordEntity s=latest.get(b.getId());return isPacked(b)&&s!=null&&s.getStage()==9&&s.getOutputWeightKg()>0?s.getOutputWeightKg():isPacked(b)&&b.getKernelOutputKg()>0?b.getKernelOutputKg():b.getWeightKg();}

    private void showSetup(){showSetup(null);}
    private void showSetup(WarehouseLocationEntity existing){
        if(!AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles()))return;
        Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
        Spinner zone=picker(c,new String[]{"RCN · RCN store","STG · Processing staging","FIN · Finished kernels","HELD · Held / quarantine","DSP · Dispatch"}),bay=picker(c,new String[]{"Bay A","Bay B","Bay C","Bay D"}),rack=picker(c,new String[]{"Rack 01","Rack 02","Rack 03","Rack 04","Rack 05","Rack 06"}),level=picker(c,new String[]{"Level 1","Level 2"}),programme=picker(c,new String[]{"ORG","CONV","Either programme"}),state=picker(c,new String[]{"Ready","Held"});
        EditText capacity=sheetInput(c,defaultCapacityHint("RCN"),true);TextView code=text("RCN-A-01-1",22,0xFF1C1B1A,true);LinearLayout preview=new LinearLayout(c);preview.setGravity(Gravity.CENTER);preview.setOrientation(LinearLayout.VERTICAL);preview.setPadding(dp(12),dp(14),dp(12),dp(14));GradientDrawable previewBackground=bg(0xFFF7F3E9,18,0xFFD8CBB5);previewBackground.setStroke(dp(1),0xFFD8CBB5,dp(5),dp(4));preview.setBackground(previewBackground);preview.addView(text("GENERATED CODE — PRINT THIS ON THE RACK",12,0xFF625D55,true));preview.addView(code);
        form.addView(field(c,"Zone",zone));LinearLayout row1=pair(c,field(c,"Bay",bay),field(c,"Rack",rack));form.addView(row1);LinearLayout row2=pair(c,field(c,"Level",level),field(c,"Capacity (kg)",capacity));form.addView(row2);LinearLayout row3=pair(c,field(c,"Programme designation",programme),field(c,"State",state));form.addView(row3);TextView designationError=text("",13,0xFFB3402A,true);designationError.setVisibility(View.GONE);LinearLayout.LayoutParams designationErrorParams=margin(-1,-2,0,6,0,0);form.addView(designationError,designationErrorParams);form.addView(preview,margin(-1,-2,0,14,0,5));TextView hint=text("The code is generated from zone, bay, rack and level — it is never typed in. Held state belongs to the Held / quarantine zone only.",13,0xFF8C867C,false);form.addView(hint);
        final boolean[] editing={existing!=null};
        if(existing!=null){zone.setSelection(indexOf(ZONES,existing.getZone()));bay.setSelection(Math.max(0,indexOf(new String[]{"A","B","C","D"},existing.getBay())));rack.setSelection(Math.max(0,Integer.parseInt(existing.getRack())-1));level.setSelection(Math.max(0,existing.getLevel()-1));capacity.setText(String.valueOf((int)existing.getCapacityKg()));programme.setSelection(indexOf(new String[]{"ORG","CONV","ANY"},existing.getProgrammeRestriction()));state.setSelection("HELD".equals(existing.getZone())?1:0);}
        final String[][] programmeOptions={null};final String[] lastZone={ZONES[zone.getSelectedItemPosition()]};Runnable update=()->{String z=ZONES[zone.getSelectedItemPosition()];if(!Objects.equals(lastZone[0],z)&&capacity.getText().toString().trim().isEmpty())capacity.setHint(defaultCapacityHint(z));lastZone[0]=z;String b=((String)bay.getSelectedItem()).replace("Bay ","");String r=((String)rack.getSelectedItem()).replace("Rack ","");String lv=((String)level.getSelectedItem()).replace("Level ","");code.setText(zoneCode(z,b,r,lv));boolean eitherAllowed="HELD".equals(z)||"DISPATCH".equals(z);String[] allowed=eitherAllowed?new String[]{"ORG","CONV","Either programme"}:new String[]{"ORG","CONV"};if(programmeOptions[0]==null||!java.util.Arrays.equals(programmeOptions[0],allowed)){String current=String.valueOf(programme.getSelectedItem());programmeOptions[0]=allowed;programme.setAdapter(new ArrayAdapter<String>(c,android.R.layout.simple_spinner_dropdown_item,allowed));int keep=indexOf(allowed,"ANY".equals(current)?"Either programme":current);programme.setSelection(Math.max(0,keep));}if("HELD".equals(z)){state.setSelection(1);state.setEnabled(false);}else{state.setSelection(0);state.setEnabled(false);}};
        final android.widget.Button[] saveButton={null};Runnable validateDesignation=()->{String z=ZONES[zone.getSelectedItemPosition()],bb=((String)bay.getSelectedItem()).replace("Bay ",""),restriction=String.valueOf(programme.getSelectedItem());if("Either programme".equals(restriction))restriction="ANY";String conflict=conflictingBayProgramme(z,bb,restriction,existing);if(conflict==null){designationError.setText("");designationError.setVisibility(View.GONE);if(saveButton[0]!=null){saveButton[0].setEnabled(true);saveButton[0].setAlpha(1f);}}else{designationError.setText("Bay "+bb+" is designated "+conflict+". Choose "+conflict+" for every bin in this bay.");designationError.setVisibility(View.VISIBLE);if(saveButton[0]!=null){saveButton[0].setEnabled(false);saveButton[0].setAlpha(.45f);}}};android.widget.AdapterView.OnItemSelectedListener listener=new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?>p){}public void onItemSelected(android.widget.AdapterView<?>p,View v,int pos,long id){update.run();if(p==zone||p==bay||p==programme)validateDesignation.run();}};zone.setOnItemSelectedListener(listener);bay.setOnItemSelectedListener(listener);rack.setOnItemSelectedListener(listener);level.setOnItemSelectedListener(listener);programme.setOnItemSelectedListener(listener);update.run();validateDesignation.run();
        WarehouseSheet.show(requireActivity(),existing==null?"Add location":"Edit location","Management only",form,"Cancel",existing==null?"Add location":"Save changes",dialog->{
            String z=ZONES[zone.getSelectedItemPosition()],bb=((String)bay.getSelectedItem()).replace("Bay ",""),rr=((String)rack.getSelectedItem()).replace("Rack ",""),ll=((String)level.getSelectedItem()).replace("Level ","");double cap;try{cap=Double.parseDouble(capacity.getText().toString().trim());}catch(Exception ex){capacity.setError("Enter capacity in kg");return false;}if(cap<=0){capacity.setError("Capacity must be greater than zero");return false;}
            String codeValue=zoneCode(z,bb,rr,ll),restriction=String.valueOf(programme.getSelectedItem());if("Either programme".equals(restriction))restriction="ANY";String bayProgramme=conflictingBayProgramme(z,bb,restriction,existing);if(bayProgramme!=null){designationError.setText("Bay "+bb+" is designated "+bayProgramme+". Choose "+bayProgramme+" for every bin in this bay.");designationError.setVisibility(View.VISIBLE);return false;}String status="HELD".equals(z)?"held":"available";WarehouseLocationEntity loc=new WarehouseLocationEntity(codeValue,farmId,z,bb,rr,Integer.parseInt(ll),cap,restriction,status,existing==null?null:existing.getCurrentBatchId(),System.currentTimeMillis(),false);
            new Thread(()->{WarehouseLocationEntity duplicate=db.warehouseDao().location(codeValue);if(duplicate!=null&&(existing==null||!duplicate.getCode().equals(existing.getCode()))){requireActivity().runOnUiThread(()->toast("That location code already exists"));return;}if(existing!=null&&!existing.getCode().equals(codeValue)&&existing.getCurrentBatchId()!=null){requireActivity().runOnUiThread(()->toast("Move the batch out before changing this location code"));return;}db.warehouseDao().putLocation(loc);uploadLocation(loc);if(isAdded())requireActivity().runOnUiThread(()->{selected=null;proposedLocationCode=null;pickedLocationCode=null;load();if(existing==null)openRackPlate(loc);});}).start();return true;
        },button->{saveButton[0]=button;validateDesignation.run();});
    }
    private String defaultCapacityHint(String zone){switch(zone){case "RCN":return "1500";case "STAGING":return "2500";case "FINISHED":case "HELD":return "1500";case "DISPATCH":return "2500";default:return "1500";}}
    private Spinner picker(Context c,String[] values){Spinner s=new Spinner(c);s.setAdapter(new ArrayAdapter<String>(c,android.R.layout.simple_spinner_dropdown_item,values));GradientDrawable field=bg(0xFFF6F1E7,16,0xFFE8DDC9);android.graphics.drawable.Drawable arrow=androidx.core.content.ContextCompat.getDrawable(c,com.afrinuts.farmos.R.drawable.ic_chevron_down).mutate();android.graphics.drawable.LayerDrawable background=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{field,arrow});background.setLayerInset(1,0,0,dp(12),0);background.setLayerSize(1,dp(18),dp(18));background.setLayerGravity(1,Gravity.RIGHT|Gravity.CENTER_VERTICAL);s.setBackground(background);s.setPadding(dp(10),0,dp(34),0);return s;}
    private EditText sheetInput(Context c,String hint,boolean number){EditText e=new EditText(c);e.setSingleLine(true);e.setTextSize(16);e.setHint(hint);e.setPadding(dp(14),0,dp(14),0);e.setBackground(bg(0xFFF6F1E7,16,0xFFE8DDC9));if(number)e.setInputType(InputType.TYPE_CLASS_NUMBER);return e;}
    private View field(Context c,String label,View control){LinearLayout box=new LinearLayout(c);box.setOrientation(LinearLayout.VERTICAL);TextView t=text(label,13,0xFF403C36,true);box.addView(t,margin(-1,-2,0,0,0,6));int h=Math.max(control.getMinimumHeight(),dp(52));if(control instanceof TextView&&!(control instanceof EditText)){control.setMinimumHeight(h);box.addView(control,new LinearLayout.LayoutParams(-1,-2));}else box.addView(control,new LinearLayout.LayoutParams(-1,h));return box;}
    private LinearLayout pair(Context c,View left,View right){LinearLayout row=new LinearLayout(c);row.addView(left,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,-2,1);rp.leftMargin=dp(12);row.addView(right,rp);return row;}
    private int indexOf(String[] values,String value){for(int i=0;i<values.length;i++)if(Objects.equals(values[i],value))return i;return 0;}
    private String conflictingBayProgramme(String zone,String bay,String requested,WarehouseLocationEntity editing){if(!"RCN".equals(zone)&&!"STAGING".equals(zone)&&!"FINISHED".equals(zone))return null;if(!"ORG".equalsIgnoreCase(requested)&&!"CONV".equalsIgnoreCase(requested))return null;for(WarehouseLocationEntity location:locations){if(!zone.equals(location.getZone())||!bay.equalsIgnoreCase(location.getBay()))continue;if(editing!=null&&editing.getCode().equals(location.getCode()))continue;String current=location.getProgrammeRestriction();if(("ORG".equalsIgnoreCase(current)||"CONV".equalsIgnoreCase(current))&&!requested.equalsIgnoreCase(current))return current.toUpperCase(Locale.ROOT);}return null;}
    private String zoneCode(String zone,String bay,String rack,String level){String prefix="RCN";for(int i=0;i<ZONES.length;i++)if(ZONES[i].equals(zone)){prefix=new String[]{"RCN","STG","FIN","HELD","DSP"}[i];break;}return prefix+"-"+(bay.isEmpty()?"A":bay.toUpperCase(Locale.ROOT))+"-"+(rack.isEmpty()?"01":String.format(Locale.ROOT,"%02d",Integer.parseInt(rack)))+"-"+(level.isEmpty()?"1":level);}

    private void showLocationActions(View anchor,WarehouseLocationEntity location,boolean canManage,boolean canDelete){
        LinearLayout content=new LinearLayout(requireContext());content.setOrientation(LinearLayout.VERTICAL);content.setPadding(0,dp(6),0,dp(6));content.setBackground(bg(0xFFFFFFFF,12,0));
        android.widget.PopupWindow popup=new android.widget.PopupWindow(content,dp(220),ViewGroup.LayoutParams.WRAP_CONTENT,true);popup.setBackgroundDrawable(bg(0xFFFFFFFF,12,0));popup.setOutsideTouchable(true);popup.setElevation(dp(12));popup.setAnimationStyle(android.R.style.Animation_Dialog);
        if(canManage)addLocationAction(content,"blocked".equalsIgnoreCase(location.getStatus())?"Unblock location":"Block location",()->{popup.dismiss();toggleBlocked(location);});
        if(canDelete)addLocationAction(content,"Delete location",()->{popup.dismiss();confirmDeleteLocation(location);});
        popup.showAsDropDown(anchor,0,dp(4),Gravity.END);
    }
    private void addLocationAction(LinearLayout menu,String label,Runnable action){TextView item=text(label,16,0xFF59544C,false);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(18),0,dp(18),0);item.setBackgroundResource(android.R.drawable.list_selector_background);menu.addView(item,new LinearLayout.LayoutParams(-1,dp(56)));item.setOnClickListener(v->action.run());}
    private void confirmDeleteLocation(WarehouseLocationEntity location){if(location.getCurrentBatchId()!=null){toast("Occupied locations cannot be deleted. Move the batch first.");return;}com.afrinuts.farmos.ui.FarmActionConfirmationDialog.show(requireContext(),"Delete location?","Delete "+location.getCode()+"? This only works while the bin is empty.","Delete",()->deleteLocation(location));}
    private void deleteLocation(WarehouseLocationEntity location){new Thread(()->{WarehouseLocationEntity current=db.warehouseDao().location(location.getCode());if(current==null){if(isAdded())requireActivity().runOnUiThread(()->toast("Location was already deleted"));return;}if(current.getCurrentBatchId()!=null){if(isAdded())requireActivity().runOnUiThread(()->toast("Occupied locations cannot be deleted. Move the batch first."));return;}if(db.warehouseDao().deleteEmptyLocation(current.getCode())!=1){if(isAdded())requireActivity().runOnUiThread(()->toast("Location changed and could not be deleted"));return;}try{FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId)).collection("warehouse_locations").document(current.getCode()).delete().addOnSuccessListener(v->{if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast("Location deleted");});}).addOnFailureListener(error->{new Thread(()->db.warehouseDao().putLocation(current)).start();if(isAdded())requireActivity().runOnUiThread(()->{load();toast("Could not delete the cloud location. The bin was restored locally.");});});}catch(Exception error){db.warehouseDao().putLocation(current);if(isAdded())requireActivity().runOnUiThread(()->{load();toast("Could not delete the cloud location. The bin was restored locally.");});}}).start();}
    private void toggleBlocked(WarehouseLocationEntity l){if(!AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles())){toast("Only Warehouse managers can block bins");return;}String next="blocked".equalsIgnoreCase(l.getStatus())?"available":"blocked";new Thread(()->{db.warehouseDao().occupy(l.getCode(),null,next,System.currentTimeMillis());WarehouseLocationEntity updated=db.warehouseDao().location(l.getCode());if(updated!=null)uploadLocation(updated);requireActivity().runOnUiThread(this::load);}).start();}
    private void uploadLocation(WarehouseLocationEntity l){try{Map<String,Object> m=new HashMap<>();m.put("code",l.getCode());m.put("zone",l.getZone());m.put("bay",l.getBay());m.put("rack",l.getRack());m.put("level",l.getLevel());m.put("capacityKg",l.getCapacityKg());m.put("programmeRestriction",l.getProgrammeRestriction());m.put("status",l.getStatus());m.put("currentBatchId",l.getCurrentBatchId());m.put("updatedAt",l.getUpdatedAt());FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId)).collection("warehouse_locations").document(l.getCode()).set(m).addOnSuccessListener(v->new Thread(()->db.warehouseDao().markLocationSynced(l.getCode())).start());}catch(Exception ignored){}}
    private void uploadMove(WarehouseMoveEntity x){try{Map<String,Object> m=new HashMap<>();m.put("batchId",x.getBatchId());m.put("fromCode",x.getFromCode());m.put("toCode",x.getToCode());m.put("reason",x.getReason());m.put("movedBy",x.getMovedBy());m.put("shift",x.getShift());m.put("movedAt",x.getMovedAt());FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId)).collection("location_moves").document(x.getId()).set(m).addOnSuccessListener(v->new Thread(()->db.warehouseDao().markMoveSynced(x.getId())).start());}catch(Exception ignored){}}

    private void task(LinearLayout host,String label,Runnable action){TextView t=text("›  "+label,13,0xFF1C1B1A,true);host.addView(t,margin(-1,-2,0,8,0,0));t.setOnClickListener(v->action.run());}
    private void value(LinearLayout host,String label,String v){LinearLayout row=new LinearLayout(requireContext());row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(10),0,dp(10));row.addView(text(label,13,0xFF625D55,false),new LinearLayout.LayoutParams(0,-2,1));TextView value=text(v==null?"—":v,14,0xFF1C1B1A,true);value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);row.addView(value,new LinearLayout.LayoutParams(0,-2,1));host.addView(row,new LinearLayout.LayoutParams(-1,-2));View divider=new View(requireContext());divider.setBackgroundColor(0xFFECE2CF);host.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}
    private void line(LinearLayout host,String left,String right,int size){LinearLayout r=new LinearLayout(requireContext());r.setGravity(Gravity.CENTER_VERTICAL);r.addView(text(left,size,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));r.addView(text(right,12,0xFF625D55,true));host.addView(r,margin(-1,-2,0,0,0,14));}
    private LinearLayout card(LinearLayout parent,int color,int radius,Runnable noOp){LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setBackground(bg(color,radius,0x00FFFFFF));parent.addView(c,margin(-1,-2,0,0,0,16));return c;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));return t;}
    private Button button(String s,boolean green){Button b=new Button(requireContext());b.setText(s);b.setAllCaps(false);b.setTextColor(green?0xFFFFFFFF:0xFF1C1B1A);b.setBackground(bg(green?0xFF0E6B3C:0xFFF3EAD8,999,0x00FFFFFF));return b;}
    private EditText input(String hint,boolean number){EditText e=new EditText(requireContext());e.setSingleLine(true);e.setHint(hint);e.setTextSize(14);if(number)e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);return e;}
    private GradientDrawable bg(int color,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    private LinearLayout.LayoutParams margin(int w,int h,int l,int t,int r,int b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));p.setMargins(dp(l),dp(t),dp(r),dp(b));return p;}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}private String fmt(double v){return String.format(Locale.US,"%,.0f",v);}private String shortId(String s){if(s==null)return "—";return s.startsWith("LOT-")?s.substring(4):s;}private String labelZone(String z){for(int i=0;i<ZONES.length;i++)if(ZONES[i].equals(z))return ZONE_LABELS[i];return z;}
    private int occupiedCount(){int n=0;for(WarehouseLocationEntity l:locations)if(l.getCurrentBatchId()!=null)n++;return n;}private int heldCount(){int n=0;for(WarehouseLocationEntity l:locations)if("HELD".equals(l.getZone())&&l.getCurrentBatchId()!=null)n++;return n;}
    private String failureReason(QualityBatchEntity b){List<String> reasons=new ArrayList<>();if(b.getAflatoxinPpb()>10)reasons.add("Aflatoxin total "+fmt(b.getAflatoxinPpb())+" ppb — limit 10");if(b.getAflatoxinB1Ppb()>5)reasons.add("Aflatoxin B1 "+fmt(b.getAflatoxinB1Ppb())+" ppb — limit 5");if(b.getHeavyMetalsPpb()>200)reasons.add("Cadmium "+fmt(b.getHeavyMetalsPpb())+" ppb — limit 200");if(b.getPesticideResiduePpb()>10)reasons.add("Pesticide residue "+fmt(b.getPesticideResiduePpb())+" ppb — limit 10");if(b.getKernelMoistureContent()>5)reasons.add("Kernel moisture "+fmt(b.getKernelMoistureContent())+"% — limit 5%");return reasons.isEmpty()?"Kernel QC failed — see QC measurements":"Kernel QC FAIL · "+android.text.TextUtils.join("; ",reasons);}
    private String warehouseGradeLabel(QualityBatchEntity b){
        if(b==null)return "—";
        if(awaitingIntakeQc(b))return "Awaiting intake QC";
        if("FAIL".equalsIgnoreCase(b.getKernelQcVerdict()))return "HELD — FAIL";
        if(isPacked(b))return mainGrade(b);
        if(b.isRcn()&&validRegrade(b))return "Re-graded · "+b.getRegradeGrade().getDisplayName();
        return b.getQualityGrade()==null?"—":b.getQualityGrade().getDisplayName();
    }
    private String locationGradeLabel(WarehouseLocationEntity location,QualityBatchEntity batch){if(location==null||batch==null)return "";if("HELD".equals(location.getZone())||"FAIL".equalsIgnoreCase(batch.getKernelQcVerdict()))return "HELD — FAIL";if("FINISHED".equals(location.getZone())||"DISPATCH".equals(location.getZone()))return mainGrade(batch);if("RCN".equals(location.getZone())||"STAGING".equals(location.getZone())){if(validRegrade(batch))return "Re-graded · "+batch.getRegradeGrade().getDisplayName();return batch.getQualityGrade()==null?"—":batch.getQualityGrade().getDisplayName();}return mainGrade(batch);}
    private String mainGrade(QualityBatchEntity b){if(b==null)return "—";try{StageRecordEntity grade=gradeStages.get(b.getId());if(grade!=null){com.google.gson.JsonObject outer=com.google.gson.JsonParser.parseString(grade.getStageDataJson()).getAsJsonObject();String json=outer.has("Grade mix JSON (colour → shape → size)")?outer.get("Grade mix JSON (colour → shape → size)").getAsString():"{}";com.google.gson.JsonObject mix=com.google.gson.JsonParser.parseString(json).getAsJsonObject();String best="—";double max=0;for(String n:new String[]{"W180","W240","W320","W450","Broken","Splits"})if(mix.has(n)&&mix.get(n).getAsDouble()>max){best=n;max=mix.get(n).getAsDouble();}if(max>0)return best;}}catch(Exception ignored){}return b.getQualityGrade()==null?"—":b.getQualityGrade().getDisplayName();}
    private String currentShift(QualityBatchEntity batch){StageRecordEntity r=batch==null?null:latest.get(batch.getId());if(r!=null&&!isBlank(r.getShift()))return r.getShift().trim();WarehouseMoveEntity latestMove=null;for(WarehouseMoveEntity move:movementHistory)if((batch==null||move.getBatchId()==batch.getId())&&move.getShift()!=null&&(latestMove==null||move.getMovedAt()>latestMove.getMovedAt()))latestMove=move;if(latestMove!=null&&!isBlank(latestMove.getShift()))return latestMove.getShift().trim();StageRecordEntity mostRecent=null;for(StageRecordEntity stage:latest.values())if(!isBlank(stage.getShift())&&(mostRecent==null||stage.getDate()>mostRecent.getDate()))mostRecent=stage;if(mostRecent!=null)return mostRecent.getShift().trim();for(WarehouseMoveEntity move:movementHistory)if(!isBlank(move.getShift())&&(latestMove==null||move.getMovedAt()>latestMove.getMovedAt()))latestMove=move;return latestMove!=null&&!isBlank(latestMove.getShift())?latestMove.getShift().trim():"Shift not recorded";}
    static String currentShift(AppDatabase db,QualityBatchEntity batch){try{List<StageRecordEntity> records=db.stageRecordDao().getAll();StageRecordEntity best=null,global=null;for(StageRecordEntity record:records)if(!isBlank(record.getShift())){if(best==null||record.getDate()>best.getDate())global=record;if(batch!=null&&String.valueOf(batch.getId()).equals(record.getBatchId())&&(best==null||record.getDate()>best.getDate()))best=record;}StageRecordEntity selected=best==null?global:best;return selected==null?"Shift not recorded":selected.getShift().trim();}catch(Exception ignored){return "Shift not recorded";}}
    private static boolean isBlank(String value){return value==null||value.trim().isEmpty();}
    private String saleLookupError;
    private String batchKey(String value){return value==null?"":value.trim().toUpperCase(Locale.ROOT).replaceFirst("^LOT-","");}
    private void loadSaleOffers(){
        if(saleOffersRequested)return;
        saleOffersRequested=true;saleLookupError=null;approvedAssignments.clear();saleOffersByBatch.clear();
        portalApiClient.listWarehouseDispatches(farmId,new com.afrinuts.farmos.data.remote.PortalApiClient.SaleOffersCallback(){
            @Override public void onSuccess(List<com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch> offers){
                if(offers!=null)for(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer:offers){
                    if(isBlank(offer.batchId)||isBlank(offer.buyerId))continue;
                    saleOffersByBatch.put(batchKey(offer.batchId),offer);
                    approvedAssignments.computeIfAbsent(offer.buyerId,k->new HashSet<>()).add(offer.batchId);
                }
                saleLookupError=null;if(isAdded())render();
            }
            @Override public void onError(String message){
                UserEntity.UserRole role=session.getUserRole();
                if(AccessMap.canManageWarehouseLocation(role,businessRoles())){
                    loadLegacySaleOffers();return;
                }
                // Restricted roles never fall back to the financial/buyer directory.
                saleLookupError=null;
                saleOffersRequested=false;if(isAdded())render();
            }
        });
    }
    private void loadLegacySaleOffers(){
        portalApiClient.listSaleOffers(new com.afrinuts.farmos.data.remote.PortalApiClient.SaleOffersCallback(){
            @Override public void onSuccess(List<com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch> offers){
                if(offers!=null)for(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer:offers){
                    String key=batchKey(offer.batchId);
                    if(!key.isEmpty()&&!saleOffersByBatch.containsKey(key))saleOffersByBatch.put(key,offer);
                }
                portalApiClient.listApprovedBatchAssignments(new com.afrinuts.farmos.data.remote.PortalApiClient.ApprovedAssignmentsCallback(){
                    @Override public void onSuccess(Map<String,Set<String>> approved){
                        saleLookupError=null;approvedAssignments=approved;
                        if(offers!=null)for(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer:offers)
                            if(isApprovedOffer(offer))saleOffersByBatch.put(batchKey(offer.batchId),offer);
                        if(isAdded())render();
                    }
                    @Override public void onError(String message){approvedAssignments.clear();saleLookupError=message==null?"Check portal access":message;saleOffersRequested=false;if(isAdded())render();}
                });
            }
            @Override public void onError(String message){approvedAssignments.clear();saleLookupError=message==null?"Check portal access":message;saleOffersRequested=false;if(isAdded())render();}
        });
    }
    private boolean isApprovedOffer(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer){
        if(offer==null||!"ACCEPTED".equalsIgnoreCase(offer.status)||isBlank(offer.buyerId)
                ||isBlank(offer.buyerName)||isBlank(offer.offerReference)||isBlank(offer.batchId))return false;
        Set<String> assigned=approvedAssignments.get(offer.buyerId);
        if(assigned==null)return false;
        for(String id:assigned)if(batchKey(id).equals(batchKey(offer.batchId)))return true;
        return false;
    }
    private com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch saleOfferFor(QualityBatchEntity batch){
        return batch==null?null:saleOffersByBatch.get(batchKey(batch.getBatchNumber()));
    }
    private com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch approvedOfferFor(QualityBatchEntity batch){
        com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=saleOfferFor(batch);
        return isApprovedOffer(offer)?offer:null;
    }
    private String businessRoles(){if(overviewBusinessRoles!=null)return overviewBusinessRoles;return requireActivity() instanceof PlantHubActivity?((PlantHubActivity)requireActivity()).getBusinessRoles():"";}
    private void toast(String s){if(!isAdded())return;if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper()){requireActivity().runOnUiThread(()->toast(s));return;}Toast.makeText(requireContext(),s,Toast.LENGTH_SHORT).show();}
}
