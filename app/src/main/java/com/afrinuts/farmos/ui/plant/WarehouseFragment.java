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
    private boolean scaleFixture;
    private boolean stageTwoOperator;
    public void setScaleFixture(List<WarehouseLocationEntity> bins,List<QualityBatchEntity> lots){
        if(!com.afrinuts.farmos.BuildConfig.DEBUG||isAdded())return;
        scaleFixture=true;locations.clear();locations.addAll(bins);batches.clear();
        for(QualityBatchEntity lot:lots)batches.put(lot.getId(),lot);
    }
    public void setScaleFixtureParts(List<WarehousePartEntity> parts){
        if(!com.afrinuts.farmos.BuildConfig.DEBUG||!scaleFixture||isAdded())return;
        for(WarehousePartEntity part:parts){
            partsByCode.put(part.code,part);
            partsByBatch.computeIfAbsent(part.batchId,k->new ArrayList<>()).add(part);
        }
    }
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
    private com.google.firebase.firestore.ListenerRegistration locationListener,moveListener,bagCountListener;
    private String pendingPutawayId, pendingBinCode;
    public void openBinCode(String code){
        pendingBinCode=code;
        if(!locations.isEmpty())openPendingBin();
    }
    private void openPendingBin(){
        String code=pendingBinCode;pendingBinCode=null;
        if(code==null||driver()||session.getUserRole()==UserEntity.UserRole.OPERATOR
                ||session.getUserRole()==UserEntity.UserRole.FIELD_OFFICER)return;
        for(WarehouseLocationEntity bin:locations)if(code.equals(bin.getCode())){
            selected=bin;render();return;
        }
        toast("Bin not found in this farm.");
    }
    private int loadGeneration;
    private com.google.firebase.firestore.ListenerRegistration managementNoticeListener;
    private List<com.google.firebase.firestore.DocumentSnapshot> managementNotices=Collections.emptyList();
    private boolean managementNoticesReady;
    private boolean directedManagement(){
        UserEntity.UserRole role=session.getUserRole();
        return !scaleFixture && (role==UserEntity.UserRole.OWNER||role==UserEntity.UserRole.CEO
                ||role==UserEntity.UserRole.SUPERVISOR
                ||(role==UserEntity.UserRole.MANAGER && AccessMap.canAccessPlantAsManager(businessRoles())));
    }
    private void listenManagementNotices(){
        if(!directedManagement())return;
        managementNotices=Collections.emptyList();managementNoticesReady=false;
        managementNoticeListener=FirebaseFirestore.getInstance().collection("farms")
                .document(String.valueOf(farmId)).collection("warehouse_notification_events")
                .whereEqualTo("state","OPEN").addSnapshotListener(
                        com.google.firebase.firestore.MetadataChanges.INCLUDE,(snapshot,error)->{
                    if(!isAdded())return;
                    if(error!=null||snapshot==null||snapshot.getMetadata().isFromCache()
                            ||snapshot.getMetadata().hasPendingWrites()){
                        managementNotices=Collections.emptyList();managementNoticesReady=false;render();return;
                    }
                    managementNoticesReady=true;managementNotices=new ArrayList<>();
                    for(com.google.firebase.firestore.DocumentSnapshot doc:snapshot.getDocuments())
                        if(com.afrinuts.farmos.data.notifications.WarehouseNoticePolicy.managementCanSee(
                                doc.getString("state"),doc.getString("type")))
                            managementNotices.add(doc);
                    render();
                });
    }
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
        if(b.getBagCount()>0)return b.getBagCount();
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
        pendingMapZone=null;selected=null;filterMode=false;searchText="";
        browseZone=zone==null||zone.isEmpty()?"RCN":zone;browseBay=null;expandedBay=null;bayPage=0;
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
    public void openSetup(){showBaySetup();}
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
                        new WarehouseMultiBinSheets(host).pick(who+" · "+shift,com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme)+" · "+programme+" · "+parts.stream().mapToInt(p->p.bags).sum()+" bags · "+batch.getWeightKg()+" kg",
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
                TextView batchView=new TextView(c);batchView.setText(com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),WarehouseProgramme.of(batch))+" · "+programme+" · "+(batch.getQualityGrade()==null?"—":batch.getQualityGrade().getDisplayName())+" · "+String.format(Locale.US,"%,.0f",batch.getWeightKg())+" kg");batchView.setTextSize(16);batchView.setPadding(20,18,20,18);batchView.setBackgroundColor(0xFFF6F1E7);form.addView(batchView);
                TextView sourceView=new TextView(c);sourceView.setText("PICK FROM BIN\n"+source.getCode()+"\nRCN store · FIFO head — oldest lot in store");sourceView.setTextSize(16);sourceView.setPadding(24,20,24,20);sourceView.setBackgroundColor(0xFFE2F0E7);form.addView(sourceView,new LinearLayout.LayoutParams(-1,-2));
                TextView deliver=new TextView(c);deliver.setText("Deliver to\nLine intake — Stage 1 of 9, Intake / storage · "+target.getCode());deliver.setTextSize(16);deliver.setPadding(20,18,20,18);deliver.setBackgroundColor(0xFFF6F1E7);form.addView(deliver);
                WarehouseSheet.show(host,"Directed picking",session.getUserName()+" · "+activeShift,form,"Cancel","Confirm pick",dialog->{
                    WarehouseSupervisorOverride.authorize(host,session,pickReason==null?"FIFO directed pick — processing":pickReason,reason->{
                    if(!WarehouseSupervisorOverride.valid(session,reason))return;
                    long now=System.currentTimeMillis();new Thread(()->{
                    boolean moved;try{moved=db.warehouseDao().relocate(source.getCode(),target.getCode(),batch.getId(),now);}catch(Exception e){moved=false;}
                    if(!moved){host.runOnUiThread(()->Toast.makeText(host,"The source or destination changed. Refresh and retry.",Toast.LENGTH_LONG).show());return;}
                    batch.setLocationCode(target.getCode());batch.setUpdatedAt(now);db.qualityBatchDao().update(batch);syncBatchLocation(batch);
                    WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),batch.getFarmId(),batch.getId(),source.getCode(),target.getCode(),reason,session.getUserName(),activeShift,now,false);db.warehouseDao().addMove(move);
                    syncWarehouseLocation(batch.getFarmId(),db,db.warehouseDao().location(target.getCode()));syncWarehouseLocation(batch.getFarmId(),db,db.warehouseDao().location(source.getCode()));syncWarehouseMove(batch.getFarmId(),move);host.runOnUiThread(onConfirmed);
                }).start();});return true;});
            });
        }).start();
    }
    private static void queueWarehouseWrite(String type,String id,long farm){
        if(id==null)return;
        com.afrinuts.farmos.data.sync.WarehouseSyncQueue.enqueue(type,id,farm);
    }
    private static void syncWarehouseLocation(long farm,AppDatabase db,WarehouseLocationEntity l){
        if(l!=null)queueWarehouseWrite("warehouse_locations",l.getCode(),farm);
    }
    static void syncWarehouseMove(long farm,WarehouseMoveEntity x){
        if(x!=null)queueWarehouseWrite("location_moves",x.getId(),farm);
    }
    private static void syncBatchLocation(QualityBatchEntity batch){
        if(batch!=null)queueWarehouseWrite("warehouse_batch_location",String.valueOf(batch.getId()),batch.getFarmId());
    }


    private final android.os.Handler saleRefreshHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable saleRefresh=new Runnable(){@Override public void run(){
        if(!isAdded())return;
        if(saleOffersRequested){saleOffersRequested=false;loadSaleOffers();}
        saleRefreshHandler.postDelayed(this,60000);
    }};
    @Override public void onStart(){super.onStart();if(scaleFixture)return;com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.observeTasks(notificationRefresh);listenManagementNotices();listenRemote();saleOffersRequested=false;
        loadSaleOffers();
        saleRefreshHandler.postDelayed(saleRefresh,60000);}
    @Override public void onStop(){if(managementNoticeListener!=null){managementNoticeListener.remove();managementNoticeListener=null;}managementNotices=Collections.emptyList();com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.stopObservingTasks(notificationRefresh);super.onStop();saleLookupGeneration++;saleRefreshHandler.removeCallbacks(saleRefresh);if(locationListener!=null){locationListener.remove();locationListener=null;}if(moveListener!=null){moveListener.remove();moveListener=null;}if(partListener!=null){partListener.remove();partListener=null;}if(bagCountListener!=null){bagCountListener.remove();bagCountListener=null;}}
    private void listenRemote(){if(!isAdded())return;try{FirebaseFirestore fs=FirebaseFirestore.getInstance();
        bagCountListener=fs.collection("farms").document(String.valueOf(farmId))
                .collection("rcn_quality_batches").addSnapshotListener((snap,error)->{
            if(error!=null || snap==null || snap.getMetadata().isFromCache())return;
            new Thread(()->{
                for(com.google.firebase.firestore.DocumentChange change:snap.getDocumentChanges()){
                    if(change.getType()==com.google.firebase.firestore.DocumentChange.Type.REMOVED)continue;
                    com.google.firebase.firestore.DocumentSnapshot doc=change.getDocument();
                    Object count=doc.get("bagCount");
                    if(!(count instanceof Number))continue;
                    long n=((Number)count).longValue();
                    try{if(n>0 && n<=Integer.MAX_VALUE)db.qualityBatchDao().updateRecordedBagCount(Long.parseLong(doc.getId()),(int)n);}
                    catch(NumberFormatException ignored){}
                }
            }).start();
        });
        partListener=fs.collection("farms").document(String.valueOf(farmId)).collection("warehouse_parts").addSnapshotListener((snap,error)->{
            if(error!=null||snap==null||snap.getMetadata().isFromCache())return;
            new Thread(()->{for(com.google.firebase.firestore.DocumentChange change:snap.getDocumentChanges()){
                try{if(change.getType()==com.google.firebase.firestore.DocumentChange.Type.REMOVED){db.warehouseDao().deletePart(change.getDocument().getId());continue;}
                    WarehousePartEntity part=new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(change.getDocument().getData()),WarehousePartEntity.class);
                    if(part!=null&&part.code!=null&&part.id!=null)db.warehouseDao().putPart(part);
                }catch(Exception ignored){}
            }if(isAdded())requireActivity().runOnUiThread(this::load);}).start();
        });String f=String.valueOf(farmId);locationListener=fs.collection("farms").document(f).collection("warehouse_locations").addSnapshotListener((snap,error)->{
            if(error!=null||snap==null||snap.getMetadata().isFromCache()||snap.getMetadata().hasPendingWrites())return;
            new Thread(()->{
                for(com.google.firebase.firestore.DocumentChange change:snap.getDocumentChanges()){
                    com.google.firebase.firestore.DocumentSnapshot doc=change.getDocument();
                    try{
                        if(change.getType()==com.google.firebase.firestore.DocumentChange.Type.REMOVED)
                            db.warehouseDao().deleteEmptyLocation(doc.getId());
                        else com.afrinuts.farmos.data.sync.WarehouseLocationMerge.apply(db,doc,farmId);
                    }catch(RuntimeException ignored){}
                }
                if(isAdded())requireActivity().runOnUiThread(this::load);
            }).start();
        });moveListener=fs.collection("farms").document(f).collection("location_moves").addSnapshotListener((snap,error)->{if(error!=null||snap==null)return;new Thread(()->{for(com.google.firebase.firestore.DocumentChange ch:snap.getDocumentChanges()){Map<String,Object> m=ch.getDocument().getData();if(m==null)continue;try{Number bid=(Number)m.get("batchId"),at=(Number)m.get("movedAt");if(bid==null||at==null)continue;db.warehouseDao().addMove(new WarehouseMoveEntity(ch.getDocument().getId(),farmId,bid.longValue(),(String)m.get("fromCode"),(String)m.get("toCode"),(String)m.get("reason"),(String)m.get("movedBy"),(String)m.getOrDefault("shift","Shift A"),at.longValue(),true));}catch(Exception ignored){}}}).start();});}catch(Exception ignored){}}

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
            mapPane.setBackground(bg(0xFFFFFFFF,26,0));mapPane.setClipToOutline(true);
            root.addView(mapPane,new LinearLayout.LayoutParams(0,-1,0.38f));
            mapPane.addView(mapScroll,new LinearLayout.LayoutParams(-1,0,1));
            mapScroll.setPadding(dp(8),dp(8),dp(8),dp(8));
            // Let the map scroll behind the floating action button. The bottom
            // inset keeps the final card reachable when the map is scrolled down.
            if(AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles()))
                mapScroll.setPadding(dp(8),dp(8),dp(8),dp(76));
            View gap=new View(c);root.addView(gap,new LinearLayout.LayoutParams(dp(16),1));LinearLayout detailPane=new LinearLayout(c);detailPane.setOrientation(LinearLayout.VERTICAL);detailPane.setBackground(bg(0xFFFFFFFF,26,0));detailPane.setClipToOutline(true);root.addView(detailPane,new LinearLayout.LayoutParams(0,-1,0.62f));detailHeaderHost=new LinearLayout(c);detailHeaderHost.setOrientation(LinearLayout.VERTICAL);detailHeaderHost.setVisibility(View.GONE);detailPane.addView(detailHeaderHost,new LinearLayout.LayoutParams(-1,-2));detailScroll=new ScrollView(c);detailScroll.setFillViewport(true);detailScroll.setClipToPadding(false);detailColumn=new LinearLayout(c);detailColumn.setOrientation(LinearLayout.VERTICAL);detailScroll.addView(detailColumn);detailPane.addView(detailScroll,new LinearLayout.LayoutParams(-1,0,1));}
        else{detailColumn=null;detailScroll=null;detailHeaderHost=new LinearLayout(c);detailHeaderHost.setOrientation(LinearLayout.VERTICAL);detailHeaderHost.setVisibility(View.GONE);root.addView(detailHeaderHost,new LinearLayout.LayoutParams(-1,-2));root.addView(mapScroll,new LinearLayout.LayoutParams(-1,0,1));}
        load(); return root;
    }

    @Override public void onViewCreated(@NonNull View view,@Nullable Bundle state){
        super.onViewCreated(view,state);
        if(scaleFixture)return;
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

    private void load(){if(scaleFixture){render();return;}android.app.Activity host=getActivity();if(host==null)return;final int generation=++loadGeneration;new Thread(()->{DisposalExits.prepare(host.getApplicationContext(),farmId,session);List<WarehouseLocationEntity> initialLocations=db.warehouseDao().locations(farmId);if(removeLegacyDemoLocations(initialLocations))initialLocations=db.warehouseDao().locations(farmId);List<WarehouseLocationEntity> ls=initialLocations;List<QualityBatchEntity> bs=db.qualityBatchDao().getActiveBatchesByFarmId(farmId);List<BatchTraceabilityEntity> traces=db.batchTraceabilityDao().getByFarmId(farmId);List<StageRecordEntity> ss=db.stageRecordDao().getAll();List<WarehouseMoveEntity> moves=db.warehouseDao().moves(farmId);List<WarehousePartEntity> parts=db.warehouseDao().parts(farmId);
        for(QualityBatchEntity b:bs)if(b.getSupplierId()!=null){SupplierEntity supplier=db.supplierDao().getSupplierById(b.getSupplierId());if(supplier!=null){b.setSupplierName(supplier.getName());b.setSupplierCooperativeName(supplier.getCooperativeName());}}Map<Long,StageRecordEntity> lm=new HashMap<>(),gm=new HashMap<>();Set<Long> ids=new HashSet<>();for(QualityBatchEntity b:bs)ids.add(b.getId());for(StageRecordEntity s:ss){try{long bid=Long.parseLong(s.getBatchId());if(!ids.contains(bid))continue;StageRecordEntity old=lm.get(bid);if(old==null||s.getStage()>old.getStage()||(s.getStage()==old.getStage()&&s.getDate()>old.getDate()))lm.put(bid,s);if(s.getStage()==8){StageRecordEntity grade=gm.get(bid);if(grade==null||s.getDate()>grade.getDate())gm.put(bid,s);}}catch(Exception ignored){}}
        UserEntity localUser=session.getUserRole()==UserEntity.UserRole.OPERATOR?db.userDao().getUserByUid(session.getUserUid()):null;
        boolean stageTwo=com.afrinuts.farmos.utils.PlantAssignment.allows(localUser, 2);
        host.runOnUiThread(()->{if(!isAdded()||generation!=loadGeneration)return;stageTwoOperator=stageTwo;recordedBags.clear();for(StageRecordEntity stage:ss)try{recordBags(stage,Long.parseLong(stage.getBatchId()));}catch(Exception ignored){}partsByBatch.clear();partsByCode.clear();for(WarehousePartEntity part:parts){partsByBatch.computeIfAbsent(part.batchId,k->new ArrayList<>()).add(part);partsByCode.put(part.code,part);}
        locations.clear();locations.addAll(ls);movementHistory.clear();movementHistory.addAll(moves);batches.clear();for(QualityBatchEntity b:bs)batches.put(b.getId(),b);traceabilityByBatch.clear();for(BatchTraceabilityEntity trace:traces)if(trace.getQualityBatchId()!=null)traceabilityByBatch.put(trace.getQualityBatchId(),trace);latest.clear();latest.putAll(lm);gradeStages.clear();gradeStages.putAll(gm);render();if(pendingPutawayId!=null)openPendingPutaway();if(pendingBinCode!=null)openPendingBin();});}).start(); }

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
        if(tablet&&session.getUserRole()!=UserEntity.UserRole.OPERATOR
                &&session.getUserRole()!=UserEntity.UserRole.COMPLIANCE_OFFICER){
            renderTabletWarehouse();
            restoreMapScroll(mapScrollY,generation,true);
            return;
        }
        if(selected!=null&&detailColumn!=null){
            detailColumn.setGravity(Gravity.TOP);
            LinearLayout surface=new LinearLayout(requireContext());surface.setOrientation(LinearLayout.VERTICAL);
            int inset=narrowTablet()?8:16;surface.setPadding(dp(inset),dp(inset),dp(inset),0);
            detailColumn.addView(surface,new LinearLayout.LayoutParams(-1,-2));
            if(scaleFixture)renderFixtureDetail(surface,selected);else renderDetail(surface,selected);detailScroll.post(()->detailScroll.scrollTo(0,0));
        }
        else if(tablet&&detailColumn!=null){
            detailColumn.setGravity(Gravity.CENTER);
            TextView empty=text("Select a bin to view details",16,0xFF59544C,true);
            empty.setGravity(Gravity.CENTER);detailColumn.addView(empty,new LinearLayout.LayoutParams(-1,-2));
        }
        if(phoneDetailVisible){if(scaleFixture)renderFixtureDetail(mapColumn,selected);else renderDetail(mapColumn,selected);restoreMapScroll(wasPhoneDetail?previousY:0,generation,false);return;}
        if(session.getUserRole()==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER)mapColumn.addView(text("Held view · other zones read-only",13,0xFF625D55,true),margin(-1,-2,4,0,0,6));
        if(session.getUserRole()==UserEntity.UserRole.OPERATOR&&!scaleFixture){
            renderOperatorStaging(mapColumn);
        }else if(driver()){
            renderTasks(mapColumn);
        }else{
            if(session.getUserRole()==UserEntity.UserRole.COMPLIANCE_OFFICER)
                mapColumn.addView(text("Warehouse map unavailable for this role",14,0xFF625D55,true));
            else renderBrowser(mapColumn);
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
    /** Tablet keeps the map and the selected zone visible at the same time. */
    private void renderTabletWarehouse(){
        if(browseZone==null){browseZone="RCN";browseBay=firstBay(browseZone);}
        if(browseBay==null&&!tabletBayCollapsed)browseBay=firstBay(browseZone);
        browserTasks=scaleFixture?Collections.emptyList():directedManagement()?managementTasks():collectTasks();
        mapColumn.setPadding(dp(8),dp(10),dp(8),dp(12));
        mapScroll.setBackground(bg(0xFFFFFFFF,26,0));
        mapColumn.addView(text("Warehouse Map",21,0xFF1C1B1A,true),margin(-1,-2,4,0,4,10));
        LinearLayout results=new LinearLayout(requireContext());results.setOrientation(LinearLayout.VERTICAL);
        browserSearch(mapColumn,()->{results.removeAllViews();if(!searchText.isEmpty()||filterMode)renderBrowserResults(results);renderTabletRight();});
        mapColumn.addView(results);
        if(!searchText.isEmpty()||filterMode)renderBrowserResults(results);
        renderWarehouseHero(mapColumn);
        if(scaleFixture)renderFixtureTasks(mapColumn);else renderTasks(mapColumn);
        for(String zone:ZONES)renderTabletZoneCard(zone);
        renderTabletRight();
    }
    private String firstBay(String zone){
        TreeSet<String> bays=new TreeSet<>();
        for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone()))bays.add(l.getBay());
        return bays.isEmpty()?null:bays.first();
    }
    private void renderTabletZoneCard(String zone){
        List<WarehouseLocationEntity> bins=zoneBins(zone);double kg=stored(bins),cap=capacity(bins);
        Set<String> bays=new HashSet<>();for(WarehouseLocationEntity l:bins)bays.add(l.getBay());
        int percent=cap>0?(int)Math.round(100*kg/cap):0;
        boolean active=zone.equals(browseZone);
        LinearLayout c=card(mapColumn,active?0xFFE2F0E7:0xFFF2EDE4,20,()->{});
        c.setBackground(bg(active?0xFFE2F0E7:0xFFF2EDE4,20,active?0xFF0E6B3C:0));
        c.setPadding(dp(14),dp(16),dp(14),dp(16));
        LinearLayout h=new LinearLayout(requireContext());h.addView(text(labelZone(zone),17,0xFF0E6B3C,true),new LinearLayout.LayoutParams(0,-2,1));
        h.addView(text(percent+"%",17,0xFF1C1B1A,true));c.addView(h);
        c.addView(text(used(bins)+" of "+bins.size()+" bins · "+fmt(kg)+" kg of "+fmt(cap)+" kg · "+bays.size()+" bays built · "+zoneDesign(Arrays.asList(ZONES).indexOf(zone))+" at design",14,0xFF59544C,false),margin(-1,-2,0,6,0,10));
        int color="HELD".equals(zone)?0xFFB3402A:"STAGING".equals(zone)||"DISPATCH".equals(zone)?0xFFB88A2C:0xFF0E6B3C;
        c.addView(new CapacityBar(requireContext(),Math.max(0,Math.min(1,percent/100.0)),color),margin(-1,9,0,0,0,0));
        c.setSelected(active);c.setOnClickListener(v->browse(zone,firstBay(zone)));
    }
    private void selectTabletBin(WarehouseLocationEntity l){
        browseZone=l.getZone();browseBay=l.getBay();expandedBay=browseBay;selected=l;highlightBin=l.getCode();tabletBayCollapsed=false;
        List<String> bayKeys=new ArrayList<>();for(WarehouseLocationEntity x:zoneBins(browseZone))if(!bayKeys.contains(x.getBay()))bayKeys.add(x.getBay());
        Collections.sort(bayKeys);bayPage=Math.max(0,bayKeys.indexOf(browseBay))/3;
        tabletGridPage=tabletPageFor(l);tabletScrollToDetail=true;
        android.view.inputmethod.InputMethodManager ime=(android.view.inputmethod.InputMethodManager)requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if(mapColumn!=null){View focus=mapColumn.findFocus();if(focus!=null){ime.hideSoftInputFromWindow(focus.getWindowToken(),0);focus.clearFocus();}}
        render();
    }
    private boolean tabletScrollToDetail;
    private int tabletColumns(){
        int width=detailScroll!=null&&detailScroll.getWidth()>0?Math.round(detailScroll.getWidth()/getResources().getDisplayMetrics().density):(int)(getResources().getConfiguration().screenWidthDp*0.62);
        return Math.max(1,(width-48)/96);
    }
    private List<Integer> tabletLevels(List<WarehouseLocationEntity> bins){
        TreeSet<Integer> levels=new TreeSet<>(Collections.reverseOrder());
        for(WarehouseLocationEntity l:bins)levels.add(l.getLevel());return new ArrayList<>(levels);
    }
    private List<String> tabletRacks(List<WarehouseLocationEntity> bins){
        TreeSet<String> racks=new TreeSet<>(Comparator.comparingInt(this::numeric).thenComparing(x->x));
        for(WarehouseLocationEntity l:bins)racks.add(l.getRack());return new ArrayList<>(racks);
    }
    private int tabletPageFor(WarehouseLocationEntity l){
        List<WarehouseLocationEntity> bins=new ArrayList<>();
        for(WarehouseLocationEntity x:locations)if(x.getZone().equals(l.getZone())&&x.getBay().equals(l.getBay()))bins.add(x);
        List<String> racks=tabletRacks(bins);List<Integer> levels=tabletLevels(bins);int cols=tabletColumns();
        return Math.max(0,levels.indexOf(l.getLevel()))*((racks.size()+cols-1)/cols)+Math.max(0,racks.indexOf(l.getRack()))/cols;
    }
    private void renderTabletRight(){
        if(detailColumn==null)return;
        detailColumn.removeAllViews();detailColumn.setGravity(Gravity.TOP);
        detailColumn.setPadding(dp(16),dp(18),dp(16),dp(16));
        String zone=browseZone==null?"RCN":browseZone;
        List<WarehouseLocationEntity> bins=zoneBins(zone);
        double kg=stored(bins),cap=capacity(bins);int percent=cap>0?(int)Math.round(100*kg/cap):0;
        TreeMap<String,List<WarehouseLocationEntity>> bays=new TreeMap<>();
        for(WarehouseLocationEntity l:bins)bays.computeIfAbsent(l.getBay(),k->new ArrayList<>()).add(l);
        detailColumn.addView(text("SELECTED ZONE",12,0xFF8C867C,true));
        LinearLayout title=new LinearLayout(requireContext());title.addView(text(labelZone(zone),22,0xFF0E6B3C,true),new LinearLayout.LayoutParams(0,-2,1));title.addView(text(percent+"%",18,0xFF1C1B1A,true));detailColumn.addView(title);
        detailColumn.addView(text(used(bins)+" of "+bins.size()+" bins · "+fmt(kg)+" kg of "+fmt(cap)+" kg · "+bays.size()+" bays built · "+zoneDesign(Arrays.asList(ZONES).indexOf(zone))+" at design",14,0xFF59544C,false),margin(-1,-2,0,6,0,12));
        detailColumn.addView(new CapacityBar(requireContext(),Math.max(0,Math.min(1,percent/100.0)),"HELD".equals(zone)?0xFFB3402A:0xFF0E6B3C),margin(-1,9,0,0,0,14));
        detailColumn.addView(text("BAYS · "+bays.size()+" BUILT",12,0xFF8C867C,true),margin(-1,-2,0,0,0,10));
        if(bays.isEmpty())detailColumn.addView(text("No bays built · "+syncLabel(),14,0xFF625D55,false));
        int start=Math.min(bayPage*3,Math.max(0,bays.size()-1)),i=0;
        for(Map.Entry<String,List<WarehouseLocationEntity>> entry:bays.entrySet()){
            if(i++<start)continue;if(i>start+3)break;
            String bay=entry.getKey();List<WarehouseLocationEntity> items=entry.getValue();boolean open=bay.equals(browseBay);
            LinearLayout c=card(detailColumn,0xFFF2EDE4,20,()->{});c.setPadding(dp(16),dp(14),dp(16),dp(14));
            LinearLayout row=new LinearLayout(requireContext());row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(text("Bay "+bayName(zone,bay),17,0xFF1C1B1A,true));
            row.addView(browserPill(designation(items),0xFFE2F0E7,0xFF0E6B3C),margin(-2,-2,8,0,0,0));
            row.addView(new View(requireContext()),new LinearLayout.LayoutParams(0,1,1));
            row.addView(text(open?"⌄":"›",20,0xFF8C867C,true),new LinearLayout.LayoutParams(-2,-2));
            c.addView(row);
            long oldest=Long.MAX_VALUE;for(WarehouseLocationEntity l:items)oldest=Math.min(oldest,received(l));
            c.addView(text(used(items)+" of "+items.size()+" bins · "+fmt(stored(items))+" kg · "+(items.size()-used(items))+" free"+(oldest==Long.MAX_VALUE?"":" · oldest "+age(oldest)),14,0xFF59544C,false),margin(-1,-2,0,5,0,0));
            for(WarehouseTask task:browserTasks)if(task.blocked&&"PUTAWAY".equals(task.kind)&&zone.equals(targetZone(task.batch))
                    &&(designation(items).equals(programme(task.batch))||"Mixed".equals(designation(items)))){
                TextView warning=text("Blocked · "+task.detail,13,0xFFB3402A,true);c.addView(warning);warning.setOnClickListener(v->showBlockedTask(task));
            }
            if(open){
                TreeMap<String,Integer> mix=new TreeMap<>();
                for(WarehouseLocationEntity l:items){QualityBatchEntity b=batches.get(l.getCurrentBatchId());String grade=b==null?"empty":locationGradeLabel(l,b);mix.put(grade,mix.getOrDefault(grade,0)+1);}
                List<String> labels=new ArrayList<>();for(Map.Entry<String,Integer> m:mix.entrySet())labels.add(m.getValue()+" "+m.getKey());
                c.addView(text(String.join(" · ",labels)+" — open below.",14,0xFF403C36,false),margin(-1,-2,0,10,0,0));
            }
            c.setOnClickListener(v->{browseBay=open?null:bay;tabletBayCollapsed=open;expandedBay=browseBay;selected=null;tabletGridPage=0;highlightBin=null;renderTabletRight();});
        }
        if(bays.size()>3)browserPages(detailColumn,bayPage,bays.size(),3,p->{bayPage=p;renderTabletRight();});
        if(browseBay!=null&&bays.containsKey(browseBay))renderTabletGrid(zone,browseBay,bays.get(browseBay));
        if(selected!=null){
            WarehouseLocationEntity fresh=null;for(WarehouseLocationEntity l:locations)if(l.getCode().equals(selected.getCode())){fresh=l;break;}
            if(fresh!=null){selected=fresh;renderTabletBinDetail(fresh);}
        }
        if(tabletScrollToDetail&&selected!=null&&detailScroll!=null){
            tabletScrollToDetail=false;View target=detailColumn.findViewWithTag("tablet-bin-detail");
            if(target!=null)detailScroll.post(()->{if(target.getParent()!=null){android.graphics.Rect r=new android.graphics.Rect(0,0,target.getWidth(),target.getHeight());detailScroll.offsetDescendantRectToMyCoords(target,r);detailScroll.smoothScrollTo(0,r.top);}});
        }
    }
    private void renderTabletGrid(String zone,String bay,List<WarehouseLocationEntity> bins){
        List<String> racks=tabletRacks(bins);List<Integer> levels=tabletLevels(bins);
        int cols=tabletColumns(),chunks=Math.max(1,(racks.size()+cols-1)/cols),pages=Math.max(1,chunks*levels.size());
        tabletGridPage=Math.min(tabletGridPage,pages-1);
        int level=levels.get(tabletGridPage/chunks),start=(tabletGridPage%chunks)*cols,end=Math.min(racks.size(),start+cols);
        LinearLayout grid=card(detailColumn,0xFFF2EDE4,20,()->{});grid.setPadding(dp(12),dp(14),dp(12),dp(14));
        LinearLayout h=new LinearLayout(requireContext());h.addView(text("Bay "+bayName(zone,bay)+" · "+designation(bins),16,0xFF0E6B3C,true),new LinearLayout.LayoutParams(0,-2,1));
        h.addView(text("Racks "+racks.get(start)+"–"+racks.get(end-1)+" · Level "+level,13,0xFF1C1B1A,true));grid.addView(h);
        LinearLayout row=new LinearLayout(requireContext());row.setBaselineAligned(false);
        grid.addView(row,margin(-1,-2,0,10,0,0));
        for(int i=start;i<end;i++){
            WarehouseLocationEntity found=null;for(WarehouseLocationEntity l:bins)if(l.getLevel()==level&&racks.get(i).equals(l.getRack())){found=l;break;}
            View cell=found==null?new View(requireContext()):tabletBinCell(found);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),0,dp(2),0);row.addView(cell,lp);
        }
        for(int i=end-start;i<cols;i++)row.addView(new View(requireContext()),new LinearLayout.LayoutParams(0,1,1));
        browserPages(grid,tabletGridPage,pages,1,p->{tabletGridPage=p;renderTabletRight();});
    }
    private View tabletBinCell(WarehouseLocationEntity l){
        QualityBatchEntity b=batches.get(l.getCurrentBatchId());boolean held="HELD".equals(l.getZone()),empty=b==null;
        LinearLayout cell=new LinearLayout(requireContext());cell.setOrientation(LinearLayout.VERTICAL);cell.setPadding(dp(8),dp(10),dp(8),dp(10));cell.setMinimumHeight(dp(112));
        int fill=empty?0xFFF7F3E9:held?0xFFF9E3DE:"ORG".equals(programme(b))?0xFFE2F0E7:0xFFF3EAD8;
        GradientDrawable background=empty?indicator(fill,0xFFD8CBB5,true):bg(fill,14,held?0xFFB3402A:0xFFB7D6C4);
        if(selected!=null&&l.getCode().equals(selected.getCode())||l.getCode().equals(highlightBin))background.setStroke(dp(2),0xFF1C1B1A);
        cell.setBackground(background);
        int fg=held?0xFFB3402A:empty?0xFF8C867C:0xFF0E6B3C;
        cell.addView(text(shortCode(l.getCode()),13,fg,true));
        cell.addView(text(empty?"Empty":locationGradeLabel(l,b),14,fg,true));
        cell.addView(text(empty?"—":com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b)),12,fg,true));
        WarehousePartEntity part=partsByCode.get(l.getCode());
        String qty=part==null?"":(part.totalParts>1?part.partIndex+" of "+part.totalParts+" · ":part.bags+(b!=null&&isPacked(b)?" cartons · ":" bags · "));
        cell.addView(text(empty?fmt(practical(l))+" kg free":qty+fmt(binWeight(l,b))+" kg",12,0xFF59544C,false));
        if(!empty)cell.addView(new CapacityBar(requireContext(),Math.max(0,Math.min(1,binWeight(l,b)/Math.max(1,practical(l)))),fg),margin(-1,6,0,5,0,0));
        cell.setOnClickListener(v->selectTabletBin(l));return cell;
    }
    private void renderTabletBinDetail(WarehouseLocationEntity l){
        QualityBatchEntity b=batches.get(l.getCurrentBatchId());
        LinearLayout detail=new LinearLayout(requireContext());detail.setOrientation(LinearLayout.VERTICAL);detail.setTag("tablet-bin-detail");
        detailColumn.addView(detail);
        View divider=new View(requireContext());divider.setBackgroundColor(0xFFE8DDC9);detail.addView(divider,margin(-1,1,0,0,0,14));
        detail.addView(text("BIN DETAIL",12,0xFF8C867C,true));
        detail.addView(text(l.getCode(),24,0xFF1C1B1A,true),margin(-1,-2,0,4,0,4));
        detail.addView(text(labelZone(l.getZone())+" · Bay "+l.getBay()+" · "+programmeDesignation(l)+" · Rack "+l.getRack()+" · Level "+l.getLevel(),14,0xFF59544C,false),margin(-1,-2,0,0,0,12));
        LinearLayout stats=new LinearLayout(requireContext());
        addStat(stats,"Lot",b==null?"Empty":com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b)),true);
        addStat(stats,"Grade",b==null?"—":locationGradeLabel(l,b),false);
        addStat(stats,"Stored",fmt(b==null?0:binWeight(l,b))+" kg",false);
        detail.addView(stats,margin(-1,-2,0,0,0,14));
        if(b!=null&&(AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles())
                ||session.getUserRole()==UserEntity.UserRole.QC_OFFICER&&"HELD".equals(l.getZone())))
            addPrintedLabels(detail,l,b,partsByCode.get(l.getCode()));
        else if(b==null&&AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles()))addEmptyRackPlate(detail,l);
        LinearLayout history=card(detail,0xFFF2EDE4,20,()->{});history.setPadding(dp(14),dp(14),dp(14),dp(14));
        history.addView(text("Movement history",17,0xFF1C1B1A,true));
        List<WarehouseMoveEntity> moves=historyFor(l);
        if(moves.isEmpty())history.addView(text("No movement history yet",14,0xFF625D55,false),margin(-1,-2,0,8,0,0));
        for(WarehouseMoveEntity m:moves){
            history.addView(text(movementKind(m),15,0xFF1C1B1A,true),margin(-1,-2,0,10,0,0));
            history.addView(text(date(m.getMovedAt())+" · "+m.getShift()+" · "+m.getMovedBy()+(m.getReason()==null?"":" · "+m.getReason()),13,0xFF625D55,false));
        }
        LinearLayout actions=new LinearLayout(requireContext());
        boolean confirm=AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles());
        if(b!=null&&canOpenFullDetail(b)){
            Button full=dispatchActionButton("Full details",false);
            actions.addView(full,new LinearLayout.LayoutParams(0,dp(52),1));
            full.setOnClickListener(v->openFullDetail(b));
        }
        if(b!=null&&"DISPATCH".equals(l.getZone())&&confirm&&!disposed(b)&&!rejectInReady(l,b)){
            if(approvedOfferFor(b)!=null){
                Button dispatch=dispatchActionButton("Confirm dispatch",true);
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1);
                if(actions.getChildCount()>0)p.leftMargin=dp(8);
                actions.addView(dispatch,p);dispatch.setOnClickListener(v->confirmDispatch(b,l));
            }else{
                detail.addView(saleStateView(b),
                        margin(-1,-2,0,8,0,0));
            }
        }
        if(b!=null&&confirm&&!disposed(b)&&!rejectInReady(l,b)&&!"HELD".equals(l.getZone())&&!"DISPATCH".equals(l.getZone())){
            Button move=dispatchActionButton("Move batch",true);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1);if(actions.getChildCount()>0)p.leftMargin=dp(8);actions.addView(move,p);move.setOnClickListener(v->showMove(b,l));
        }
        if(b!=null&&AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles())){
            Button print=dispatchActionButton("Reprint label",false);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1);if(actions.getChildCount()>0)p.leftMargin=dp(8);actions.addView(print,p);print.setOnClickListener(v->openBinLabels(l,b,true));
        }
        if(actions.getChildCount()>0)detail.addView(actions,margin(-1,-2,0,10,0,10));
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
    private int tabletGridPage;
    private boolean tabletBayCollapsed;
    private String highlightBin;
    private String browseZone, browseBay, expandedBay, searchText="", filterZone="", filterBay="", filterProgramme="", filterGrade="", filterState="", filterAge="";
    private boolean filterMode;
    private List<WarehouseTask> browserTasks=Collections.emptyList();
    private int bayPage, rackPage, resultPage;
    private String bayProgrammeFilter="";
    private boolean bayFreeOnly;
    private static final int BAYS_PER_PAGE=10, RESULTS_PER_PAGE=10;
    private long warehouseSyncedAt(){return requireContext().getSharedPreferences("warehouse_read",0).getLong("locations_"+farmId,0);}
    private String syncLabel(){if(scaleFixture)return "SIMULATION · in-memory scale fixture";long at=warehouseSyncedAt();return at==0?"Not synced yet":"Last synced · "+date(at)+" "+new java.text.SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(at));}
    private void browse(String zone,String bay){
        if(tablet){
            browseZone=zone==null?"RCN":zone;browseBay=bay;expandedBay=bay;bayPage=0;
            tabletGridPage=0;tabletBayCollapsed=false;selected=null;highlightBin=null;
            if(detailScroll!=null)detailScroll.scrollTo(0,0);render();return;
        }
        bayProgrammeFilter="";bayFreeOnly=false;browseZone=zone;browseBay=bay;expandedBay=null;rackPage=0;bayPage=0;searchText="";filterMode=false;resultPage=0;selected=null;mapScrollY=0;restoringMap=true;render();}
    private double practical(WarehouseLocationEntity l){return WarehouseSplitPlanner.practicalCapacity(l);}
    private double stored(List<WarehouseLocationEntity> ls){double n=0;for(WarehouseLocationEntity l:ls){QualityBatchEntity b=batches.get(l.getCurrentBatchId());if(b!=null)n+=binWeight(l,b);}return n;}
    private int used(List<WarehouseLocationEntity> ls){int n=0;for(WarehouseLocationEntity l:ls)if(l.getCurrentBatchId()!=null)n++;return n;}
    private double capacity(List<WarehouseLocationEntity> ls){double n=0;for(WarehouseLocationEntity l:ls)n+=practical(l);return n;}
    private long received(WarehouseLocationEntity l){QualityBatchEntity b=batches.get(l.getCurrentBatchId());return b==null?Long.MAX_VALUE:b.getProcessingDate();}
    private String programmeOf(WarehouseLocationEntity l){return l.getProgrammeRestriction()==null?"ANY":l.getProgrammeRestriction().toUpperCase(Locale.ROOT);}
    private int zoneDesign(int i){return new int[]{174,10,34,6,20}[i];}
    private String bayName(String zone,String bay){String prefix=new String[]{"RCN","STG","FIN","HELD","DSP"}[Arrays.asList(ZONES).indexOf(zone)];return bay.length()==1?prefix+"-"+bay:prefix+"-"+bay;}
    private String designation(List<WarehouseLocationEntity> ls){Set<String> p=new TreeSet<>();for(WarehouseLocationEntity l:ls)p.add(programmeOf(l));return p.size()==1&&!p.contains("ANY")?p.iterator().next():"Mixed";}
    private TextView browserPill(String label,int color,int fg){TextView t=text(label,12,fg,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(5),dp(10),dp(5));t.setBackground(bg(color,999,0));return t;}
    private void browserSearch(LinearLayout host,Runnable refreshResults){
        LinearLayout search=new LinearLayout(requireContext());search.setGravity(Gravity.CENTER_VERTICAL);
        search.setPadding(dp(14),0,dp(12),0);search.setBackground(bg(tablet?0xFFF2EDE4:0xFFFFFFFF,28,0xFFE8DDC9));
        search.addView(text("⌕",23,0xFF0E6B3C,true),margin(-2,-2,0,0,10,0));
        EditText input=new EditText(requireContext());input.setSingleLine(true);input.setTextSize(16);
        input.setTextColor(0xFF1C1B1A);input.setHintTextColor(0xFF59544C);
        input.setHint("Search lot, bin or supplier");input.setBackgroundColor(0x00000000);
        input.setPadding(0,0,0,0);input.setText(searchText);input.setSelection(input.length());
        search.addView(input,new LinearLayout.LayoutParams(0,-1,1));
        host.addView(search,margin(-1,52,0,0,0,12));
        final Runnable refresh=()->{if(isAdded()){resultPage=0;mapScrollY=0;refreshResults.run();}};
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                searchText=s.toString().trim();filterMode=false;
                filterZone=filterBay=filterProgramme=filterGrade=filterState=filterAge="";
                input.removeCallbacks(refresh);input.postDelayed(refresh,200);
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        input.setOnEditorActionListener((v,action,event)->{
            ((android.view.inputmethod.InputMethodManager)requireContext().getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(input.getWindowToken(),0);
            input.clearFocus();input.removeCallbacks(refresh);refresh.run();return true;
        });
        if(!tablet&&(browseBay!=null||filterMode||!searchText.isEmpty())){
            HorizontalScrollView scroll=new HorizontalScrollView(requireContext());scroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chips=new LinearLayout(requireContext());scroll.addView(chips);
            Button filters=button("Filters",false);chips.addView(filters,new LinearLayout.LayoutParams(-2,dp(44)));filters.setOnClickListener(v->openBrowserFilters());
            for(String label:new String[]{filterZone.isEmpty()?"":labelZone(filterZone),filterBay,filterProgramme,filterGrade,filterState,filterAge})if(!label.isEmpty()){
                TextView chip=browserPill(label,0xFF1C1B1A,0xFFFFFFFF);
                chips.addView(chip,margin(-2,38,6,3,0,3));chip.setOnClickListener(v->openBrowserFilters());
            }
            if(filterMode){Button clear=button("Clear all",false);chips.addView(clear,margin(-2,44,6,0,0,0));clear.setOnClickListener(v->clearBrowserSearch());}
            host.addView(scroll,margin(-1,-2,0,0,0,10));
        }
    }
    private void openBrowserFilters(){
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        String[] zoneOptions={"All zones","RCN store","Processing staging","Finished kernels","Held / quarantine","Dispatch"};
        TreeSet<String> bays=new TreeSet<>();for(WarehouseLocationEntity l:locations)bays.add(bayName(l.getZone(),l.getBay()));
        List<String> bayOptions=new ArrayList<>();bayOptions.add("All bays");bayOptions.addAll(bays);
        Spinner zone=picker(requireContext(),zoneOptions),bay=picker(requireContext(),bayOptions.toArray(new String[0])),
                programme=picker(requireContext(),new String[]{"All programmes","ORG","CONV"}),
                grade=picker(requireContext(),new String[]{"All grades","Premium","Standard","W-grade","HELD — FAIL","Re-graded"}),
                state=picker(requireContext(),new String[]{"All states","Occupied","Empty","Held","Blocked-target"}),
                age=picker(requireContext(),new String[]{"All ages","Oldest first","FIFO head"});
        zone.setSelection(filterZone.isEmpty()?0:indexOf(ZONES,filterZone)+1);
        bay.setSelection(Math.max(0,bayOptions.indexOf(filterBay)));
        programme.setSelection(indexOf(new String[]{"All programmes","ORG","CONV"},filterProgramme));
        grade.setSelection(indexOf(new String[]{"All grades","Premium","Standard","W-grade","HELD — FAIL","Re-graded"},filterGrade));
        state.setSelection(indexOf(new String[]{"All states","Occupied","Empty","Held","Blocked-target"},filterState));
        age.setSelection(indexOf(new String[]{"All ages","Oldest first","FIFO head"},filterAge));
        form.addView(field(requireContext(),"Zone",zone));form.addView(field(requireContext(),"Bay",bay));form.addView(field(requireContext(),"Programme",programme));
        form.addView(field(requireContext(),"Grade",grade));form.addView(field(requireContext(),"State",state));form.addView(field(requireContext(),"Age / FIFO",age));
        WarehouseSheet.showScrollableActions(requireActivity(),"Filter bins","Combine filters",form,"Cancel","Apply filters",dialog->{
            filterZone=zone.getSelectedItemPosition()==0?"":ZONES[zone.getSelectedItemPosition()-1];
            filterBay=bay.getSelectedItemPosition()==0?"":String.valueOf(bay.getSelectedItem());
            filterProgramme=programme.getSelectedItemPosition()==0?"":String.valueOf(programme.getSelectedItem());
            filterGrade=grade.getSelectedItemPosition()==0?"":String.valueOf(grade.getSelectedItem());
            filterState=state.getSelectedItemPosition()==0?"":String.valueOf(state.getSelectedItem());
            filterAge=age.getSelectedItemPosition()==0?"":String.valueOf(age.getSelectedItem());
            filterMode=true;searchText="";resultPage=0;if(!tablet)selected=null;mapScrollY=0;restoringMap=true;render();return true;
        });
    }
    private void clearBrowserSearch(){searchText="";filterMode=false;filterZone=filterBay=filterProgramme=filterGrade=filterState=filterAge="";resultPage=0;mapScrollY=0;restoringMap=true;render();}
    private void renderBrowser(LinearLayout host){
        browserTasks=scaleFixture?Collections.emptyList():directedManagement()?managementTasks():collectTasks();
        LinearLayout body=new LinearLayout(requireContext());body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout searchHost=host;
        if(browseZone==null)searchHost=renderSummary(host);
        // An open bay keeps its back control and physical bin grid in view.
        if(browseBay==null){
            int searchIndex=searchHost.getChildCount();
            browserSearch(searchHost,()->{body.removeAllViews();renderBrowserContent(body);});
            if(browseZone==null){
                View search=searchHost.getChildAt(searchIndex);
                LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)search.getLayoutParams();
                lp.topMargin=dp(12);lp.bottomMargin=0;search.setLayoutParams(lp);
            }
        }
        host.addView(body,new LinearLayout.LayoutParams(-1,-2));
        renderBrowserContent(body);
    }
    private void renderBrowserContent(LinearLayout host){
        if(scaleFixture)host.addView(text("SIMULATION · scale fixture",13,0xFFB3402A,true),margin(-1,-2,0,0,0,8));
        if(highlightedBatch!=null&&!driver()&&browseZone!=null&&!scaleFixture)renderTasks(host);
        if(!searchText.isEmpty()||filterMode){renderBrowserResults(host);return;}
        if(browseZone==null){
            renderWarehouseHero(host);
            if(!scaleFixture)renderTasks(host);
            else renderFixtureTasks(host);
            for(String zone:ZONES)renderZoneCard(host,zone);
        }else{
            TextView back=text("‹  "+(browseBay==null?"Warehouse summary":"Back to "+labelZone(browseZone)+" bays"),14,0xFF0E6B3C,true);
            host.addView(back,margin(-1,44,0,0,0,8));back.setGravity(Gravity.CENTER_VERTICAL);
            back.setOnClickListener(v->{if(browseBay!=null)browse(browseZone,null);else browse(null,null);});
            if(browseBay==null)renderBayList(host,browseZone);else renderOpenBay(host,browseZone,browseBay);
        }
    }
    private List<WarehouseLocationEntity> zoneBins(String zone){List<WarehouseLocationEntity> out=new ArrayList<>();for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone()))out.add(l);return out;}
    private void showBlockedTask(WarehouseTask task){
        LinearLayout body=new LinearLayout(requireContext());body.setOrientation(LinearLayout.VERTICAL);
        body.addView(text(task.title+" · "+task.detail,16,0xFFB3402A,true));
        WarehouseSheet.show(requireActivity(),"Blocked warehouse task","Warehouse",body,"Close","Dismiss",dialog->true);
    }
    private void renderOperatorStaging(LinearLayout host){
        host.addView(text("Stage 2 · Processing staging",18,0xFF0E6B3C,true),margin(-1,-2,0,0,0,10));
        if(!stageTwoOperator){host.addView(text("Staging release requires an operator assigned to Stage 2 or all stages.",14,0xFF625D55,false));return;}
        boolean any=false;
        for(WarehouseLocationEntity bin:locations)if("STAGING".equals(bin.getZone())&&bin.getCurrentBatchId()!=null){
            QualityBatchEntity batch=batches.get(bin.getCurrentBatchId());if(batch==null)continue;any=true;
            LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(16),dp(16),dp(16));
            c.addView(text(bin.getCode()+" · "+com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch)),16,0xFF1C1B1A,true));
            c.addView(text(fmt(binWeight(bin,batch))+" kg · "+programme(batch),14,0xFF625D55,false));
            Button release=button("Empty bin to Stage 2",true);c.addView(release,margin(-1,48,0,8,0,0));
            release.setOnClickListener(v->showStagingRelease(batch,bin));
        }
        if(!any)host.addView(text("No staging pallets awaiting release · "+syncLabel(),14,0xFF625D55,false));
    }
    private void renderWarehouseHero(LinearLayout host){
        double kg=stored(locations),cap=capacity(locations);int count=used(locations);
        LinearLayout hero=card(host,0xFF0E6B3C,24,()->{});hero.setPadding(dp(20),dp(24),dp(20),dp(24));hero.setMinimumHeight(dp(160));
        hero.addView(text("Warehouse · Built capacity",14,0xFFDBEFE3,true));
        TextView headline=text("",30,0xFFFFFFFF,true);
        android.text.SpannableString amount=new android.text.SpannableString(fmt(kg)+" kg stored");
        int unitStart=fmt(kg).length();
        amount.setSpan(new android.text.style.RelativeSizeSpan(0.55f),unitStart,amount.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        headline.setText(amount);
        hero.addView(headline,margin(-1,-2,0,6,0,5));
        hero.addView(text((cap>0?Math.round(kg/cap*100):0)+"% of "+fmt(cap)+" kg built · "+count+" of "+locations.size()+" bins occupied",14,0xFFFFFFFF,false));
        hero.addView(text("Design capacity 10,067 MT · bays are added as needed",13,0xFFDBEFE3,false),margin(-1,-2,0,6,0,0));
        for(WarehouseTask task:browserTasks)if(task.blocked){
            TextView blocked=browserPill("●  "+task.detail,0xFFF9E3DE,0xFFB3402A);host.addView(blocked,margin(-2,-2,0,0,0,8));
            blocked.setOnClickListener(v->showBlockedTask(task));
        }
        LinearLayout pills=new LinearLayout(requireContext());pills.setGravity(Gravity.CENTER_VERTICAL);
        pills.addView(browserPill("●  "+heldCount()+" Held bins",0xFFF3EAD8,0xFF806323));
        long oldest=Long.MAX_VALUE;for(WarehouseLocationEntity l:locations)if("RCN".equals(l.getZone())&&l.getCurrentBatchId()!=null)oldest=Math.min(oldest,received(l));
        if(oldest!=Long.MAX_VALUE){LinearLayout.LayoutParams p=margin(-2,-2,6,0,0,0);pills.addView(browserPill("●  FIFO head · "+age(oldest),0xFFE2F0E7,0xFF0E6B3C),p);}
        if(tablet){host.addView(text(syncLabel(),12,0xFF625D55,false),margin(-1,-2,0,0,0,10));return;}
        host.addView(pills,margin(-1,-2,0,0,0,10));
        host.addView(text(syncLabel(),12,0xFF625D55,false),margin(-1,-2,0,0,0,10));
    }
    private void renderZoneCard(LinearLayout host,String zone){
        List<WarehouseLocationEntity> ls=zoneBins(zone);double kg=stored(ls),cap=capacity(ls);Set<String> bays=new HashSet<>();for(WarehouseLocationEntity l:ls)bays.add(l.getBay());
        int percent=cap>0?(int)Math.round(100*kg/cap):0;
        LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(16),dp(16),dp(16));
        LinearLayout h=new LinearLayout(requireContext());h.addView(text(labelZone(zone),17,0xFF0E6B3C,true),new LinearLayout.LayoutParams(0,-2,1));h.addView(text(percent+"%",17,0xFF1C1B1A,true));c.addView(h);
        c.addView(text(used(ls)+" of "+ls.size()+" bins · "+fmt(kg)+" kg of "+fmt(cap)+" kg · "+bays.size()+" bays built · "+zoneDesign(Arrays.asList(ZONES).indexOf(zone))+" at design",14,0xFF625D55,false),margin(-1,-2,0,6,0,10));
        c.addView(new CapacityBar(requireContext(),Math.min(1,Math.max(0,percent/100.0)),"STAGING".equals(zone)||"DISPATCH".equals(zone)?0xFFB88A2C:0xFF0E6B3C),margin(-1,9,0,0,0,0));
        c.setOnClickListener(v->browse(zone,null));
    }
    private void renderBayList(LinearLayout host,String zone){
        List<WarehouseLocationEntity> ls=zoneBins(zone);TreeMap<String,List<WarehouseLocationEntity>> bays=new TreeMap<>();
        for(WarehouseLocationEntity l:ls)bays.computeIfAbsent(l.getBay(),k->new ArrayList<>()).add(l);
        HorizontalScrollView filterScroll=new HorizontalScrollView(requireContext());filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips=new LinearLayout(requireContext());filterScroll.addView(chips);
        for(String label:new String[]{"All bays","ORG","CONV","Has free bins"}){
            boolean active="All bays".equals(label)?bayProgrammeFilter.isEmpty()&&!bayFreeOnly:
                    "Has free bins".equals(label)?bayFreeOnly:label.equals(bayProgrammeFilter);
            TextView chip=browserPill(label,active?0xFF1C1B1A:0xFFF6F1E7,active?0xFFFFFFFF:0xFF59544C);
            chips.addView(chip,margin(-2,40,0,0,6,0));
            chip.setOnClickListener(v->{if("All bays".equals(label)){bayProgrammeFilter="";bayFreeOnly=false;}
                else if("Has free bins".equals(label))bayFreeOnly=!bayFreeOnly;
                else bayProgrammeFilter=label.equals(bayProgrammeFilter)?"":label;
                bayPage=0;expandedBay=null;render();});
        }
        TextView more=browserPill("Filters",0xFFF6F1E7,0xFF59544C);
        chips.addView(more,margin(-2,40,0,0,6,0));more.setOnClickListener(v->openBrowserFilters());
        host.addView(filterScroll,margin(-1,-2,0,0,0,10));
        bays.entrySet().removeIf(e->(!bayProgrammeFilter.isEmpty()&&!bayProgrammeFilter.equals(designation(e.getValue()))&&!(mixedZone(zone)&&"Mixed".equals(designation(e.getValue()))))
                ||(bayFreeOnly&&used(e.getValue())==e.getValue().size()));
        host.addView(text(labelZone(zone)+" · "+bays.size()+" bays built · "+used(ls)+" of "+ls.size()+" bins · "+fmt(stored(ls))+" kg",13,0xFF625D55,true),margin(-1,-2,0,0,0,10));
        host.addView(text(syncLabel(),12,0xFF625D55,false),margin(-1,-2,0,0,0,8));
        if(bays.isEmpty()){host.addView(text("No bays built · "+syncLabel(),14,0xFF625D55,false));return;}
        List<String> keys=new ArrayList<>(bays.keySet());int start=Math.min(bayPage*BAYS_PER_PAGE,Math.max(0,keys.size()-1));
        for(int i=start;i<Math.min(keys.size(),start+BAYS_PER_PAGE);i++){
            String bay=keys.get(i);List<WarehouseLocationEntity> bins=bays.get(bay);int occupied=used(bins);long oldest=Long.MAX_VALUE;
            for(WarehouseLocationEntity l:bins)oldest=Math.min(oldest,received(l));
            LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(14),dp(16),dp(14));
            LinearLayout row=new LinearLayout(requireContext());row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(text("Bay "+bayName(zone,bay),16,0xFF1C1B1A,true));row.addView(browserPill(designation(bins),"ORG".equals(designation(bins))?0xFFE2F0E7:0xFFF3EAD8,"ORG".equals(designation(bins))?0xFF0E6B3C:0xFF806323),margin(-2,-2,6,0,0,0));
            View spacer=new View(requireContext());row.addView(spacer,new LinearLayout.LayoutParams(0,1,1));
            TextView openArrow=text("›",22,0xFF625D55,true);openArrow.setGravity(Gravity.CENTER);
            openArrow.setContentDescription("Open bay "+bayName(zone,bay));row.addView(openArrow,new LinearLayout.LayoutParams(dp(40),dp(40)));
            openArrow.setOnClickListener(v->browse(zone,bay));c.addView(row);
            boolean fifo=false;String pr=designation(bins);
            if(oldest!=Long.MAX_VALUE)for(WarehouseLocationEntity x:ls)if(programmeOf(x).equals(pr)&&received(x)==oldest){fifo=true;break;}
            c.addView(text(occupied+" of "+bins.size()+" bins · "+fmt(stored(bins))+" kg · "+(bins.size()-occupied)+" free"+(oldest==Long.MAX_VALUE?"":" · oldest "+age(oldest))+(fifo?" · FIFO head":"")+("HELD".equals(zone)?" · Held":""),14,0xFF625D55,false),margin(-1,-2,0,5,0,0));
            for(WarehouseTask task:browserTasks)if(task.blocked&&"PUTAWAY".equals(task.kind)
                    &&zone.equals(targetZone(task.batch))&&(pr.equals(programme(task.batch))||"Mixed".equals(pr))){
                TextView warning=text("Blocked · "+task.detail,13,0xFFB3402A,true);
                c.addView(warning,margin(-1,-2,0,6,0,0));warning.setOnClickListener(v->showBlockedTask(task));
            }
            if(bay.equals(expandedBay)){
                TreeMap<String,Integer> mix=new TreeMap<>();for(WarehouseLocationEntity l:bins){QualityBatchEntity b=batches.get(l.getCurrentBatchId());String g=b==null?"empty":locationGradeLabel(l,b);mix.put(g,mix.getOrDefault(g,0)+1);}
                List<String> parts=new ArrayList<>();for(Map.Entry<String,Integer> e:mix.entrySet())parts.add(e.getValue()+" "+e.getKey());
                c.addView(text(String.join(" · ",parts),14,0xFF403C36,false),margin(-1,-2,0,10,0,8));
                Button open=button("Open bay",true);c.addView(open);open.setOnClickListener(v->browse(zone,bay));
            }
            c.setOnClickListener(v->{expandedBay=bay.equals(expandedBay)?null:bay;render();});
        }
        browserPages(host,bayPage,keys.size(),BAYS_PER_PAGE,p->{bayPage=p;mapScrollY=0;restoringMap=true;render();});
    }
    private interface PageChange{void change(int page);}
    private void browserPages(LinearLayout host,int page,int total,int size,PageChange action){
        int pages=Math.max(1,(total+size-1)/size);host.addView(text("Page "+(page+1)+" of "+pages+" · "+total+" matches",13,0xFF625D55,false),margin(-1,-2,0,0,0,8));
        if(pages<=1)return;LinearLayout row=new LinearLayout(requireContext());Button prev=button("Previous",false),next=button("Next",false);
        prev.setEnabled(page>0);next.setEnabled(page+1<pages);prev.setOnClickListener(v->action.change(page-1));next.setOnClickListener(v->action.change(page+1));
        row.addView(prev,new LinearLayout.LayoutParams(0,dp(44),1));row.addView(next,new LinearLayout.LayoutParams(0,dp(44),1));host.addView(row,margin(-1,-2,0,0,0,12));
    }
    private int racksPerPage(){int available=getResources().getConfiguration().screenWidthDp;if(tablet)available=(int)(available*.58f);return Math.max(1,Math.min(tablet?4:3,(available-64)/96));}
    private void renderOpenBay(LinearLayout host,String zone,String bay){
        List<WarehouseLocationEntity> bins=new ArrayList<>();for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone())&&bay.equals(l.getBay()))bins.add(l);
        TreeSet<String> rackSet=new TreeSet<>(Comparator.comparingInt(this::numeric));TreeSet<Integer> levels=new TreeSet<>(Comparator.reverseOrder());
        for(WarehouseLocationEntity l:bins){rackSet.add(l.getRack());levels.add(l.getLevel());}
        List<String> racks=new ArrayList<>(rackSet);
        int per=racksPerPage();int start=Math.min(rackPage*per,Math.max(0,racks.size()-1));
        LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(12),dp(14),dp(12),dp(14));
        c.addView(text("Bay "+bayName(zone,bay)+"  ·  "+designation(bins)+"  ·  "+used(bins)+" of "+bins.size(),17,0xFF0E6B3C,true));
        if(canDeleteEntireBay()&&!bins.isEmpty()){
            Button delete=button("Delete bay",false);
            delete.setTextColor(0xFFB3402A);
            c.addView(delete);
            delete.setOnClickListener(v->confirmDeleteBay(zone,bay));
        }
        c.addView(text(fmt(stored(bins))+" kg · "+(bins.size()-used(bins))+" free · "+fmt(bins.isEmpty()?0:practical(bins.get(0)))+" kg/bin practical",13,0xFF625D55,false),margin(-1,-2,0,4,0,8));
        List<String> shown=racks.subList(start,Math.min(racks.size(),start+per));
        for(int level:levels){
            c.addView(text("LEVEL "+level,12,0xFF8C867C,true),margin(-1,-2,0,10,0,6));
            LinearLayout row=new LinearLayout(requireContext());row.setBaselineAligned(false);
            for(String rack:shown){WarehouseLocationEntity found=null;for(WarehouseLocationEntity l:bins)if(rack.equals(l.getRack())&&level==l.getLevel())found=l;
                View cell=found==null?new View(requireContext()):binCell(found);cell.setMinimumHeight(dp(116));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(cell,lp);}
            for(int i=shown.size();i<per;i++)row.addView(new View(requireContext()),new LinearLayout.LayoutParams(0,1,1));c.addView(row);
        }
        browserPages(c,rackPage,racks.size(),per,p->{rackPage=p;render();});
    }
    private void renderBrowserResults(LinearLayout host){
        if(!tablet&&!filterMode&&!searchText.isEmpty()){
            Button filters=button("Filters",false);host.addView(filters,margin(-2,44,0,0,0,8));
            filters.setOnClickListener(v->openBrowserFilters());
        }
        TextView clear=text(tablet?"Clear search":"Clear search and filters",14,0xFF0E6B3C,true);host.addView(clear,margin(-1,40,0,0,0,8));clear.setOnClickListener(v->clearBrowserSearch());
        String q=searchText.toUpperCase(Locale.ROOT).trim();List<WarehouseLocationEntity> matches=new ArrayList<>();
        boolean supplierAllowed=AccessMap.canManageWarehouseLocation(session.getUserRole(),businessRoles())||session.getUserRole()==UserEntity.UserRole.SUPERVISOR;
        if(!q.isEmpty())for(WarehouseTask task:browserTasks)if(task.blocked){
            String lot=String.valueOf(task.batch.getBatchNumber()).toUpperCase(Locale.ROOT);
            if(com.afrinuts.farmos.utils.LotDisplay.matches(task.batch.getBatchNumber(),programme(task.batch),q)){
                TextView warning=text("Blocked · "+task.title+" · "+task.detail,14,0xFFB3402A,true);
                host.addView(warning,margin(-1,-2,0,0,0,8));warning.setOnClickListener(v->showBlockedTask(task));
            }
        }
        Map<String,Long> heads=new HashMap<>();
        for(WarehouseLocationEntity l:locations)if(l.getCurrentBatchId()!=null)heads.merge(l.getZone()+":"+programmeOf(l),received(l),Math::min);
        for(WarehouseLocationEntity l:locations){
            QualityBatchEntity b=batches.get(l.getCurrentBatchId());String grade=b==null?"":locationGradeLabel(l,b);
            String lot=b==null?"":String.valueOf(b.getBatchNumber()).toUpperCase(Locale.ROOT);
            String supplier=b==null||!supplierAllowed?"":String.valueOf(b.getSupplierName())+" "+String.valueOf(b.getSupplierCooperativeName());
            if(!q.isEmpty()&&!l.getCode().toUpperCase(Locale.ROOT).contains(q)&&!(b!=null&&com.afrinuts.farmos.utils.LotDisplay.matches(b.getBatchNumber(),programme(b),q))&&!supplier.toUpperCase(Locale.ROOT).contains(q))continue;
            if(!filterZone.isEmpty()&&!filterZone.equals(l.getZone())||!filterBay.isEmpty()&&!filterBay.equals(bayName(l.getZone(),l.getBay()))||!filterProgramme.isEmpty()&&!filterProgramme.equals(programmeOf(l)))continue;
            if(!filterGrade.isEmpty()&&!(filterGrade.equals("W-grade")?grade.startsWith("W"):grade.toUpperCase(Locale.ROOT).contains(filterGrade.toUpperCase(Locale.ROOT))))continue;
            if("Occupied".equals(filterState)&&l.getCurrentBatchId()==null||"Empty".equals(filterState)&&l.getCurrentBatchId()!=null||"Held".equals(filterState)&&!"HELD".equals(l.getZone())||"Blocked-target".equals(filterState)&&!isBlockedTarget(l))continue;
            if("FIFO head".equals(filterAge)&&received(l)!=heads.getOrDefault(l.getZone()+":"+programmeOf(l),Long.MIN_VALUE))continue;
            matches.add(l);
        }
        matches.sort(Comparator.comparing((WarehouseLocationEntity l)->l.getCurrentBatchId()==null).thenComparingLong(this::received).thenComparing(WarehouseLocationEntity::getCode));
        if(!q.isEmpty()){
            Map<Long,List<WarehouseLocationEntity>> grouped=new LinkedHashMap<>();
            List<WarehouseLocationEntity> empty=new ArrayList<>();
            for(WarehouseLocationEntity l:matches)if(l.getCurrentBatchId()==null)empty.add(l);else grouped.computeIfAbsent(l.getCurrentBatchId(),k->new ArrayList<>()).add(l);
            Map<Long,List<WarehouseLocationEntity>> allByLot=new HashMap<>();
            for(WarehouseLocationEntity l:locations)if(l.getCurrentBatchId()!=null)allByLot.computeIfAbsent(l.getCurrentBatchId(),k->new ArrayList<>()).add(l);
            host.addView(text(grouped.size()+" lots · "+matches.size()+" matching bins · "+syncLabel(),16,0xFF1C1B1A,true),margin(-1,-2,0,0,0,10));
            List<Long> ids=new ArrayList<>(grouped.keySet());int total=ids.size()+empty.size();
            int start=Math.min(resultPage*RESULTS_PER_PAGE,Math.max(0,total-1));
            for(int i=start;i<Math.min(total,start+RESULTS_PER_PAGE);i++){
                if(i>=ids.size()){addResultRow(host,empty.get(i-ids.size()));continue;}
                Long id=ids.get(i);QualityBatchEntity b=batches.get(id);if(b==null)continue;
                List<WarehouseLocationEntity> all=allByLot.get(id);if(all==null)continue;
                LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(16),dp(16),dp(16));
                int expected=all.size();List<WarehousePartEntity> plan=partsByBatch.get(id);if(plan!=null)for(WarehousePartEntity part:plan)expected=Math.max(expected,part.totalParts);
                LinearLayout title=new LinearLayout(requireContext());title.setGravity(Gravity.CENTER_VERTICAL);
                title.addView(text(com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b)),17,0xFF1C1B1A,true));
                title.addView(browserPill(programme(b),0xFFE2F0E7,0xFF0E6B3C),margin(-2,-2,6,0,0,0));
                title.addView(browserPill(mainGrade(b),0xFFE2F0E7,0xFF0E6B3C),margin(-2,-2,6,0,0,0));c.addView(title);
                c.addView(text(all.size()+" of "+expected+" parts · "+fmt(stored(all))+" kg · intake "+date(b.getProcessingDate()),14,0xFF625D55,false),margin(-1,-2,0,6,0,4));
                all.sort(Comparator.comparing(WarehouseLocationEntity::getCode));for(WarehouseLocationEntity l:all)addResultRow(c,l,true);
            }
            if(total==0)host.addView(text("No bins match — clear filters · "+syncLabel(),14,0xFF625D55,false));
            browserPages(host,resultPage,total,RESULTS_PER_PAGE,p->{resultPage=p;mapScrollY=0;restoringMap=true;render();});
            return;
        }
        host.addView(text(matches.size()+" bins match · "+syncLabel(),16,0xFF1C1B1A,true),margin(-1,-2,0,0,0,10));
        if(matches.isEmpty())host.addView(text("No bins match — clear filters",14,0xFF625D55,false));
        int start=Math.min(resultPage*RESULTS_PER_PAGE,Math.max(0,matches.size()-1));
        LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(8),dp(16),dp(8));
        for(int i=start;i<Math.min(matches.size(),start+RESULTS_PER_PAGE);i++)addResultRow(c,matches.get(i));
        browserPages(host,resultPage,matches.size(),RESULTS_PER_PAGE,p->{resultPage=p;mapScrollY=0;restoringMap=true;render();});
    }
    private boolean isBlockedTarget(WarehouseLocationEntity bin){
        if("blocked".equalsIgnoreCase(bin.getStatus()))return true;
        for(WarehouseTask task:browserTasks)if(task.blocked&&(bin.getCode().equals(task.destination)
                ||bin.getCurrentBatchId()!=null&&bin.getCurrentBatchId()==task.batch.getId()))return true;
        return false;
    }
    private void addResultRow(LinearLayout host,WarehouseLocationEntity l){addResultRow(host,l,false);}
    private void addResultRow(LinearLayout host,WarehouseLocationEntity l,boolean grouped){
        QualityBatchEntity b=batches.get(l.getCurrentBatchId());WarehousePartEntity part=partsByCode.get(l.getCode());
        String quantity=part==null?"":part.bags+(b!=null&&isPacked(b)?" cartons":" bags");
        String detail=labelZone(l.getZone())+" · Bay "+l.getBay()+" · "+programmeOf(l)+" · "+
                (b==null?"Empty · "+fmt(practical(l))+" kg free":locationGradeLabel(l,b)+" · "+
                (quantity.isEmpty()?"":quantity+" · ")+fmt(binWeight(l,b))+" kg · "+age(received(l)));
        if(b!=null)for(WarehouseTask task:browserTasks)if(task.blocked&&task.batch.getId()==b.getId()){detail+=" · Blocked: "+task.detail;break;}
        LinearLayout row=new LinearLayout(requireContext());row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(2),dp(10),dp(2),dp(10));host.addView(row,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout heading=new LinearLayout(requireContext());heading.setGravity(Gravity.CENTER_VERTICAL);
        String title=l.getCode()+(grouped&&part!=null&&part.totalParts>1?" · Part "+part.partIndex+" of "+part.totalParts:"");
        heading.addView(text(title,16,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));
        if(!grouped)heading.addView(browserPill(programmeOf(l),0xFFE2F0E7,0xFF0E6B3C));
        heading.addView(text("  ›",18,0xFF625D55,true));row.addView(heading);
        row.addView(text(detail,14,0xFF625D55,false),margin(-1,-2,0,4,0,0));
        View divider=new View(requireContext());divider.setBackgroundColor(0xFFE8DDC9);
        host.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        row.setOnClickListener(v->{
            if(tablet){selectTabletBin(l);return;}
            browseZone=l.getZone();browseBay=l.getBay();expandedBay=null;searchText="";filterMode=false;
            selected=tablet?l:null;highlightBin=l.getCode();rackPage=0;
            TreeSet<String> racks=new TreeSet<>(Comparator.comparingInt(this::numeric));
            for(WarehouseLocationEntity x:locations)if(x.getZone().equals(l.getZone())&&x.getBay().equals(l.getBay()))racks.add(x.getRack());
            rackPage=Math.max(0,new ArrayList<>(racks).indexOf(l.getRack()))/racksPerPage();
            mapScrollY=0;restoringMap=true;render();});
    }

    private LinearLayout renderSummary(LinearLayout host){
        LinearLayout c=card(host,0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(16),dp(16),dp(16));
        int total=locations.size(),occupied=occupiedCount(),held=heldCount();double kg=0;for(WarehouseLocationEntity l:locations)if(l.getCurrentBatchId()!=null){QualityBatchEntity b=batches.get(l.getCurrentBatchId());if(b!=null)kg+=binWeight(l,b);}
        LinearLayout title=new LinearLayout(requireContext());title.setGravity(Gravity.CENTER_VERTICAL);title.addView(text("Warehouse Map",18,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));TextView count=text(occupied+" OF "+total+" BINS",12,0xFF80601D,true);count.setGravity(Gravity.CENTER);count.setPadding(dp(12),dp(6),dp(12),dp(6));count.setBackground(bg(0xFFF3EAD8,999,0));title.addView(count);c.addView(title);
        c.addView(text(occupied+" bins occupied · "+Math.max(0,total-occupied)+" empty · "+held+" held · "+fmt(kg)+" kg stored. One batch per bin — the code on the floor is the code on the screen.",14,0xFF625D55,false),margin(-1,-2,0,8,0,0));
        View divider=new View(requireContext());divider.setBackgroundColor(0xFFECE2CF);c.addView(divider,margin(-1,1,0,12,0,10));
        FlowLegend legend=new FlowLegend(requireContext());
        String[] names={"ORG","CONV","Held","Empty","Proposed putaway"};
        int[] colors={0xFFE2F0E7,0xFFF3EAD8,0xFFF9E3DE,0xFFF7F3E9,0xFFFFFFFF};
        int[] strokes={0xFF0E6B3C,0xFFC9A96B,0xFFB3402A,0xFFD8CBB5,0xFF0E6B3C};
        for(int i=0;i<names.length;i++){
            LinearLayout item=new LinearLayout(requireContext());item.setGravity(Gravity.CENTER_VERTICAL);
            View swatch=new View(requireContext());swatch.setBackground(indicator(colors[i],strokes[i],i>=3));
            item.addView(swatch,new LinearLayout.LayoutParams(dp(14),dp(14)));
            item.addView(text(names[i],12,0xFF3F3B35,true),margin(-2,-2,5,0,0,0));
            legend.addView(item);
        }
        c.addView(legend,new LinearLayout.LayoutParams(-1,-2));
        return c;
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
    /** Layout-only task example for the debug scale preview. */
    private void renderFixtureTasks(LinearLayout host){
        LinearLayout c=card(host,tablet?0xFFF2EDE4:0xFFFFFFFF,20,()->{});
        c.setPadding(dp(16),dp(14),dp(16),dp(14));
        LinearLayout title=new LinearLayout(requireContext());
        title.addView(text("Today’s tasks",17,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));
        title.addView(text("1 open",13,0xFF625D55,true));c.addView(title);
        c.addView(text("1 putaway task · SIMULATION",13,0xFF625D55,false),margin(-1,-2,0,5,0,5));
        c.addView(text("LOT-65D030 · Needs an ORG RCN store bin",14,0xFFB3402A,true));
    }
    private void fitTaskBadge(TextView badge) {
        badge.setSingleLine(true);
        badge.setHorizontallyScrolling(false);
        badge.setEllipsize(null);
        badge.setMinWidth((int)Math.ceil(badge.getPaint().measureText(badge.getText().toString()))
                + badge.getPaddingLeft() + badge.getPaddingRight());
    }
    private void renderTasks(LinearLayout host){
        if(!directedManagement() && !AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        if(driver()||directedManagement()){renderDirectedDriverTasks(host);return;}
        LinearLayout c=card(host,tablet?0xFFF2EDE4:0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(14),dp(16),dp(14));
        LinearLayout title=new LinearLayout(requireContext());title.setGravity(Gravity.CENTER_VERTICAL);title.addView(text("Today’s tasks",17,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));title.addView(text(taskCount()+" open",13,0xFF625D55,true));c.addView(title);
        if(!driver())c.addView(text(taskBreakdown(),13,0xFF625D55,false),margin(-1,-2,0,4,0,8));
        if(saleLookupError!=null)c.addView(text("Sale lookup unavailable — "+saleLookupError,13,0xFFB3402A,false),margin(-1,-2,0,0,0,8));
        List<WarehouseTask> rows=collectTasks();
        Comparator<WarehouseTask> tie=Comparator.comparing((WarehouseTask row)->!highlightedDriver(row))
            .thenComparingInt(row->"PUTAWAY".equals(row.kind)?0:"PICK".equals(row.kind)?1:2)
            .thenComparing(row->row.batch.getProcessingDate()).thenComparing(row->String.valueOf(row.batch.getBatchNumber()));
        WarehouseTaskOrder.sort(rows,this::taskOrderKey,row->row.partIndex,row->row.blocked,tie);
        Map<String,Integer> firstParts=WarehouseTaskOrder.firstParts(rows,this::taskOrderKey,row->row.partIndex);
        for(int i=0;i<rows.size();i++){
            WarehouseTask row=rows.get(i);
            int before=c.getChildCount();
            int first=firstParts.get(taskOrderKey(row));
            boolean later=row.partIndex>first;
            boolean next=row.totalParts>1&&!later&&!row.blocked;
            boolean isNew=!later&&!next&&(driver()?highlightedDriver(row):notified(row));
            String suffix=later?" · after Part "+first:"";
            Runnable action=later?()->toast("Confirm Part "+first+" first."):row.action;
            if(driver())driverTaskRow(c,row,i<rows.size()-1,next,later,isNew,suffix,action);
            else taskRow(c,row.kind,row.title,row.detail+suffix,row.batch,row.blocked,isNew,next,later,action,i<rows.size()-1);
            boolean selected=!later&&(next||isNew||matchesNotification(row));
            if(later)c.getChildAt(before).setAlpha(.48f);
            if(selected){
                View selectedRow=c.getChildAt(before);
                selectedRow.setBackground(row.blocked?bg(0xFFF8E2DC,16,0xFFB3402A):bg(0xFFE2F0E7,16,0xFF0E6B3C));
                if(scrollToHighlighted && mapScroll!=null&&(matchesNotification(row)||next&&sameHighlightedTask(row))){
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
            if(packedStagingOnly(batch)){
                String detail=proposal==null?putawayBlockReason(batch):"Packed output in staging · confirm consumption into "+proposal.getCode();
                rows.add(new WarehouseTask("PUTAWAY",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · Clear staging",
                        detail,batch,false,()->offerPackedStagingConsumption(batch)));
                continue;
            }
            List<WarehousePartEntity> parts=partsByBatch.get(batch.getId());
            if(invalidUnconfirmedPlan(batch,parts))parts=null;
            if(parts!=null&&!partsComplete(batch.getId())){
                int done=0;for(WarehousePartEntity p:parts)if(p.confirmed)done++;
                for(WarehousePartEntity p:parts)if(!p.confirmed){
                    WarehouseLocationEntity planned=null;
                    if(p.code.startsWith("PENDING-")){
                        for(WarehouseLocationEntity l:splitCandidates(batch))
                            if(!reserved.contains(l.getCode())&&WarehouseSplitPlanner.fitsPart(l,p.bags,p.kg)){planned=l;break;}
                    }else for(WarehouseLocationEntity l:locations)if(p.code.equals(l.getCode())){planned=l;break;}
                    final WarehouseLocationEntity destination=planned;
                    boolean blocked=planned==null||planned.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(planned.getStatus())
                            ||!WarehouseSplitPlanner.fitsPart(planned,p.bags,p.kg)||!Objects.equals(targetZone(batch),planned.getZone())
                            ||!restrictionFits(planned,programme(batch));
                    if(!blocked)reserved.add(planned.getCode());
                    String code=blocked?"":planned.getCode();
                    String detail=p.bags+" "+(isPacked(batch)?"cartons":"bags")+" · "+fmt(p.kg)+" kg · "+done+" of "+parts.size()+" confirmed · "
                            +(blocked?"Needs an "+programme(batch)+" "+labelZone(targetZone(batch))+" bin":code);
                    rows.add(new WarehouseTask("PUTAWAY",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · "+p.partIndex+" of "+p.totalParts,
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
                        rows.add(new WarehouseTask("PUTAWAY",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · "+(i+1)+" of "+plan.size(),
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
                        rows.add(new WarehouseTask("PUTAWAY",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · "+(i+1)+" of "+partial.size(),
                                detail,batch,blocked,()->{if(blocked)toast(detail);else confirmPartialPlan(batch,partial,index);})
                                .part(i+1,partial.size(),p.bags,p.kg,blocked?"":p.bin.getCode(),!isPacked(batch)&&recordedUnits(batch)==0));
                    }
                    continue;
                }
            }
            boolean blocked=proposal==null&&!split;
            String detail=split?"Split putaway required":blocked?putawayBlockReason(batch):"Directed to "+proposal.getCode()+" — confirm or override";
            rows.add(new WarehouseTask("PUTAWAY",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · "+fmt(batchWeight(batch))+" kg",detail,batch,blocked,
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
    private List<WarehouseLocationEntity> packedStagingBins(QualityBatchEntity b){
        List<WarehouseLocationEntity> found=new ArrayList<>();
        if(b==null)return found;
        for(WarehouseLocationEntity location:locations)
            if("STAGING".equals(location.getZone())&&Objects.equals(location.getCurrentBatchId(),b.getId()))found.add(location);
        found.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        return found;
    }
    private boolean packedStagingOnly(QualityBatchEntity b){
        if(b==null||!isPacked(b)||awaitingKernelQc(b)||disposed(b)||dispatchedOut(b))return false;
        List<WarehouseLocationEntity> staging=packedStagingBins(b);
        if(staging.isEmpty())return false;
        for(WarehouseLocationEntity location:locations)
            if(Objects.equals(location.getCurrentBatchId(),b.getId())&&!"STAGING".equals(location.getZone()))return false;
        return true;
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
                rows.add(new WarehouseTask("PICK",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · Disposal · "+index+" of "+total,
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
            rows.add(new WarehouseTask("PICK",com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))+" · Processing",detail,b,blocked,()->
                {if(blocked)ProcessingPicks.replan(requireActivity(),p.requestId,this::load);
                 else ProcessingPicks.confirm(requireActivity(),p.id,this::load);}).part(p.partIndex,p.totalParts,p.bags,p.kg,p.stagingBin,false).route(p.sourceBin));
        }
        for(QualityBatchEntity b:batches.values()){
            if(disposed(b))continue;
            WarehouseLocationEntity dest=strandedPackedDestination(b);
            if(dest!=null)rows.add(new WarehouseTask("PUTAWAY",com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))+" · Clear staging",
                    "Lot packed in "+dest.getCode()+" — reconcile stranded bins and parts",b,false,()->offerPackedRecovery(b,dest)));
        }
        for(QualityBatchEntity batch:batches.values()) {
            StageRecordEntity stage=latest.get(batch.getId());
            WarehouseLocationEntity source=locationFor(batch);
            if(disposed(batch)||processingPicks.stream().anyMatch(p->p.batchId==batch.getId()&&("PENDING".equals(p.status)||"BLOCKED".equals(p.status)))||!batch.isRcn()||stage==null||stage.getStage()<1||stage.getStage()>=9
                    ||source==null||!"RCN".equals(source.getZone())||isRejectRcn(batch)||dispatchedOut(batch))continue;
            rows.add(new WarehouseTask("PICK",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · Recover to staging",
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
                            +"Pick from "+bin.getCode()+" for dispatch";
                    if(canViewWarehouseOfferDetails(offer))detail+=" · "+offer.buyerName+" · "+offer.offerReference;
                    if(part!=null)detail+=" · "+part.bags+(packed?" cartons":" bags")+" · "+fmt(part.kg)+" kg";
                    else detail+=" · "+fmt(batchWeight(batch))+" kg";
                    if(override)detail+=" · FIFO override required";
                    rows.add(new WarehouseTask("PICK",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · Sale dispatch"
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
            rows.add(new WarehouseTask("PICK",com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · Sale dispatch",
                    "Blocked: "+why+(canViewWarehouseOfferDetails(offer)?" · "+offer.buyerName+" · "+offer.offerReference:""),batch,true,()->{}));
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
                for (QualityBatchEntity batch : db.qualityBatchDao().getActiveBatchesByFarmId(id))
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
        // Driver work is directed by the event. Local stock projections can lag QC,
        // stage records or part synchronization and must not hide an OPEN task.
        if(new SessionManager(app).getUserRole()==UserEntity.UserRole.SUPERVISOR){
            List<com.google.firebase.firestore.DocumentSnapshot> directed=new ArrayList<>();
            for(com.google.firebase.firestore.DocumentSnapshot doc:notices)
                if(com.afrinuts.farmos.data.notifications.WarehouseNoticePolicy.managementCanSee(
                        doc.getString("state"),doc.getString("type")))directed.add(doc);
            result.accept(directed,directed.size(),Collections.emptyMap());
            return;
        }
        if(new SessionManager(app).getUserRole()==UserEntity.UserRole.FORKLIFT_OPERATOR){
            List<com.google.firebase.firestore.DocumentSnapshot> directed=new ArrayList<>();
            for(com.google.firebase.firestore.DocumentSnapshot doc:notices)
                if(com.afrinuts.farmos.data.notifications.WarehouseNoticePolicy.driverCanSee(
                        doc.getString("state"),doc.getString("recipientRole"),doc.getString("type")))directed.add(doc);
            result.accept(directed,directed.size(),Collections.emptyMap());
            return;
        }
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
                                values.put("lot",com.afrinuts.farmos.utils.LotDisplay.shortId(row.batch.getBatchNumber(),prog));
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
                if(snapshot.directedManagement()){
                    FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(id))
                            .collection("warehouse_notification_events").whereEqualTo("state","OPEN")
                            .get(com.google.firebase.firestore.Source.SERVER)
                            .addOnSuccessListener(result->{
                                int count=0;
                                for(com.google.firebase.firestore.DocumentSnapshot d:result.getDocuments())
                                    if(com.afrinuts.farmos.data.notifications.WarehouseNoticePolicy.managementCanSee(
                                            d.getString("state"),d.getString("type")))count++;
                                callback.onCounts(occupiedCount,count);
                            }).addOnFailureListener(e->callback.onUnavailable());
                    return;
                }
                // Warehouse renders local work first, then adds approved dispatches when loaded.
                if(snapshot.driver()){
                    callback.onCounts(occupiedCount,com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.openCount());
                    return;
                }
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
    private int taskCount(){return directedManagement()?managementNotices.size():collectTasks().size();}
    private String taskBreakdown(){int puts=0,picks=0;for(WarehouseTask row:collectTasks())if("PUTAWAY".equals(row.kind))puts++;else if("PICK".equals(row.kind))picks++;return puts+" putaway tasks · "+picks+" picks";}
    private static final class WarehouseTask{
        final String kind,title,detail;final QualityBatchEntity batch;final boolean blocked;final Runnable action;
        int partIndex=1,totalParts=1,units;double kg;String destination="",source="";boolean estimated;
        WarehouseTask(String kind,String title,String detail,QualityBatchEntity batch,boolean blocked,Runnable action){
            this.kind=kind;this.title=title;this.detail=detail;this.batch=batch;this.blocked=blocked;this.action=action;
        }
        WarehouseTask route(String source){this.source=source;return this;}
        WarehouseTask part(int index,int total,int units,double kg,String destination,boolean estimated){
            this.partIndex=index;this.totalParts=total;this.units=units;this.kg=kg;
            this.destination=destination;this.estimated=estimated;return this;
        }
    }
    private String taskOrderKey(WarehouseTask row){
        String subtype="PUTAWAY".equals(row.kind)?"putaway":
            row.title.contains("Sale dispatch")?"dispatch":row.title.contains("Disposal")?"disposal":
            row.title.contains("Processing")?"processing":row.title.contains("Recover")?"recovery":row.kind;
        return row.batch.getId()+":"+row.kind+":"+subtype;
    }
    private boolean sameHighlightedTask(WarehouseTask row){
        if(highlightedBatch!=null)return highlightedBatch.equals(String.valueOf(row.batch.getId()))
            && ("PUTAWAY".equals(highlightedType)?"PUTAWAY".equals(row.kind):"PICK".equals(row.kind));
        return highlightedDriver(row)||notified(row);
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
    private boolean driver(){return !scaleFixture&&session.getUserRole()==UserEntity.UserRole.FORKLIFT_OPERATOR;}
    private com.google.firebase.firestore.DocumentSnapshot noticeFor(WarehouseTask row){
        for(com.google.firebase.firestore.DocumentSnapshot e:
                com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents())
            if(matchesEvent(row,e))return e;
        return null;
    }
    private void driverTaskRow(LinearLayout host,WarehouseTask row,boolean divider,boolean next,boolean later,boolean isNew,String suffix,Runnable action){
        com.google.firebase.firestore.DocumentSnapshot event=noticeFor(row);
        java.util.Map<String,String> n=event==null?null:
            com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.from(event,session.getUserUid(),String.valueOf(farmId));
        String type=n!=null?com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.type(n):
            "PUTAWAY".equals(row.kind)?"Putaway":row.detail.toLowerCase(Locale.ROOT).contains("dispatch")?"Dispatch pick":"Pick";
        String lot=com.afrinuts.farmos.utils.LotDisplay.shortId(row.batch.getBatchNumber(),programme(row.batch));
        LinearLayout item=new LinearLayout(requireContext());item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(12),dp(14),dp(12),dp(14));
        item.setMinimumHeight(dp(92));
        item.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout heading=new LinearLayout(requireContext());heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(type+" · "+lot,15,0xFF1C1B1A,true);
        title.setMaxWidth(Math.max(dp(110),getResources().getDisplayMetrics().widthPixels-dp(135)));
        heading.addView(title,new LinearLayout.LayoutParams(-2,-2));
        if(next||isNew||row.blocked){
            TextView badge=text(row.blocked?"BLOCKED":next?"NEXT":"NEW",10,row.blocked?0xFFFFFFFF:0xFFFFFFFF,true);
            badge.setPadding(dp(8),dp(4),dp(8),dp(4));badge.setBackground(bg(row.blocked?0xFFB3402A:0xFF0E6B3C,999,0));
            fitTaskBadge(badge);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.leftMargin=dp(6);heading.addView(badge,bp);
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
        }else if(row.totalParts>1&&!row.source.isEmpty()&&!row.blocked){
            detail="Part "+row.partIndex+" of "+row.totalParts+" · "+row.units+" bags · "+fmt(row.kg)
                    +" kg · "+row.source+" to "+row.destination;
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
        item.addView(text(detail+suffix,13,row.blocked?0xFFB3402A:0xFF59544C,false),margin(-1,-2,0,4,0,0));
        item.setOnClickListener(v->action.run());
        host.addView(item,new LinearLayout.LayoutParams(-1,-2));
        if(divider){View line=new View(requireContext());line.setBackgroundColor(0xFFECE2CF);host.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}
    }
    private static String noticePart(com.google.firebase.firestore.DocumentSnapshot d) {
        return String.valueOf(d.get("batchId"))+":"+d.getString("type");
    }
    private static int noticeIndex(com.google.firebase.firestore.DocumentSnapshot d) {
        Long n=d.getLong("partIndex");return n==null?1:n.intValue();
    }
    private void renderDirectedDriverTasks(LinearLayout host){
        List<com.google.firebase.firestore.DocumentSnapshot> events=new ArrayList<>(directedManagement()
                ?managementNotices:com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents());
        if(tablet&&directedManagement())events.removeIf(d->!"PUTAWAY".equals(d.getString("type"))&&!"PICK".equals(d.getString("type")));
        events.sort(Comparator.comparing((com.google.firebase.firestore.DocumentSnapshot d)->!Boolean.TRUE.equals(d.getBoolean("blocked")))
                .thenComparing(WarehouseFragment::noticePart).thenComparingInt(WarehouseFragment::noticeIndex));
        LinearLayout c=card(host,tablet?0xFFF2EDE4:0xFFFFFFFF,20,()->{});c.setPadding(dp(16),dp(14),dp(16),dp(14));
        LinearLayout heading=new LinearLayout(requireContext());heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(text("Today’s tasks",17,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));
        heading.addView(text(directedManagement()&&!managementNoticesReady?"Syncing…":events.size()+" open",13,0xFF625D55,true));c.addView(heading);
        Map<String,Integer> first=new HashMap<>();
        for(com.google.firebase.firestore.DocumentSnapshot d:events)
            first.merge(noticePart(d),noticeIndex(d),Math::min);
        for(int i=0;i<events.size();i++){
            com.google.firebase.firestore.DocumentSnapshot d=events.get(i);
            Map<String,String> n=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.from(d,session.getUserUid(),String.valueOf(farmId));
            int index=noticeIndex(d),earliest=first.get(noticePart(d));
            boolean later=index>earliest,blocked=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.blocked(n);
            int total=1;Long parts=d.getLong("totalParts");if(parts!=null)total=parts.intValue();
            LinearLayout row=new LinearLayout(requireContext());row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(12),dp(14),dp(12),dp(14));row.setMinimumHeight(dp(92));
            if(later)row.setAlpha(.48f);
            if(!later)row.setBackground(bg(blocked?0xFFF8E2DC:0xFFE2F0E7,16,blocked?0xFFB3402A:0xFF0E6B3C));
            LinearLayout title=new LinearLayout(requireContext());title.setGravity(Gravity.CENTER_VERTICAL);
            title.addView(text(com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.type(n)+" · "+n.get("lot"),15,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));
            if(blocked||(!later&&total>1)){
                TextView badge=text(blocked?"BLOCKED":"NEXT",10,0xFFFFFFFF,true);
                badge.setPadding(dp(8),dp(4),dp(8),dp(4));badge.setBackground(bg(blocked?0xFFB3402A:0xFF0E6B3C,999,0));fitTaskBadge(badge);title.addView(badge);
            }
            title.addView(text(" ›",22,0xFF8C867C,false));row.addView(title);
            String detail=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.part(n)+" · "+
                    com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.quantity(n)+" · "+
                    com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeFrom(n)+" → "+
                    com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeTo(n);
            if(later)detail+=" · after Part "+earliest;
            if(com.afrinuts.farmos.data.notifications.StagingNotice.isStaging(n))
                detail=com.afrinuts.farmos.data.notifications.StagingNotice.details(n);
            if(blocked)detail+=" · "+com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.value(n,"reason","No eligible bin");
            row.addView(text(detail,13,blocked?0xFFB3402A:0xFF59544C,false),margin(-1,-2,0,4,0,0));
            row.setOnClickListener(v->{if(later)toast("Confirm Part "+earliest+" first.");
                else if(blocked)toast(com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.value(n,"reason","No eligible bin"));
                else if(directedManagement())openManagementNotice(d);
                else openDirectedDriverTask(d);});
            c.addView(row,margin(-1,-2,0,8,0,0));
        }
        if(events.isEmpty())c.addView(text(directedManagement()&&!managementNoticesReady
                ?"Waiting for task sync":"No open warehouse tasks",13,0xFF8C867C,false),margin(-1,-2,0,8,0,0));
    }
    private List<WarehouseTask> managementTasks(){
        List<WarehouseTask> rows=new ArrayList<>();
        for(com.google.firebase.firestore.DocumentSnapshot doc:managementNotices){
            long id;
            try{id=Long.parseLong(String.valueOf(doc.get("batchId")));}catch(Exception e){continue;}
            QualityBatchEntity batch=batches.get(id);if(batch==null)continue;
            Map<String,String> n=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.from(doc,session.getUserUid(),String.valueOf(farmId));
            String type=doc.getString("type");
            String kind="PUTAWAY".equals(type)?"PUTAWAY":"PICK";
            String detail=com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeFrom(n)+" → "+
                    com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.routeTo(n)+" · "+
                    com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.quantity(n);
            if(Boolean.TRUE.equals(doc.getBoolean("blocked")))detail=String.valueOf(n.getOrDefault("reason","Blocked"));
            rows.add(new WarehouseTask(kind,com.afrinuts.farmos.data.notifications.WarehouseTaskNotice.type(n)+" · "+n.get("lot"),
                    detail,batch,Boolean.TRUE.equals(doc.getBoolean("blocked")),()->openManagementNotice(doc))
                    .part(noticeIndex(doc),doc.getLong("totalParts")==null?1:doc.getLong("totalParts").intValue(),
                            doc.getLong("units")==null?0:doc.getLong("units").intValue(),
                            doc.get("kg") instanceof Number?((Number)doc.get("kg")).doubleValue():0,
                            doc.getString("to"),false).route(doc.getString("from")));
        }
        return rows;
    }
    public void openDispatchNotice(String batchId) {
        if(batchId==null||!isAdded())return;
        try {
            long id=Long.parseLong(batchId);
            Context app=requireContext().getApplicationContext();
            new Thread(()->{
                AppDatabase local=AppDatabase.getInstance(app);
                QualityBatchEntity batch=local.qualityBatchDao().getBatchById(id);
                WarehouseLocationEntity source=null;
                if(batch!=null)for(WarehouseLocationEntity l:local.warehouseDao().locations(batch.getFarmId()))
                    if(Objects.equals(l.getCurrentBatchId(),id)&&"DISPATCH".equals(l.getZone())){source=l;break;}
                WarehouseLocationEntity bin=source;
                if(isAdded())requireActivity().runOnUiThread(()->{
                    if(batch==null||bin==null){toast("Dispatch location changed. Refresh Warehouse.");return;}
                    confirmDispatch(batch,bin);
                });
            }).start();
        } catch(NumberFormatException e){toast("Invalid dispatch lot");}
    }
    private void openManagementNotice(com.google.firebase.firestore.DocumentSnapshot event){
        if (!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())) return;
        // Actions may use the existing guarded workflow only for this OPEN event.
        boolean open=false;
        for(com.google.firebase.firestore.DocumentSnapshot d:managementNotices)
            if(d.getId().equals(event.getId()))open=true;
        if(!open)return;
        if("DISPATCH_READY".equals(event.getString("type"))){openDispatchNotice(String.valueOf(event.get("batchId")));return;}
        if("STAGING_READY".equals(event.getString("type"))){openWarehouseMap("STAGING");return;}
        for(WarehouseTask row:collectTasks()){
            if(matchesEvent(row,event)&&!row.blocked){row.action.run();return;}
        }
        toast("Task is syncing. Refresh Warehouse and try again.");
    }
    private void openDirectedDriverTask(com.google.firebase.firestore.DocumentSnapshot event){
        if("PUTAWAY".equals(event.getString("type"))){openDirectedPutaway(event);return;}
        if("DISPATCH".equals(event.getString("type"))){showDirectedDispatch(event);return;}
        // Reuse the existing guarded confirmation flow once the local records are ready.
        for(WarehouseTask row:collectTasks()){
            if(!matchesEvent(row,event)||row.blocked)continue;
            String destination=event.getString("to");
            if("PUTAWAY".equals(row.kind)&&!Objects.equals(destination,row.destination))continue;
            row.action.run();return;
        }
        // The server may have directed a different eligible bin than the local
        // FIFO projection. Use that bin for a single-part putaway after validation.
        Long total=event.getLong("totalParts");
        if("PUTAWAY".equals(event.getString("type"))&&(total==null||total==1)){
            QualityBatchEntity batch=null;
            try{batch=batches.get(Long.parseLong(String.valueOf(event.get("batchId"))));}catch(NumberFormatException ignored){}
            String code=event.getString("to"),zone=event.getString("zone");
            if(batch!=null&&Objects.equals(targetZone(batch),zone))
                for(WarehouseLocationEntity bin:locations)if(Objects.equals(bin.getCode(),code)){
                    proposePutaway(batch,bin);return;
                }
        }
        toast("Task is syncing. Refresh Warehouse and try again.");load();
    }
    private static long directedBatchId(com.google.firebase.firestore.DocumentSnapshot event){
        try{return Long.parseLong(String.valueOf(event.get("batchId")));}catch(Exception e){return -1;}
    }
    private static boolean samePutaway(com.google.firebase.firestore.DocumentSnapshot a,
                                       com.google.firebase.firestore.DocumentSnapshot b){
        return directedBatchId(a)==directedBatchId(b) && "PUTAWAY".equals(b.getString("type"))
                && Objects.equals(a.getString("trigger"),b.getString("trigger"));
    }
    private boolean directedPutawayOpen(com.google.firebase.firestore.DocumentSnapshot event){
        if(!driver() || !AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return false;
        for(com.google.firebase.firestore.DocumentSnapshot d:
                com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents()){
            if(d.getId().equals(event.getId()))return !Boolean.TRUE.equals(d.getBoolean("blocked"));
        }
        return false;
    }
    /** Open the server-directed part directly. Local allocation may differ from the server plan. */
    private void openDirectedPutaway(com.google.firebase.firestore.DocumentSnapshot event){
        if(!directedPutawayOpen(event))return;
        long id=directedBatchId(event);
        QualityBatchEntity batch=batches.get(id);
        String code=event.getString("to");
        WarehouseLocationEntity bin=null;
        for(WarehouseLocationEntity l:locations)if(Objects.equals(code,l.getCode())){bin=l;break;}
        if(batch==null||bin==null){
            refreshDirectedPutaway(event);return;
        }
        showDirectedPutaway(event,batch,bin);
    }
    private void refreshDirectedPutaway(com.google.firebase.firestore.DocumentSnapshot event){
        Activity host=getActivity();if(host==null)return;
        final long farm=farmId,id=directedBatchId(event);
        final String code=event.getString("to");final AppDatabase local=db;
        // Fetch missing records without overwriting queued local changes.
        new Thread(()->{
            try{
                com.google.firebase.firestore.CollectionReference root=FirebaseFirestore.getInstance()
                    .collection("farms").document(String.valueOf(farm)).collection("rcn_quality_batches");
                com.google.firebase.firestore.DocumentSnapshot doc=com.google.android.gms.tasks.Tasks.await(
                    root.document(String.valueOf(id)).get(com.google.firebase.firestore.Source.SERVER));
                if(!doc.exists())doc=com.google.android.gms.tasks.Tasks.await(FirebaseFirestore.getInstance()
                    .collection("farms").document(String.valueOf(farm)).collection("kernel_quality_batches")
                    .document(String.valueOf(id)).get(com.google.firebase.firestore.Source.SERVER));
                if(doc.exists()){
                    QualityBatchEntity remote=com.afrinuts.farmos.data.remote.EntityMapper.mapToQualityBatch(doc);
                    if(remote!=null&&remote.getFarmId()==farm)
                        local.runInTransaction(()->{if(local.qualityBatchDao().getBatchById(id)==null)
                            local.qualityBatchDao().insertOrUpdate(remote);});
                }
                if(code!=null&&!code.isEmpty()){
                    com.google.firebase.firestore.DocumentSnapshot bin=com.google.android.gms.tasks.Tasks.await(
                        FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm))
                        .collection("warehouse_locations").document(code).get(com.google.firebase.firestore.Source.SERVER));
                    if(bin.exists())com.afrinuts.farmos.data.sync.WarehouseLocationMerge.apply(local,bin,farm);
                }
                QualityBatchEntity ready=local.qualityBatchDao().getBatchById(id);
                WarehouseLocationEntity destination=code==null?null:local.warehouseDao().location(code);
                host.runOnUiThread(()->{
                    if(!isAdded()||!directedPutawayOpen(event))return;
                    load();
                    if(ready!=null&&destination!=null)showDirectedPutaway(event,ready,destination);
                    else toast("The directed lot or bin is unavailable. Check the connection and retry.");
                });
            }catch(Exception e){host.runOnUiThread(()->{if(isAdded())toast("Could not load the directed lot or bin. Check the connection and retry.");});}
        }).start();
    }
    private void showDirectedPutaway(com.google.firebase.firestore.DocumentSnapshot event,QualityBatchEntity batch,
                                     WarehouseLocationEntity bin){
        int index=noticeIndex(event),total=event.getLong("totalParts")==null?1:event.getLong("totalParts").intValue();
        int units=event.getLong("units")==null?0:event.getLong("units").intValue();
        Object weight=event.get("kg");double kg=weight instanceof Number?((Number)weight).doubleValue():0;
        if(index<1||index>total||kg<=0||units<0||batch.isCancelled()||disposed(batch)
                ||awaitingKernelQc(batch)||!Objects.equals(targetZone(batch),bin.getZone())
                ||!Objects.equals(event.getString("zone"),bin.getZone())
                ||bin.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(bin.getStatus())
                ||!restrictionFits(bin,programme(batch))||!WarehouseSplitPlanner.fitsPart(bin,units,kg)){
            toast("The directed bin or lot changed. Refresh and retry.");return;
        }
        for(com.google.firebase.firestore.DocumentSnapshot d:
                com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents())
            if(samePutaway(event,d)&&noticeIndex(d)<index){toast("Confirm Part "+noticeIndex(d)+" first.");return;}
        WarehousePartEntity display=new WarehousePartEntity("notice-"+event.getId(),farmId,batch.getId(),bin.getCode(),
            index,total,units,kg,false,0,null,currentShift(batch),null,"Directed putaway",0,null,null);
        List<com.google.firebase.firestore.DocumentSnapshot> plan=new ArrayList<>();
        for(com.google.firebase.firestore.DocumentSnapshot d:
                com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents())
            if(samePutaway(event,d))plan.add(d);
        new WarehouseMultiBinSheets(requireActivity()).confirmPart(operatorSubtitle(batch),
            (isPacked(batch)?"Packing area":"Intake")+" → "+bin.getCode()+" · "+
            com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · "+
            programme(batch)+" · "+units+(isPacked(batch)?" cartons · ":" bags · ")+fmt(kg)+" kg",
            display,bin,isPacked(batch),reason->{
                if(!directedPutawayOpen(event))return;
                new Thread(()->prepareDirectedPutaway(batch,display,plan,reason)).start();
            });
    }
    private void prepareDirectedPutaway(QualityBatchEntity batch,WarehousePartEntity selectedPart,
            List<com.google.firebase.firestore.DocumentSnapshot> plan,String reason){
        if(!WarehouseSupervisorOverride.valid(session,reason)
                ||!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        List<WarehousePartEntity> removed=new ArrayList<>(),saved=new ArrayList<>();
        try{
            db.runInTransaction(()->{
                QualityBatchEntity current=db.qualityBatchDao().getBatchById(batch.getId());
                if(current==null||current.isCancelled()||DisposalExits.isDisposed(db,batch.getId()))
                    throw new IllegalStateException();
                List<WarehousePartEntity> old=db.warehouseDao().batchParts(farmId,batch.getId());
                Map<Integer,WarehousePartEntity> existing=new HashMap<>();
                Set<Integer> covered=new HashSet<>();
                for(WarehousePartEntity p:old){
                    if(existing.put(p.partIndex,p)!=null)throw new IllegalStateException();
                    if(p.confirmed){
                        if(p.partIndex<1||p.partIndex>selectedPart.totalParts)throw new IllegalStateException();
                        covered.add(p.partIndex);
                    }
                }
                if(!covered.containsAll(java.util.stream.IntStream.range(1,selectedPart.partIndex)
                        .boxed().collect(java.util.stream.Collectors.toSet())))throw new IllegalStateException();
                for(com.google.firebase.firestore.DocumentSnapshot d:plan){
                    int i=noticeIndex(d);
                    if(i<1||i>selectedPart.totalParts)throw new IllegalStateException();
                    if(covered.contains(i)){
                        WarehousePartEntity prior=existing.get(i);
                        if(prior!=null&&prior.confirmed)continue;
                        throw new IllegalStateException();
                    }
                    covered.add(i);
                    boolean blocked=Boolean.TRUE.equals(d.getBoolean("blocked"));
                    String code=blocked?"PENDING-"+batch.getId()+"-"+i:d.getString("to");Object weight=d.get("kg");
                    int units=d.getLong("units")==null?0:d.getLong("units").intValue();
                    double kg=weight instanceof Number?((Number)weight).doubleValue():0;
                    WarehouseLocationEntity bin=code==null?null:db.warehouseDao().location(code);
                    if(code==null||kg<=0||units<0||(!blocked && (bin==null
                            ||!Objects.equals(targetZone(current),bin.getZone())||!restrictionFits(bin,programme(current))
                            ||!WarehouseSplitPlanner.fitsPart(bin,units,kg))))
                        throw new IllegalStateException();
                    WarehousePartEntity prior=existing.get(i);
                    String id=prior==null?"notice-"+d.getId():prior.id;
                    saved.add(new WarehousePartEntity(id,farmId,batch.getId(),code,i,selectedPart.totalParts,
                            units,kg,false,0,null,selectedPart.shift,null,"Directed putaway",0,null,null));
                }
                if(covered.size()!=selectedPart.totalParts)throw new IllegalStateException();
                for(WarehousePartEntity p:old)if(!p.confirmed){db.warehouseDao().deletePart(p.id);removed.add(p);}
                for(WarehousePartEntity p:saved)db.warehouseDao().insertPart(p);
            });
            Set<String> retained=new HashSet<>();
            WarehousePartEntity chosen=null;
            for(WarehousePartEntity p:saved){
                retained.add(p.id);uploadPart(farmId,p);
                if(p.partIndex==selectedPart.partIndex)chosen=p;
            }
            for(WarehousePartEntity p:removed)if(!retained.contains(p.id))
                FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId))
                    .collection("warehouse_parts").document(p.id).delete();
            if(chosen!=null)storePart(batch,chosen,reason);
        }catch(RuntimeException e){
            Activity host=getActivity();
            if(host!=null)host.runOnUiThread(()->{if(isAdded()){
                toast("The directed plan changed or is still syncing. Refresh and retry.");load();}});
        }
    }
    // The OPEN event supplies the approved sale and directed route. Local sale
    // projections may lag; physical bin and part checks still apply.
    private static final String DISPATCH_PICK_LOG="DispatchPick";
    private String dispatchGuardName(String message){
        if(message.startsWith("Source bin"))return "SOURCE_CHANGED";
        if(message.contains("reserved for Processing"))return "PROCESSING_RESERVED";
        if(message.contains("reserved by another part"))return "PART_RESERVED";
        if(message.contains("programme"))return "BAY_PROGRAMME";
        if(message.contains("does not fit"))return "CAPACITY";
        if(message.startsWith("Bins changed"))return "CONCURRENT_CLAIM";
        if(message.startsWith("Dispatch part")||message.startsWith("Confirm Part"))return "PART_SEQUENCE";
        if(message.startsWith("Dispatch bin"))return "DESTINATION_CHANGED";
        if(message.startsWith("Batch"))return "BATCH_INELIGIBLE";
        return "ROUTE_OR_SAVE";
    }
    private void dispatchFailure(String message){
        android.util.Log.w(DISPATCH_PICK_LOG,"guard="+dispatchGuardName(message)+" · "+message);
        if(isAdded())toast(message);
    }
    private void showDirectedDispatch(com.google.firebase.firestore.DocumentSnapshot event){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        long id;
        try{id=Long.parseLong(String.valueOf(event.get("batchId")));}catch(Exception e){return;}
        String from=event.getString("from"),to=event.getString("to");
        Number weight=event.get("kg") instanceof Number?(Number)event.get("kg"):null;
        Number units=event.get("units") instanceof Number?(Number)event.get("units"):null;
        int part=event.getLong("partIndex")==null?1:event.getLong("partIndex").intValue();
        int total=event.getLong("totalParts")==null?1:event.getLong("totalParts").intValue();
        android.app.Activity host=getActivity();if(host==null)return;
        new Thread(()->{
            double kg=weight==null?0:weight.doubleValue();
            int count=units==null?0:units.intValue();
            String failure=null,chosen=to;
            try {
                Set<String> directed=dispatchDestinations(event.getId());
                failure=db.runInTransaction(()->dispatchGuard(id,from,to,part,total,count,kg,directed));
                if(failure!=null && failure.startsWith("Dispatch bin")) {
                    android.util.Log.w(DISPATCH_PICK_LOG,"guard="+dispatchGuardName(failure)+" · "+failure);
                    cleanDispatchReservations(to);
                    final Set<String> reserved=directed;
                    final long batchId=id;
                    String[] selection=new String[1];
                    db.runInTransaction(()->{
                        if(dispatchGuard(batchId,from,to,part,total,count,kg,reserved)==null){selection[0]=to;return;}
                        List<WarehouseLocationEntity> bins=new ArrayList<>(db.warehouseDao().locations(farmId));
                        bins.sort(Comparator.comparing(WarehouseLocationEntity::getBay)
                            .thenComparingInt(l->numeric(l.getRack()))
                            .thenComparing(Comparator.comparingInt(WarehouseLocationEntity::getLevel).reversed())
                            .thenComparing(WarehouseLocationEntity::getCode));
                        for(WarehouseLocationEntity bin:bins) {
                            if(!"DISPATCH".equals(bin.getZone()))continue;
                            if(dispatchGuard(batchId,from,bin.getCode(),part,total,count,kg,reserved)==null){
                                selection[0]=bin.getCode();break;
                            }
                        }
                    });
                    chosen=selection[0];
                    if(chosen==null)failure="No eligible Dispatch bin — dispatch pick blocked.";
                    else {failure=null;android.util.Log.i(DISPATCH_PICK_LOG,"re-route "+to+" → "+chosen);}
                }
            } catch(Exception e){android.util.Log.e(DISPATCH_PICK_LOG,"Precheck failed",e);failure="Could not check dispatch bins.";}
            final String result=failure, destination=chosen;
            host.runOnUiThread(()->{if(!isAdded())return;
                if(result!=null)dispatchFailure(result);else showDirectedDispatchReady(event,destination);
            });
        }).start();
    }
    private void showDirectedDispatchReady(com.google.firebase.firestore.DocumentSnapshot event,String selectedTo){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles()))return;
        if(!com.afrinuts.farmos.data.notifications.WarehouseNoticePolicy.driverCanSee(
                event.getString("state"),event.getString("recipientRole"),event.getString("type"))
                ||Boolean.TRUE.equals(event.getBoolean("blocked")))return;
        long id;
        try{id=Long.parseLong(String.valueOf(event.get("batchId")));}catch(Exception e){return;}
        QualityBatchEntity batch=batches.get(id);
        WarehouseLocationEntity from=null,to=null;
        for(WarehouseLocationEntity l:locations){
            if(Objects.equals(l.getCode(),event.getString("from")))from=l;
            if(Objects.equals(l.getCode(),selectedTo))to=l;
        }
        Number weight=event.get("kg") instanceof Number?(Number)event.get("kg"):null;
        Number units=event.get("units") instanceof Number?(Number)event.get("units"):null;
        int part=event.getLong("partIndex")==null?1:event.getLong("partIndex").intValue();
        int total=event.getLong("totalParts")==null?1:event.getLong("totalParts").intValue();
        if(batch==null||from==null||to==null||weight==null||weight.doubleValue()<=0
                ||!Objects.equals(from.getCurrentBatchId(),id)
                ||!("RCN".equals(from.getZone())||"FINISHED".equals(from.getZone()))
                ||!"DISPATCH".equals(to.getZone())||batch.isCancelled()||disposed(batch)||isRejectRcn(batch)
                ||"FAIL".equalsIgnoreCase(batch.getKernelQcVerdict())){
            toast("Dispatch route changed. Refresh Warehouse and retry.");return;
        }
        WarehousePartEntity tracked=partsByCode.get(from.getCode());
        if((total>1&&tracked==null)||(tracked!=null&&(!tracked.confirmed||tracked.batchId!=id
                ||tracked.partIndex!=part||Math.abs(tracked.kg-weight.doubleValue())>0.01))){
            toast("Dispatch parts are syncing. Refresh and retry.");return;
        }
        final boolean packed="FINISHED".equals(from.getZone());
        if(!directedDispatchIsHead(batch,packed)){
            toast("A supervisor must approve the FIFO override");return;
        }
        for(com.google.firebase.firestore.DocumentSnapshot other:
                com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents()){
            if("DISPATCH".equals(other.getString("type"))&&String.valueOf(id).equals(String.valueOf(other.get("batchId")))
                    &&other.getLong("partIndex")!=null&&other.getLong("partIndex")<part){
                toast("Confirm Part "+other.getLong("partIndex")+" first.");return;
            }
        }
        final WarehouseLocationEntity source=from,destination=to;
        final double kg=weight.doubleValue();final int count=units==null?0:units.intValue();
        if(destination.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(destination.getStatus())
                ||!WarehouseSplitPlanner.fitsPart(destination,count,kg)||!restrictionFits(destination,programme(batch))){
            toast("Destination is no longer eligible");return;
        }
        String reason="Dispatch pick";
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(requireContext(),"Batch",readOnly(requireContext(),com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))
                +" · Part "+part+" of "+total+" · "+count+(packed?" cartons":" bags")+" · "+fmt(kg)+" kg")));
        form.addView(field(requireContext(),"From bin",readOnly(requireContext(),source.getCode())));
        form.addView(field(requireContext(),"Dispatch bin",readOnly(requireContext(),destination.getCode())));
        if(!Objects.equals(event.getString("to"),destination.getCode()))
            form.addView(text(event.getString("to")+" is reserved — directed to "+destination.getCode()+" instead.",13,0xFF80601D,false),
                    margin(-1,-2,0,6,0,6));
        com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch saleOffer=approvedOfferFor(batch);
        boolean privateSaleDetails=canViewWarehouseOfferDetails(saleOffer);
        form.addView(field(requireContext(),privateSaleDetails?"Buyer / Sale Offer":"Sale",
                readOnly(requireContext(),privateSaleDetails
                        ?saleOffer.buyerName+" · "+saleOffer.offerReference
                        :"Approved sale")));
        WarehouseSheet.show(requireActivity(),"Directed picking",session.getUserName()+" · "+currentShift(batch),
                form,"Cancel","Confirm pick",dialog->{
            boolean open=false;
            for(com.google.firebase.firestore.DocumentSnapshot d:
                    com.afrinuts.farmos.data.notifications.WarehouseNotificationRuntime.activeEvents())
                if(d.getId().equals(event.getId()) && (Objects.equals(d.getString("to"),destination.getCode())
                        || Objects.equals(d.getString("to"),event.getString("to"))))open=true;
            if(!open){dispatchFailure("Dispatch route changed. Refresh Warehouse.");return false;}
            if(!directedDispatchIsHead(batch,packed)){
                toast("A supervisor must approve the FIFO override");return false;
            }
            String who=session.getUserName(),shift=currentShift(batch);
            new Thread(()->{
                String failure=commitDirectedDispatch(event.getId(),batch.getId(),source.getCode(),destination.getCode(),
                        part,total,count,kg,who,shift,reason);
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();
                    if(failure==null)toast("Warehouse location updated");else dispatchFailure(failure);});
            }).start();return true;
        });
    }
    // Read all open dispatch routes, including tasks assigned to other drivers.
    private Set<String> dispatchDestinations(String ownId) throws Exception {
        Set<String> result=new HashSet<>();
        com.google.firebase.firestore.QuerySnapshot snap=com.google.android.gms.tasks.Tasks.await(
            FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId))
                .collection("warehouse_notification_events").whereEqualTo("state","OPEN").get());
        for(com.google.firebase.firestore.DocumentSnapshot d:snap.getDocuments())
            if(!d.getId().equals(ownId)&&"DISPATCH".equals(d.getString("type"))
                    &&!Boolean.TRUE.equals(d.getBoolean("blocked"))&&d.getString("to")!=null)
                result.add(d.getString("to"));
        return result;
    }
    // Only remove a reservation after the server transaction proves it stale.
    private void cleanDispatchReservations(String code) {
        if(code==null)return;
        for(WarehousePartEntity p:db.warehouseDao().parts(farmId)) {
            if(!code.equals(p.code))continue;
            try {
                com.google.firebase.firestore.DocumentReference farm=FirebaseFirestore.getInstance()
                    .collection("farms").document(String.valueOf(farmId));
                com.google.firebase.firestore.DocumentReference ref=farm.collection("warehouse_parts").document(p.id);
                List<com.google.firebase.firestore.DocumentSnapshot> moves=com.google.android.gms.tasks.Tasks.await(
                    farm.collection("location_moves").whereEqualTo("batchId",p.batchId)
                        .get(com.google.firebase.firestore.Source.SERVER)).getDocuments();
                List<com.google.firebase.firestore.DocumentSnapshot> stages=com.google.android.gms.tasks.Tasks.await(
                    farm.collection("processing_stage_records").whereEqualTo("batchId",String.valueOf(p.batchId))
                        .get(com.google.firebase.firestore.Source.SERVER)).getDocuments();
                List<com.google.firebase.firestore.DocumentSnapshot> parts=com.google.android.gms.tasks.Tasks.await(
                    farm.collection("warehouse_parts").whereEqualTo("batchId",p.batchId)
                        .get(com.google.firebase.firestore.Source.SERVER)).getDocuments();
                Boolean removed=com.google.android.gms.tasks.Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
                    com.google.firebase.firestore.DocumentSnapshot fresh=tx.get(ref);
                    if(!fresh.exists()||!code.equals(fresh.getString("code"))
                            ||!Objects.equals(fresh.getLong("batchId"),p.batchId))return false;
                    com.google.firebase.firestore.DocumentSnapshot loc=tx.get(farm.collection("warehouse_locations").document(code));
                    if(!loc.exists()||!"DISPATCH".equals(loc.getString("zone"))||loc.get("currentBatchId")!=null)return false;
                    com.google.firebase.firestore.DocumentSnapshot batch=null;
                    for(String collection:new String[]{"rcn_quality_batches","kernel_quality_batches","quality_batches"}){
                        com.google.firebase.firestore.DocumentSnapshot d=tx.get(farm.collection(collection).document(String.valueOf(p.batchId)));
                        if(d.exists()&&batch==null)batch=d;
                    }
                    boolean stale=batch==null||"CANCELLED".equals(batch.getString("batchStatus"));
                    for(com.google.firebase.firestore.DocumentSnapshot candidate:moves){
                        com.google.firebase.firestore.DocumentSnapshot d=tx.get(candidate.getReference());
                        String reason=d.getString("reason"),from=d.getString("fromCode");
                        Long at=d.getLong("movedAt"),confirmed=fresh.getLong("confirmedAt");
                        if(d.exists()&&((reason!=null&&reason.startsWith("Disposal exit"))
                            ||(Boolean.TRUE.equals(fresh.getBoolean("confirmed"))&&from!=null&&from.startsWith("DSP-")
                            &&code.equals(from)&&d.get("toCode")==null&&confirmed!=null&&confirmed>0&&at!=null&&at>=confirmed)))stale=true;
                    }
                    for(com.google.firebase.firestore.DocumentSnapshot candidate:stages){
                        com.google.firebase.firestore.DocumentSnapshot d=tx.get(candidate.getReference());
                        try {
                            com.google.gson.JsonArray corrections=com.google.gson.JsonParser.parseString(d.getString("correctionsJson")).getAsJsonArray();
                            for(com.google.gson.JsonElement e:corrections)
                                if(e.isJsonObject()&&e.getAsJsonObject().has("event")
                                    &&"DISPOSED".equals(e.getAsJsonObject().get("event").getAsString()))stale=true;
                        }catch(Exception ignored){}
                    }
                    for(com.google.firebase.firestore.DocumentSnapshot candidate:parts){
                        if(candidate.getId().equals(p.id))continue;
                        com.google.firebase.firestore.DocumentSnapshot d=tx.get(candidate.getReference());
                        String other=d.getString("code");
                        if(!Boolean.TRUE.equals(fresh.getBoolean("confirmed"))&&d.exists()
                            &&Boolean.TRUE.equals(d.getBoolean("confirmed"))&&other!=null&&!other.equals(code)
                            &&Objects.equals(d.getLong("partIndex"),fresh.getLong("partIndex"))){
                            com.google.firebase.firestore.DocumentSnapshot bin=tx.get(farm.collection("warehouse_locations").document(other));
                            if(bin.exists()&&Objects.equals(bin.getLong("currentBatchId"),p.batchId))stale=true;
                        }
                    }
                    if(stale)tx.delete(ref);
                    return stale;
                }));
                if(Boolean.TRUE.equals(removed)){
                    db.warehouseDao().deletePart(p.id);
                    android.util.Log.i(DISPATCH_PICK_LOG,"stale cleanup "+code+" · part="+p.id);
                }
            }catch(Exception e){android.util.Log.w(DISPATCH_PICK_LOG,"Stale cleanup not proven for "+code,e);}
        }
    }
    private boolean directedDispatchIsHead(QualityBatchEntity batch,boolean packed){
        List<QualityBatchEntity> queue=fifoQueue(packed);
        // Include the directed lot even if its local PASS has not arrived.
        if(!queue.contains(batch))queue.add(batch);
        queue.sort(Comparator.comparingLong((QualityBatchEntity b)->queueDate(b,packed?"FINISHED":"RCN"))
                .thenComparing(QualityBatchEntity::getBatchNumber,Comparator.nullsLast(String::compareTo))
                .thenComparingLong(QualityBatchEntity::getId));
        return !queue.isEmpty()&&queue.get(0).getId()==batch.getId();
    }
    // Called inside a Room transaction for both the read-only preview and the move.
    private String dispatchGuard(long id,String fromCode,String toCode,int index,int total,int units,double kg,Set<String> directed){
        QualityBatchEntity b=db.qualityBatchDao().getBatchById(id);
        WarehouseLocationEntity from=fromCode==null?null:db.warehouseDao().location(fromCode);
        WarehouseLocationEntity to=toCode==null?null:db.warehouseDao().location(toCode);
        if(b==null||b.getFarmId()!=farmId||b.isCancelled()||isRejectRcn(b)
                ||DisposalExits.isDisposed(db,id)||"FAIL".equalsIgnoreCase(b.getKernelQcVerdict()))
            return "Batch is no longer eligible for dispatch.";
        if(from==null||from.getFarmId()!=farmId||!Objects.equals(from.getCurrentBatchId(),id)
                ||!("RCN".equals(from.getZone())||"FINISHED".equals(from.getZone())))
            return "Source bin changed. Refresh Warehouse.";
        WarehousePartEntity current=null;
        for(WarehousePartEntity p:db.warehouseDao().batchParts(farmId,id)){
            if(fromCode.equals(p.code)&&p.partIndex==index&&p.confirmed)current=p;
            if(p.partIndex<index){
                WarehouseLocationEntity prior=db.warehouseDao().location(p.code);
                if(prior==null||!"DISPATCH".equals(prior.getZone()))
                    return "Confirm Part "+p.partIndex+" first.";
            }
        }
        if((total>1&&current==null)||(current!=null&&Math.abs(current.kg-kg)>0.01))
            return "Dispatch part changed. Refresh Warehouse.";
        if(to==null||to.getFarmId()!=farmId||!"DISPATCH".equals(to.getZone()))
            return "Dispatch bin is missing. Refresh Warehouse.";
        if(to.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(to.getStatus()))
            return "Dispatch bin "+toCode+" is occupied or blocked. Refresh Warehouse.";
        if(kg<=0||!WarehouseSplitPlanner.fitsPart(to,units,kg))
            return "Dispatch bin "+toCode+" does not fit this part.";
        if(!WarehouseProgramme.fits(to,WarehouseProgramme.of(b),db.warehouseDao().locations(farmId)))
            return "Dispatch bin "+toCode+" programme does not fit this lot.";
        if(db.processingPickDao().reserved(farmId).contains(toCode))
            return "Dispatch bin "+toCode+" is reserved for Processing staging. Refresh Warehouse.";
        for(WarehousePartEntity p:db.warehouseDao().parts(farmId))
            if(toCode.equals(p.code))return "Dispatch bin "+toCode+" is reserved by another part. Refresh Warehouse.";
        if(directed.contains(toCode))return "Dispatch bin "+toCode+" is directed to another pick.";
        return null;
    }
    private String commitDirectedDispatch(String eventId,long id,String fromCode,String toCode,int index,int total,
                                            int units,double kg,String who,String shift,String reason){
        long now=System.currentTimeMillis();
        WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,id,fromCode,toCode,
                reason+" · "+index+" of "+total,who,shift,now,false);
        List<WarehousePartEntity> changed=new ArrayList<>();
        try{
            Set<String> directed=dispatchDestinations(eventId);
            db.runInTransaction(()->{
                String failure=dispatchGuard(id,fromCode,toCode,index,total,units,kg,directed);
                if(failure!=null)throw new IllegalStateException(failure);
                QualityBatchEntity b=db.qualityBatchDao().getBatchById(id);
                WarehousePartEntity current=null;
                for(WarehousePartEntity p:db.warehouseDao().batchParts(farmId,id))
                    if(fromCode.equals(p.code)&&p.partIndex==index&&p.confirmed)current=p;
                if(db.warehouseDao().releaseBatch(fromCode,id,now)!=1||db.warehouseDao().claimPart(toCode,id,now)!=1)
                    throw new IllegalStateException("Bins changed. Refresh and retry.");
                if(current!=null){
                    current.code=toCode;current.proposal=toCode;current.confirmedAt=now;current.confirmedBy=who;
                    current.shift=shift;current.printedAt=0;current.printedShift=null;current.labelSnapshot=null;
                    db.warehouseDao().putPart(current);changed.add(current);
                }
                if(index==1){b.setLocationCode(toCode);b.setUpdatedAt(now);db.qualityBatchDao().update(b);}
                db.warehouseDao().addMove(move);
            });
            for(WarehousePartEntity p:changed)uploadPart(farmId,p);
            syncWarehouseLocation(farmId,db,db.warehouseDao().location(fromCode));
            syncWarehouseLocation(farmId,db,db.warehouseDao().location(toCode));
            syncWarehouseMove(farmId,move);
            syncBatchLocation(db.qualityBatchDao().getBatchById(id));return null;
        }catch(Exception e){
            String message=e instanceof IllegalStateException&&e.getMessage()!=null
                    ?e.getMessage():"Could not save dispatch pick. Check Warehouse.";
            android.util.Log.e(DISPATCH_PICK_LOG,"guard="+dispatchGuardName(message)+" · "+message,e);return message;
        }
    }
    private void taskRow(LinearLayout host,String tag,String titleText,String detailText,QualityBatchEntity batch,
                         boolean blocked,boolean isNew,boolean next,boolean later,Runnable run,boolean showDivider){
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
        if(isNew || blocked || next){
            TextView badge=text(blocked?"BLOCKED":next?"NEXT":"NEW",10,0xFFFFFFFF,true);
            badge.setPadding(dp(7),dp(4),dp(7),dp(4));
            badge.setBackground(bg(blocked?0xFFB3402A:0xFF0E6B3C,999,0));
            fitTaskBadge(badge);heading.addView(badge,margin(-2,-2,dp(6),0,0,0));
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
        // Keep every bin readable. The row scrolls horizontally on narrow screens.
        HorizontalScrollView scroll=new HorizontalScrollView(requireContext());
        scroll.setFillViewport(true);
        LinearLayout grid=new LinearLayout(requireContext());
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setMinimumWidth(dp(26+62*racks.size()));
        scroll.addView(grid,new HorizontalScrollView.LayoutParams(-2,-2));
        parent.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        scroll.post(() -> scroll.scrollTo(0,0));
        LinearLayout rackHeader=new LinearLayout(requireContext());rackHeader.addView(new TextView(requireContext()),new LinearLayout.LayoutParams(dp(26),dp(20)));for(String rack:racks){TextView t=text(String.format(Locale.ROOT,"%02d",numeric(rack)),12,0xFF8C867C,true);t.setGravity(Gravity.CENTER);rackHeader.addView(t,new LinearLayout.LayoutParams(0,dp(20),1));}grid.addView(rackHeader);
        TreeSet<Integer> levels=new TreeSet<>(Comparator.reverseOrder());for(WarehouseLocationEntity l:items)levels.add(l.getLevel());
        for(int level:levels){LinearLayout row=new LinearLayout(requireContext());row.setGravity(Gravity.CENTER_VERTICAL);TextView levelLabel=text("L"+level,11,0xFF8C867C,true);levelLabel.setGravity(Gravity.CENTER);row.addView(levelLabel,new LinearLayout.LayoutParams(dp(26),dp(84)));for(String rack:racks){WarehouseLocationEntity found=null;for(WarehouseLocationEntity l:items)if(l.getRack().equals(rack)&&l.getLevel()==level)found=l;View cell=found==null?new View(requireContext()):binCell(found);cell.setMinimumHeight(dp(84));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1);lp.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(cell,lp);}grid.addView(row);}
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
    private View binCell(WarehouseLocationEntity l){QualityBatchEntity b=l.getCurrentBatchId()==null?null:batches.get(l.getCurrentBatchId());LinearLayout cell=new LinearLayout(requireContext());cell.setGravity(Gravity.CENTER_VERTICAL);cell.setOrientation(LinearLayout.VERTICAL);cell.setPadding(dp(3),dp(4),dp(3),dp(3));boolean proposed=l.getCode().equals(proposedLocationCode),picked=l.getCode().equals(pickedLocationCode),empty=b==null;int fill=empty?0xFFF7F3E9:"HELD".equals(l.getZone())?0xFFF9E3DE:"ORG".equals(programme(b))?0xFFE2F0E7:0xFFF3EAD8;int border="HELD".equals(l.getZone())?0xFFB3402A:"ORG".equalsIgnoreCase(l.getProgrammeRestriction())?0xFF0E6B3C:"CONV".equalsIgnoreCase(l.getProgrammeRestriction())?0xFFC9A96B:0xFFD8CBB5;GradientDrawable cellBg=empty?indicator(fill,0xFFD8CBB5,true):bg(fill,12,border);if(l.getCode().equals(highlightBin)||selected!=null&&l.getCode().equals(selected.getCode()))cellBg.setStroke(dp(2),0xFF1C1B1A);
        else if(proposed)cellBg.setStroke(dp(2),0xFF0E6B3C,dp(4),dp(3));else if(picked)cellBg.setStroke(dp(2),0xFF1C1B1A);cell.setBackgroundTintList(null);cell.setBackground(cellBg);cell.setAlpha(1f);
        cell.setSelected(false);cell.setActivated(false);cell.setStateListAnimator(null);
        if(android.os.Build.VERSION.SDK_INT>=26)cell.setDefaultFocusHighlightEnabled(false);
        TextView code=text(shortCode(l.getCode()),11,proposed?0xFF0E6B3C:0xFF625D55,true);cell.addView(code);TextView lot=text(b==null?("blocked".equalsIgnoreCase(l.getStatus())?"Blocked":"Empty"):com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b)),11,b==null?0xFF8C867C:0xFF1C1B1A,true);lot.setSingleLine(false);if(b==null)cell.addView(lot);if(b!=null){TextView grade=browserPill(programme(b)+" · "+locationGradeLabel(l,b),"HELD — FAIL".equals(locationGradeLabel(l,b))?0xFFF9E3DE:"ORG".equals(programme(b))?0xFFE2F0E7:0xFFF3EAD8,"HELD — FAIL".equals(locationGradeLabel(l,b))?0xFFB3402A:"ORG".equals(programme(b))?0xFF0E6B3C:0xFF806323);grade.setTextSize(10);grade.setPadding(dp(3),dp(2),dp(3),dp(2));cell.addView(grade);cell.addView(lot);WarehousePartEntity part=partsByCode.get(l.getCode());if(part!=null&&part.confirmed&&part.totalParts>1)cell.addView(text(part.partIndex+" of "+part.totalParts+" · "+part.bags+(isPacked(b)?" cartons":" bags"),10,0xff0e6b3c,true));}TextView weight=text((b==null?fmt(practical(l)):fmt(binWeight(l,b)))+" kg"+(b==null?" free":""),10,0xFF625D55,false);cell.addView(weight);if(b!=null){
            double fraction=l.getCapacityKg()>0?Math.max(0,Math.min(1,binWeight(l,b)/l.getCapacityKg())):0;
            int barColor="HELD".equals(l.getZone())?0xFF74301F:"ORG".equals(programme(b))?0xFF0E6B3C:0xFF806323;
            cell.addView(new CapacityBar(requireContext(),fraction,barColor),margin(-1,7,0,5,0,0));
        }
        if(proposed){TextView mark=text("PROPOSED",9,0xFFFFFFFF,true);mark.setBackground(bg(0xFF0E6B3C,99,0));mark.setPadding(dp(5),dp(2),dp(5),dp(2));cell.addView(mark);}
        cell.setOnClickListener(v->{selected=l;render();});return cell;}
    private void renderFixtureDetail(LinearLayout host,WarehouseLocationEntity bin){
        host.addView(text("SIMULATION · "+bin.getCode(),18,0xFF0E6B3C,true));
        host.addView(text(fmt(practical(bin))+" kg practical capacity",14,0xFF625D55,false));
        Button back=button("Back to bay",false);host.addView(back);back.setOnClickListener(v->{selected=null;render();});
    }
    private String shortCode(String code){String[] p=code.split("-");return p.length>=4?p[1]+"-"+p[2]+"-"+p[3]:code;}
    private void renderDetail(LinearLayout target,WarehouseLocationEntity l){
        QualityBatchEntity b=l.getCurrentBatchId()==null?null:batches.get(l.getCurrentBatchId());
        if(!tablet){
        LinearLayout header=(LinearLayout)android.view.LayoutInflater.from(requireContext()).inflate(com.afrinuts.farmos.R.layout.view_farm_detail_header,detailHeaderHost,false);LinearLayout.LayoutParams headerParams=(LinearLayout.LayoutParams)header.getLayoutParams();headerParams.height=dp(72);headerParams.bottomMargin=dp(20);headerParams.setMargins(0,headerParams.topMargin,0,headerParams.bottomMargin);header.setLayoutParams(headerParams);TextView title=header.findViewById(com.afrinuts.farmos.R.id.farmDetailTitle);title.setText("Location details");android.widget.ImageButton back=header.findViewById(com.afrinuts.farmos.R.id.farmDetailBack),edit=header.findViewById(com.afrinuts.farmos.R.id.farmDetailEdit),more=header.findViewById(com.afrinuts.farmos.R.id.farmDetailMore);back.setContentDescription("Back to Warehouse");back.setOnClickListener(v->{selected=null;render();});boolean canManage=AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles());boolean canDelete=AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles());edit.setVisibility(canManage?View.VISIBLE:View.GONE);edit.setContentDescription("Edit location");edit.setOnClickListener(v->showLocationEditor(l));more.setBackgroundResource(com.afrinuts.farmos.R.drawable.bg_farm_action_circle);more.setContentDescription("Location actions");more.setOnClickListener(v->{if(!canManage&&!canDelete){toast("Location actions are restricted to management");return;}showLocationActions(more,l,canManage,canDelete);});detailHeaderHost.addView(header);
        }
        if(tablet)renderTabletHeader(target,l,b);
        else {
        LinearLayout hero=card(target,0xFFFFFFFF,28,()->{});hero.setPadding(dp(22),dp(24),dp(22),dp(24));LinearLayout heroTop=new LinearLayout(requireContext());heroTop.setGravity(Gravity.CENTER_VERTICAL);ImageView icon=new ImageView(requireContext());icon.setImageResource(com.afrinuts.farmos.R.drawable.ic_warehouse);icon.setColorFilter(0xFF0E6B3C);icon.setContentDescription("Warehouse location");icon.setPadding(dp(14),dp(14),dp(14),dp(14));icon.setBackground(bg(0xFFE2F0E7,999,0));heroTop.addView(icon,new LinearLayout.LayoutParams(dp(54),dp(54)));LinearLayout heroText=new LinearLayout(requireContext());heroText.setOrientation(LinearLayout.VERTICAL);heroText.setPadding(dp(12),0,0,0);TextView code=text(l.getCode(),22,0xFF1C1B1A,true);heroText.addView(code);TextView locationPath=text(labelZone(l.getZone())+" · Bay "+l.getBay()+" · Rack "+l.getRack()+" · Level "+l.getLevel(),14,0xFF625D55,false);LinearLayout.LayoutParams pathParams=new LinearLayout.LayoutParams(-1,-2);pathParams.topMargin=dp(4);heroText.addView(locationPath,pathParams);heroTop.addView(heroText,new LinearLayout.LayoutParams(0,-2,1));hero.addView(heroTop);LinearLayout pills=new LinearLayout(requireContext());pills.setGravity(Gravity.CENTER_VERTICAL);pills.setPadding(0,dp(14),0,dp(10));pill(pills,b==null?"Empty":"Occupied",b==null?0xFFF3EAD8:0xFFE2F0E7,false);if(b!=null){String gradeLabel=locationGradeLabel(l,b);pill(pills,gradeLabel,"HELD — FAIL".equals(gradeLabel)||isRejectRcn(b)?0xFFF9E3DE:0xFFE2F0E7,false);}String designation=programmeDesignation(l);pill(pills,"Either programme".equals(designation)?"Either":designation,"ORG".equalsIgnoreCase(l.getProgrammeRestriction())?0xFFE2F0E7:0xFFF3EAD8,false);if(b==null||!Objects.equals(zoneState(l,b),locationGradeLabel(l,b)))pill(pills,zoneState(l,b),rejectInReady(l,b)||"HELD".equals(l.getZone())?0xFFF9E3DE:"FINISHED".equals(l.getZone())?0xFFE2F0E7:0xFFFFFFFF,"Ready".equals(zoneState(l,b)));hero.addView(pills);View div=new View(requireContext());div.setBackgroundColor(0xFFECE2CF);hero.addView(div,new LinearLayout.LayoutParams(-1,dp(1)));LinearLayout facts=new LinearLayout(requireContext());facts.setPadding(0,dp(14),0,0);facts.addView(fact("PROGRAMME",programmeDesignation(l)),new LinearLayout.LayoutParams(0,-2,1));facts.addView(fact("BATCH IN BIN",b==null?"None":com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))),new LinearLayout.LayoutParams(0,-2,1));hero.addView(facts);
        }
        LinearLayout stats=new LinearLayout(requireContext());stats.setOrientation(LinearLayout.HORIZONTAL);addStat(stats,weightLabel(l,b),fmt(b==null?0:binWeight(l,b))+" kg",true);addStat(stats,"Capacity",fmt(l.getCapacityKg())+" kg",false);int occupancy=l.getCapacityKg()<=0||b==null?0:(int)Math.round(binWeight(l,b)*100/l.getCapacityKg());addStat(stats,"Occupancy",occupancy+"%",false);target.addView(stats,margin(-1,-2,0,10,0,10));
        LinearLayout batchCard=card(target,detailCardColor(),24,()->{});batchCard.setPadding(dp(16),dp(16),dp(16),dp(16));line(batchCard,"Batch in bin",b==null?"Empty":"1 batch",17);if(b==null){value(batchCard,"Status","Empty — ready for directed putaway");}else{value(batchCard,"Batch",com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b)));value(batchCard,"Full ID",b.getBatchNumber());
        if(tablet&&(AccessMap.canManageWarehouseLocation(session.getUserRole(),businessRoles())||session.getUserRole()==UserEntity.UserRole.SUPERVISOR))value(batchCard,"Supplier",isBlank(b.getSupplierName())?"Not recorded":b.getSupplierName());
        value(batchCard,"Programme · grade",programme(b)+" · "+locationGradeLabel(l,b));value(batchCard,"Weight",fmt(binWeight(l,b))+" kg");if("RCN".equals(l.getZone())){value(batchCard,"Age in store",age(b.getProcessingDate()));value(batchCard,"Received date",date(b.getProcessingDate()));value(batchCard,"FIFO position",fifoPosition(b,"RCN"));}else if("STAGING".equals(l.getZone())){StageRecordEntity stage=latest.get(b.getId());value(batchCard,"Current stage",stage==null?"—":"Stage "+stage.getStage()+" of 9");value(batchCard,"Next stage",stage==null?"—":"Stage "+(stage.getStage()+1));value(batchCard,"Age in staging",age(b.getProcessingDate()));}else if("HELD".equals(l.getZone())){value(batchCard,"Kernel QC","FAIL");value(batchCard,"Failure reason",failureReason(b));value(batchCard,"Corrective action","See Kernel QC record");value(batchCard,"Age in quarantine",age(b.getProcessingDate()));}else{value(batchCard,"Kernel QC",b.getKernelQcVerdict()==null?"—":b.getKernelQcVerdict());value(batchCard,"Packed date",latest.get(b.getId())==null?"—":date(latest.get(b.getId()).getDate()));if("DISPATCH".equals(l.getZone())){BatchTraceabilityEntity trace=traceabilityByBatch.get(b.getId());com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=saleOfferFor(b);offer=approvedOfferFor(b);if(offer==null){value(batchCard,"Sale record",saleStateText(b));}else if(canViewWarehouseOfferDetails(offer)){value(batchCard,"Buyer",offer.buyerName);value(batchCard,"Sale Offer",offer.offerReference);}else value(batchCard,"Sale record","Approved — in Dispatch");value(batchCard,"Dispatch date",trace!=null&&trace.getExportDate()!=null?date(trace.getExportDate()):latest.get(b.getId())==null?"—":date(latest.get(b.getId()).getDate()));}else value(batchCard,"FIFO position",fifoPosition(b,"FINISHED"));}}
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
        if(b!=null&&(AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles())
                ||(session.getUserRole()==UserEntity.UserRole.QC_OFFICER&&"HELD".equals(l.getZone()))))addPrintedLabels(target,l,b,detailPart);
        if(b==null&&AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles()))addEmptyRackPlate(target,l);
        LinearLayout record=card(target,detailCardColor(),24,()->{});record.setPadding(dp(16),dp(16),dp(16),dp(16));line(record,"Location record",rejectInReady(l,b)?REJECT_STATE:"HELD".equals(l.getZone())?"Held":"Ready",17);value(record,"Code",l.getCode());value(record,"Zone · bay · rack · level",labelZone(l.getZone())+" · "+l.getBay()+" · "+l.getRack()+" · "+l.getLevel());value(record,"Programme designation",programmeDesignation(l));value(record,"State",rejectInReady(l,b)?REJECT_STATE:"HELD".equals(l.getZone())?"Held":"Ready");value(record,"Capacity",fmt(l.getCapacityKg())+" kg");value(record,"Rule","One batch per bin");record.removeViewAt(record.getChildCount()-1);
        LinearLayout history=card(target,detailCardColor(),24,()->{});history.setPadding(dp(16),dp(16),dp(16),dp(16));line(history,"Movement history",movementCount(l)+" records",17);List<WarehouseMoveEntity> movesFor=historyFor(l);
        for(WarehouseMoveEntity m:movesFor){
            QualityBatchEntity mb=batches.get(m.getBatchId());
            boolean release=isSourceRelease(m)&&l.getCode().equals(m.getFromCode());
            value(history,date(m.getMovedAt())+" · "+m.getShift(),release?"Release":movementKind(m));
            if(m.getBatchId()!=0){
                String label=mb==null?"Batch "+m.getBatchId():com.afrinuts.farmos.utils.LotDisplay.shortId(mb.getBatchNumber(),programme(mb));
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
            Button backAction=dispatchActionButton("Back to Warehouse",false);actions.addView(backAction,new LinearLayout.LayoutParams(0,dp(52),1));
            backAction.setOnClickListener(v->{selected=null;render();});
        }
        if(b!=null&&canOpenFullDetail(b)){
            Button full=dispatchActionButton("Full detail",false);
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,dp(52),1);
            fp.leftMargin=dp(tablet?0:8);actions.addView(full,fp);
            full.setOnClickListener(v->openFullDetail(b));
        }
        if(b!=null&&disposed(b)){
            if("HELD".equals(l.getZone())&&AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())){
                Button exit=dispatchActionButton("Confirm disposal exit",true);
                LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(0,dp(52),1);ep.leftMargin=dp(tablet?0:8);actions.addView(exit,ep);
                exit.setOnClickListener(v->showDisposalExit(b,l));
            }
        }else if(rejectInReady(l,b)){
            if(canClearReject()){
                Button clear=dispatchActionButton("Clear location — REJECT",true);
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(52),1);cp.leftMargin=dp(tablet?0:8);actions.addView(clear,cp);
                clear.setOnClickListener(v->showClearReject(b,l));
            }
        }else if(b!=null&&("FINISHED".equals(l.getZone())||"DISPATCH".equals(l.getZone()))&&approvedOfferFor(b)==null){
            if("DISPATCH".equals(l.getZone())||"FINISHED".equals(l.getZone()))
                target.addView(saleStateView(b),margin(-1,-2,0,8,0,0));
        }else if(b!=null&&(("HELD".equals(l.getZone())&&AccessMap.canRecordKernelQc(session.getUserRole(),businessRoles()))||(!"HELD".equals(l.getZone())&&AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())))){
            String action="STAGING".equals(l.getZone())?(inProcess(b)?"Release to calibration":awaitingKernelQc(b)?"Awaiting Kernel QC":packedStagingOnly(b)?"Clear staging — confirm consumption":isPacked(b)?"Clear staging — lot packed":"Move batch"):
                    "RCN".equals(l.getZone())&&approvedOfferFor(b)!=null?"Pick for dispatch":
                    "RCN".equals(l.getZone())||"STAGING".equals(l.getZone())?"Move batch":"FINISHED".equals(l.getZone())?"Pick for dispatch":"HELD".equals(l.getZone())?"Re-record Kernel QC":"Confirm dispatch";
            Button primary=dispatchActionButton(action,true);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(0,dp(52),1);ap.leftMargin=dp(tablet?0:8);actions.addView(primary,ap);
            if("Awaiting Kernel QC".equals(action))primary.setEnabled(false);
            primary.setOnClickListener(v->{if("Release to calibration".equals(action))showStagingRelease(b,l);else if("Clear staging — confirm consumption".equals(action))offerPackedStagingConsumption(b);else if("Clear staging — lot packed".equals(action)){WarehouseLocationEntity dest=strandedPackedDestination(b);if(dest!=null)offerPackedRecovery(b,dest);else toast("Packed lot staging state changed. Refresh and review.");}else if("Move batch".equals(action))showMove(b,l);else if("Pick for dispatch".equals(action))showDispatchPick(b,l);else if("Confirm dispatch".equals(action))confirmDispatch(b,l);else if("Re-record Kernel QC".equals(action)){com.afrinuts.farmos.ui.quality.KernelQcDialog dialog=com.afrinuts.farmos.ui.quality.KernelQcDialog.newInstance(b.getFarmId(),b.getId());dialog.show(getParentFragmentManager(),"KernelQcDialog");}});
        }
        if(actions.getChildCount()>0){
            // Keep the primary action full width and secondary actions in a separate row.
            LinearLayout secondary=new LinearLayout(requireContext());
            secondary.setOrientation(LinearLayout.HORIZONTAL);
            View primaryView=null;
            while(actions.getChildCount()>0){
                View child=actions.getChildAt(0);actions.removeViewAt(0);
                if(child instanceof Button && ((Button)child).getTextColors().getDefaultColor()==0xFFFFFFFF && primaryView==null)
                    primaryView=child;
                else secondary.addView(child,new LinearLayout.LayoutParams(0,dp(52),1));
            }
            actions.setOrientation(LinearLayout.VERTICAL);
            if(primaryView!=null)actions.addView(primaryView,new LinearLayout.LayoutParams(-1,dp(52)));
            if(secondary.getChildCount()>0){
                LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);
                if(primaryView!=null)sp.topMargin=dp(8);
                actions.addView(secondary,sp);
            }
            target.addView(actions,margin(-1,-2,0,12,0,16));
        }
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
        boolean delete=manage;
        if(manage){
            ImageButton edit=tabletAction(com.afrinuts.farmos.R.drawable.ic_farm_edit,"Edit location");
            top.addView(edit,margin(narrowTablet()?32:40,narrowTablet()?32:40,0,0,narrowTablet()?4:8,0));edit.setOnClickListener(v->showLocationEditor(l));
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
                readOnly(requireContext(),com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+(part==null?"":" · "+part.bags+" cartons · "+fmt(part.kg)+" kg"))));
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
                readOnly(requireContext(),com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · "+programme(batch)+" · "+bags+fmt(kg)+" kg")));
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
    private String rackPrintedState(WarehouseLocationEntity bin){
        for(WarehouseMoveEntity m:movementHistory)if(bin.getCode().equals(m.getToCode())&&m.getReason()!=null&&m.getReason().startsWith("Rack plate printed"))
            return "Printed · "+date(m.getMovedAt())+" · "+m.getShift();
        return "Not printed yet";
    }
    private void openCartonLabels(QualityBatchEntity batch){
        StageRecordEntity stage=latest.get(batch.getId());
        if(stage!=null&&stage.getStage()==9)
            WarehouseLabelPrints.cartons(requireActivity(),batch,stage,businessRoles(),this::load);
        else {
            android.content.Context app=requireContext().getApplicationContext();
            new Thread(()->{
                StageRecordEntity packed=null;
                for(StageRecordEntity s:AppDatabase.getInstance(app).stageRecordDao().getByBatchId(String.valueOf(batch.getId())))
                    if(s.getStage()==9&&(packed==null||s.getUpdatedAt()>packed.getUpdatedAt()))packed=s;
                final StageRecordEntity found=packed;
                if(isAdded())requireActivity().runOnUiThread(()->{
                    if(found==null)toast("Stage 9 packing is required.");
                    else WarehouseLabelPrints.cartons(requireActivity(),batch,found,businessRoles(),this::load);
                });
            }).start();
        }
    }
    private void addEmptyRackPlate(LinearLayout target,WarehouseLocationEntity bin){
        LinearLayout c=card(target,detailCardColor(),24,()->{});c.setPadding(dp(16),dp(16),dp(16),dp(16));
        line(c,"Printed labels","Rack plate only",17);value(c,"Rack plate",bin.getCode()+" · "+rackPrintedState(bin));
        c.removeViewAt(c.getChildCount()-1);
        UserEntity.UserRole role=session.getUserRole();
        if(AccessMap.canPrintWarehouseLabels(role,businessRoles())){
            Button print=button("Reprint rack plate",false);c.addView(print,margin(-1,52,0,10,0,0));
            print.setOnClickListener(v->openRackPlate(bin));
            Button sign=button("Print bay sign",false);sign.setOnClickListener(v->openBaySign(bin));
            c.addView(sign,margin(-1,52,0,8,0,0));
        }
    }
    private void openRackPlate(WarehouseLocationEntity bin){
        new WarehouseMultiBinSheets(requireActivity()).rackPlate(bin,programmeDesignation(bin),()->{
            long now=System.currentTimeMillis();WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,0,bin.getCode(),bin.getCode(),"Rack plate printed",session.getUserName(),currentShift(null),now,false);
            new Thread(()->{db.warehouseDao().addMove(move);uploadMove(move);if(isAdded())requireActivity().runOnUiThread(this::load);}).start();
        });
    }
    private void openBaySign(WarehouseLocationEntity bin){
        if(!AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles()))return;
        String who=session.getUserName(), shift=currentShift(null);
        WarehouseLabelPrints.singleSign(requireActivity(),bin,programmeDesignation(bin),()->{
            long now=System.currentTimeMillis();
            WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,0,
                    bin.getCode(),bin.getCode(),"Bay sign printed",who,shift,now,false);
            new Thread(()->{db.warehouseDao().addMove(move);uploadMove(move);
                if(isAdded())requireActivity().runOnUiThread(this::load);}).start();
        });
    }
    private void addPrintedLabels(LinearLayout target,WarehouseLocationEntity l,QualityBatchEntity b,WarehousePartEntity part){
        LinearLayout card=card(target,detailCardColor(),24,()->{});card.setPadding(dp(16),dp(16),dp(16),dp(16));
        line(card,"Printed labels",part!=null&&part.printedAt>0?"Batch label printed":"",17);
        value(card,"Rack plate",l.getCode()+" · "+rackPrintedState(l));
        value(card,"Batch label",part==null||part.printedAt==0?"Not printed yet":part.partIndex+" of "+part.totalParts+" · "+date(part.printedAt)+" · "+part.printedShift);
        value(card,"Label contents","Batch · supplier · "+programme(b)+" · "+locationGradeLabel(l,b)+" · "+fmt(binWeight(l,b))+" kg · QR");
        card.removeViewAt(card.getChildCount()-1);
        if(session.getUserRole()==UserEntity.UserRole.QC_OFFICER&&"HELD".equals(l.getZone())){
            Button held=button("Print HELD label",false);
            held.setOnClickListener(v->openHeldLabel(l,b,part));card.addView(held,margin(-1,52,0,10,0,0));return;
        }
        StageRecordEntity packed=latest.get(b.getId());
        int cartonCount=packed!=null&&packed.getStage()==9?WarehouseLabelPrints.count(packed):0;
        if(isPacked(b)&&cartonCount>0){
            WarehouseMoveEntity printed=WarehouseLabelPrints.lastCartonPrint(movementHistory,b.getId());
            value(card,"Carton labels",cartonCount+" · "+(printed==null?"Not printed yet":"Printed · "+date(printed.getMovedAt())+" · "+printed.getShift()));
            card.removeViewAt(card.getChildCount()-1);
            if(AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles())){
                Button cartons=button((printed==null?"Print":"Reprint")+" carton labels ("+cartonCount+")",false);
                cartons.setOnClickListener(v->openCartonLabels(b));card.addView(cartons,margin(-1,52,0,10,0,0));
            }
        }
        if(!AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles()))return;
        LinearLayout row=new LinearLayout(requireContext());Button print=button("Print batch label",false);
        row.addView(print,new LinearLayout.LayoutParams(0,dp(52),1));
        print.setOnClickListener(v->openBinLabels(l,b,false));
        if(part!=null&&part.printedAt>0){Button again=button("Reprint batch label",true);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1);p.leftMargin=dp(8);row.addView(again,p);again.setOnClickListener(v->openBinLabels(l,b,true));}
        card.addView(row,margin(-1,-2,0,10,0,0));
        Button rack=button("Print rack plate",true);rack.setOnClickListener(v->openRackPlate(l));
        card.addView(rack,margin(-1,52,0,8,0,0));
        Button sign=button("Print bay sign",false);sign.setOnClickListener(v->openBaySign(l));
        card.addView(sign,margin(-1,52,0,8,0,0));
    }
    private void openHeldLabel(WarehouseLocationEntity bin,QualityBatchEntity b,WarehousePartEntity part){
        if(session.getUserRole()!=UserEntity.UserRole.QC_OFFICER||!"HELD".equals(bin.getZone()))return;
        if(part==null){toast("A confirmed bin part is required.");return;}
        String snapshot=null;
        for(WarehouseMoveEntity m:movementHistory)if(m.getBatchId()==b.getId()){
            if(m.getFromCode()!=null&&m.getToCode()!=null&&!m.getFromCode().equals(m.getToCode()))break;
            if(bin.getCode().equals(m.getToCode())&&m.getReason()!=null&&m.getReason().startsWith("HELD_LABEL ")){
                snapshot=m.getReason().substring("HELD_LABEL ".length());break;
            }
        }
        String supplier=b.getSupplierCooperativeName();if(isBlank(supplier))supplier=b.getSupplierName();
        List<WarehousePartEntity> parts=partsByBatch.getOrDefault(b.getId(),Collections.singletonList(part));
        final String html=snapshot==null?new WarehouseMultiBinSheets(requireActivity()).heldLabel(b,part,parts,bin,programme(b),supplier,failureReason(b),isPacked(b)):snapshot;
        WarehouseLabelPrints.preview(requireActivity(),"Print HELD label",bin.getCode(),html,"Cancel","Print label",()->{
            long now=System.currentTimeMillis();
            WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,b.getId(),bin.getCode(),bin.getCode(),
                    "HELD_LABEL "+html,session.getUserName(),currentShift(b),now,false);
            android.content.Context app=requireContext().getApplicationContext();
            new Thread(()->{db.warehouseDao().addMove(move);syncWarehouseMove(farmId,move);
                com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();
                if(isAdded())requireActivity().runOnUiThread(this::load);
            }).start();
        });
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
        if (bins.size()<2) return false;
        int count=recordedUnits(b);
        if ("RCN".equals(targetZone(b)) && count>0) return !WarehouseSplitPlanner.allocate(bins,count,batchWeight(b)).isEmpty();
        return bins.stream().mapToDouble(WarehouseLocationEntity::getCapacityKg).sum()+0.000001>=batchWeight(b);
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
        new WarehouseMultiBinSheets(requireActivity()).split(operatorSubtitle(b),com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b)),programme(b),mainGrade(b),
                bags,batchWeight(b),isPacked(b),proposed,alternatives,(parts,reason)->saveSplitPlan(b,parts,reason));
    }
    private String pairKey(List<WarehouseSplitPlanner.Part> parts){
        List<String> codes=new ArrayList<>();for(WarehouseSplitPlanner.Part p:parts)codes.add(p.bin.getCode());Collections.sort(codes);return String.join("+",codes);
    }
    private static void uploadPart(long farmId,WarehousePartEntity part){
        queueWarehouseWrite("warehouse_parts",part.id,farmId);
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
                        ||!Objects.equals(targetZone(db.qualityBatchDao().getBatchById(b.getId())),bin.getZone())||!restrictionFits(bin,programme(b))||!WarehouseSplitPlanner.fitsPart(bin,p.bags,p.kg))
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
                com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))+" · "+programme(b)+" · "+p.bin.getCode(),selectedPart,p.bin,isPacked(b),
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
                                            ||!WarehouseSplitPlanner.fitsPart(fresh,x.bags,x.kg))throw new IllegalStateException();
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
                com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))+" · "+programme(b)+" · "+dest.getCode(),proposed,dest,isPacked(b),
                reason->new Thread(()->{
                    if(!WarehouseSupervisorOverride.valid(session,reason))return;
                    try{
                        db.runInTransaction(()->{
                            WarehouseLocationEntity bin=db.warehouseDao().location(dest.getCode());
                            if(bin==null||bin.getCurrentBatchId()!=null||!restrictionFits(bin,programme(b))
                                    ||!WarehouseSplitPlanner.fitsPart(bin,p.bags,p.kg))throw new IllegalStateException();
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
                (isPacked(b)?"Packing area":"Intake")+" → "+bin.getCode()+" · "+com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))+" · "+programme(b)+" · "+part.bags+(isPacked(b)?" cartons · ":" bags · ")+fmt(part.kg)+" kg",part,bin,isPacked(b),reason->storePart(b,part,reason));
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
                if(current==null||DisposalExits.isDisposed(db,b.getId())||awaitingKernelQc(current)||fresh==null||fresh.confirmed||bin==null||!WarehouseSplitPlanner.fitsPart(bin,fresh.bags,fresh.kg)||!restrictionFits(bin,programme(b))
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
                    QualityBatchEntity batch=db.qualityBatchDao().getBatchById(b.getId());batch.setLocationCode(all.get(0).code);batch.setUpdatedAt(now);db.qualityBatchDao().update(batch);
                }
                db.warehouseDao().addMove(move);
            });
        }catch(Exception e){toast("The planned bin changed. Refresh and try again.");load();return;}
        part.confirmed=true;part.confirmedAt=now;part.confirmedBy=who;part.shift=shift;uploadPart(farmId,part);
        syncWarehouseLocation(farmId,db,db.warehouseDao().location(part.code));uploadMove(move);
        for(String code:released)syncWarehouseLocation(farmId,db,db.warehouseDao().location(code));
        for(WarehouseMoveEntity audit:sources)uploadMove(audit);
        QualityBatchEntity updated=db.qualityBatchDao().getBatchById(b.getId());syncBatchLocation(updated);
        List<WarehousePartEntity> all=db.warehouseDao().batchParts(farmId,b.getId());boolean complete=true;
        for(WarehousePartEntity p:all)if(!p.confirmed)complete=false;
        load();toast(complete?"All bins stored":"Part confirmed — remaining bins pending");
        if(isAdded())requireActivity().runOnUiThread(()->showLabels(updated,all,false,part.code));
    }
    private void showLabels(QualityBatchEntity b,List<WarehousePartEntity> parts,boolean reprint){showLabels(b,parts,reprint,null);}
    private void showLabels(QualityBatchEntity b,List<WarehousePartEntity> parts,boolean reprint,String focus){
        if(!AccessMap.canPrintWarehouseLabels(session.getUserRole(),businessRoles()))return;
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
    private void offerPackedStagingConsumption(QualityBatchEntity batch){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())){
            toast("You cannot confirm warehouse moves");return;
        }
        if(awaitingKernelQc(batch)){toast("Awaiting Kernel QC");return;}
        if(!packedStagingOnly(batch)){toast("Staging bins changed. Refresh and review the task.");load();return;}
        List<WarehouseLocationEntity> sources=packedStagingBins(batch);
        Set<String> expectedBins=new LinkedHashSet<>();for(WarehouseLocationEntity source:sources)expectedBins.add(source.getCode());
        String expectedVerdict=batch.getKernelQcVerdict();
        double expectedKg=batchWeight(batch);int expectedCartons=plannedUnits(batch);
        String zone="FAIL".equalsIgnoreCase(expectedVerdict)?"HELD":"FINISHED";
        WarehouseLocationEntity proposal=firstAvailableProposal(batch,Collections.emptySet());
        List<WarehouseLocationEntity> alternatives=proposal==null?Collections.emptyList():eligible(batch,zone,programme(batch));
        if(proposal!=null)alternatives.removeIf(location->proposal.getCode().equals(location.getCode()));
        Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(c,"Packed lot",readOnly(c,com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))
                +" · "+programme(batch)+" · "+fmt(expectedKg)+" kg · "+expectedCartons+" cartons")));
        form.addView(field(c,"Kernel QC",readOnly(c,"FAIL".equalsIgnoreCase(expectedVerdict)?"FAIL → Held / quarantine":"PASS → Finished")));
        LinearLayout sourceList=new LinearLayout(c);sourceList.setOrientation(LinearLayout.VERTICAL);
        for(WarehouseLocationEntity source:sources){
            WarehousePartEntity part=partsByCode.get(source.getCode());
            String units=part==null?"Bag record missing":part.bags+" bags";
            double kg=part==null?binWeight(source,batch):part.kg;
            sourceList.addView(readOnly(c,source.getCode()+" · "+units+" · "+fmt(kg)+" kg"),
                    margin(-1,-2,0,0,0,6));
        }
        form.addView(field(c,"Staging bins to clear",sourceList));
        View block=null;
        MaterialAutoCompleteTextView override=null;EditText reason=null;View reasonField=null;
        String[] labels=null;
        if(proposal==null){
            String blocked=packedStagingDestinationBlock(batch,zone,expectedKg);
            block=field(c,"Directed destination",readOnly(c,blocked));
            form.addView(block);
            form.addView(text("Staging remains occupied until an eligible destination is available.",14,0xFF625D55,false));
        }else{
            LinearLayout proposed=new LinearLayout(c);proposed.setOrientation(LinearLayout.VERTICAL);
            proposed.setPadding(dp(14),dp(12),dp(14),dp(12));proposed.setBackground(bg(0xFFE2F0E7,16,0));
            proposed.addView(text("PROPOSED DESTINATION",12,0xFF0E6B3C,true));
            proposed.addView(text(proposal.getCode(),20,0xFF1C1B1A,true));
            proposed.addView(text(labelZone(zone)+" · "+programme(batch)+" bay · empty · "+fmt(expectedKg)+" of "+fmt(proposal.getCapacityKg())+" kg",13,0xFF244331,false));
            form.addView(field(c,"Directed destination",proposed));
            labels=new String[alternatives.size()+1];labels[0]="No override — use "+proposal.getCode();
            for(int i=0;i<alternatives.size();i++)labels[i+1]=alternatives.get(i).getCode()+" · "+programmeDesignation(alternatives.get(i))+" · "+labelZone(zone)+" · empty";
            TextInputLayout overrideField=dropdownInput(c,labels);
            override=(MaterialAutoCompleteTextView)overrideField.getEditText();
            form.addView(field(c,"Override destination",overrideField));
            reason=sheetInput(c,"Why not the proposed destination?",false);
            reason.setMinHeight(dp(82));reason.setGravity(Gravity.TOP|Gravity.START);reason.setSingleLine(false);
            reasonField=field(c,"Reason (required if overriding)",reason);reasonField.setVisibility(View.GONE);form.addView(reasonField);
            EditText reasonInput=reason;View reasonContainer=reasonField;
            override.setOnItemClickListener((parent,view,pos,id)->reasonContainer.setVisibility(pos==0?View.GONE:View.VISIBLE));
        }
        final MaterialAutoCompleteTextView selectedOverride=override;
        final EditText overrideReason=reason;
        final String[] overrideLabels=labels;
        String title="Clear staging — confirm consumption";
        android.app.Dialog sheet=WarehouseSheet.show(requireActivity(),title,operatorSubtitle(batch),form,"Cancel","Confirm consumption",dialog->{
            if(proposal==null)return false;
            int pos=labelsIndex(selectedOverride,overrideLabels);String why=overrideReason.getText().toString().trim();
            if(pos>0&&why.isEmpty()){overrideReason.setError("A reason is required for an override");return false;}
            WarehouseLocationEntity destination=pos==0?proposal:alternatives.get(pos-1);
            String base=pos==0?"Clear staging — proposed "+labelZone(zone)+" destination accepted":"Clear staging — destination override: "+why;
            WarehouseSupervisorOverride.authorize(requireActivity(),session,base,
                    audit->consolidatePackedStagingConsumption(batch,destination,audit,expectedVerdict,expectedBins,expectedKg,expectedCartons));
            return true;
        },button->{if(proposal==null){button.setEnabled(false);button.setAlpha(.45f);}});
        if(proposal!=null)markMapLocation(proposal.getCode(),true);
        sheet.setOnDismissListener(d->clearMapMarks());
    }
    private String packedStagingDestinationBlock(QualityBatchEntity batch,String zone,double kg){
        String existing=putawayBlockReason(batch);
        String named="HELD".equals(zone)?"HELD / quarantine":programme(batch)+" "+labelZone(zone);
        if(existing.startsWith("Needs capacity")||(existing.startsWith("Needs ")&&existing.endsWith(" bin")))
            return "Needs an eligible "+named+" bin with capacity ≥ "+fmt(kg)+" kg";
        if(existing.startsWith("Eligible"))
            return "Needs an empty "+named+" bin with capacity ≥ "+fmt(kg)+" kg · "+existing;
        return existing;
    }
    private View batchSummaryField(Context c,QualityBatchEntity b,String programme,String grade,double weight){LinearLayout box=new LinearLayout(c);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(14),dp(9),dp(14),dp(9));box.setBackground(bg(0xFFF6F1E7,16,0xFFE8DDC9));String full=b.getBatchNumber()==null?"LOT-"+b.getId():b.getBatchNumber();box.addView(text(com.afrinuts.farmos.utils.LotDisplay.shortId(full,programme)+" · "+programme+" · "+grade+" · "+fmt(weight)+" kg",15,0xFF1C1B1A,false));return box;}

    private int labelsIndex(MaterialAutoCompleteTextView input,String[] labels){String value=input.getText()==null?"":input.getText().toString();for(int i=0;i<labels.length;i++)if(labels[i].equals(value))return i;return 0;}
    private TextInputLayout dropdownInput(Context c,String[] values){TextInputLayout box=new TextInputLayout(c);box.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_FILLED);box.setBoxBackgroundColor(0xFFF6F1E7);box.setBoxCornerRadii(dp(16),dp(16),dp(16),dp(16));box.setEndIconMode(TextInputLayout.END_ICON_DROPDOWN_MENU);box.setHintEnabled(false);MaterialAutoCompleteTextView input=new MaterialAutoCompleteTextView(box.getContext());input.setTextSize(16);input.setTextColor(0xFF1C1B1A);input.setPadding(dp(14),0,dp(14),0);input.setAdapter(new ArrayAdapter<>(c,android.R.layout.simple_list_item_1,values));input.setText(values[0],false);input.setThreshold(0);input.setKeyListener(null);input.setDropDownBackgroundDrawable(bg(0xFFFFFFFF,16,0xFFE8DDC9));box.addView(input,new TextInputLayout.LayoutParams(-1,dp(52)));return box;}
    private TextView readOnly(Context c,String value){TextView t=text(value,15,0xFF1C1B1A,false);t.setPadding(dp(14),dp(12),dp(14),dp(12));t.setBackground(bg(0xFFF6F1E7,16,0xFFE8DDC9));return t;}
    /** The same batch identity follows every part. A failed claim rolls the entire pick back. */
    private static boolean commitParts(AppDatabase db,QualityBatchEntity batch,List<WarehousePartEntity> sources,
                                       List<WarehouseLocationEntity> destinations,String zone,String who,String shift,String reason,boolean dispatchOut,SessionManager session){
        return commitParts(db,batch,sources,destinations,zone,who,shift,reason,dispatchOut,session,false,null);
    }
    private static boolean normalDispatchPick(AppDatabase db,QualityBatchEntity batch,String code) {
        return normalDispatchPick(db.warehouseDao().moves(batch.getFarmId()),batch,code,null);
    }
    private static boolean normalDispatchPick(List<WarehouseMoveEntity> history,QualityBatchEntity batch,String code,String offer) {
        if(code==null)return false;
        WarehouseMoveEntity latest=null;
        for(WarehouseMoveEntity m:history)
            if(m.getBatchId()==batch.getId()&&code.equals(m.getToCode())
                    &&(latest==null||m.getMovedAt()>latest.getMovedAt()))latest=m;
        if(latest==null||latest.getReason()==null)return false;
        return offer==null?latest.getReason().toLowerCase(Locale.ROOT).startsWith("dispatch pick")
                &&!latest.getReason().toLowerCase(Locale.ROOT).contains("fifo override")
                &&!latest.getReason().toLowerCase(Locale.ROOT).contains("manual")
                &&!latest.getReason().toLowerCase(Locale.ROOT).contains("blocked")
                :WarehouseDispatchPolicy.normalPick(latest.getReason(),offer);
    }
    private static boolean commitParts(AppDatabase db,QualityBatchEntity batch,List<WarehousePartEntity> sources,
                                       List<WarehouseLocationEntity> destinations,String zone,String who,String shift,String reason,boolean dispatchOut,SessionManager session,boolean normalDispatch,String[] failure){
        if(!normalDispatch && !WarehouseSupervisorOverride.valid(session,reason))return false;
        long farm=batch.getFarmId(),now=System.currentTimeMillis();
        List<WarehouseMoveEntity> moves=new ArrayList<>();List<WarehousePartEntity> changed=new ArrayList<>();
        List<String> touched=new ArrayList<>();
        try{
            db.runInTransaction(()->{
                if(DisposalExits.isDisposed(db,batch.getId()))throw new IllegalStateException("Lot disposed");
                List<WarehousePartEntity> fresh=db.warehouseDao().batchParts(farm,batch.getId());
                if(fresh.size()!=sources.size()||(!dispatchOut&&destinations.size()!=fresh.size()))throw new IllegalStateException("Parts are syncing. Refresh and retry.");
                long occupiedCount=db.warehouseDao().locations(farm).stream().filter(l->Objects.equals(l.getCurrentBatchId(),batch.getId())).count();
                if(occupiedCount!=fresh.size())throw new IllegalStateException("Occupied bins and parts disagree");
                Set<String> seen=new HashSet<>();
                for(int i=0;i<fresh.size();i++){
                    WarehousePartEntity p=fresh.get(i);
                    WarehouseLocationEntity from=db.warehouseDao().location(p.code);
                    if(!p.confirmed||!p.id.equals(sources.get(i).id))throw new IllegalStateException("Parts disagree. Refresh and retry.");
                    if(from==null||!Objects.equals(from.getCurrentBatchId(),batch.getId()))throw new IllegalStateException("Bin changed. Refresh and retry.");
                    if(dispatchOut){if(!"DISPATCH".equals(from.getZone()))throw new IllegalStateException("A part is not in Dispatch.");
                        if(normalDispatch&&!normalDispatchPick(db,batch,p.code))throw new IllegalStateException("Dispatch pick changed. Refresh and review.");}
                    else{
                        WarehouseLocationEntity dest=db.warehouseDao().location(destinations.get(i).getCode());
                        String prog=WarehouseProgramme.of(batch);
                        if(dest==null||!zone.equals(dest.getZone())||dest.getCurrentBatchId()!=null||"blocked".equalsIgnoreCase(dest.getStatus())
                                ||!WarehouseSplitPlanner.fitsPart(dest,p.bags,p.kg)||!WarehouseProgramme.fits(dest,prog,db.warehouseDao().locations(farm))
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
                b.setLocationCode(dispatchOut?null:destinations.get(0).getCode());b.setUpdatedAt(now);db.qualityBatchDao().update(b);
            });
            QualityBatchEntity b=db.qualityBatchDao().getBatchById(batch.getId());syncBatchLocation(b);
            for(String code:new HashSet<>(touched))syncWarehouseLocation(farm,db,db.warehouseDao().location(code));
            for(WarehouseMoveEntity m:moves)syncWarehouseMove(farm,m);
            for(WarehousePartEntity p:changed)uploadPart(farm,p);
            if(dispatchOut)for(WarehousePartEntity p:sources)FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("warehouse_parts").document(p.id).delete();
            return true;
        }catch(Exception e){if(failure!=null)failure[0]=e.getMessage()==null?"Bins changed. Refresh and retry.":e.getMessage();return false;}
    }
    private Map<String,WarehouseLocationEntity> binsByCode(){Map<String,WarehouseLocationEntity> m=new HashMap<>();for(WarehouseLocationEntity l:locations)m.put(l.getCode(),l);return m;}
    private List<WarehousePartEntity> completeParts(QualityBatchEntity b){
        List<WarehousePartEntity> p=partsByBatch.get(b.getId());return p!=null&&p.size()>1&&partsComplete(b.getId())?p:Collections.emptyList();
    }
    private void pickAll(QualityBatchEntity b,List<WarehousePartEntity> parts,List<WarehouseLocationEntity> dest,String zone,String why,String reason){
        if(dest.isEmpty()&&!"OUT".equals(zone)){toast("Set up eligible destination bins for the whole batch");return;}
        StringJoiner codes=new StringJoiner(" + ");for(WarehouseLocationEntity l:dest)codes.add(l.getCode());
        String summary=com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))+" · "+programme(b)+" · "+mainGrade(b)+" · "+parts.stream().mapToInt(p->p.bags).sum()+(isPacked(b)?" cartons · ":" bags · ")+fmt(batchWeight(b))+" kg";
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
            pickAll(batch,parts,dest,"DISPATCH",override==null?"FIFO head":"FIFO override","Dispatch pick"+(override==null?"":" · "+override));return;
        }
        List<WarehouseLocationEntity> dests=eligible(batch,"DISPATCH",programme(batch));
        if(dests.isEmpty()){toast("Set up an eligible Dispatch bin first");return;}
        WarehouseLocationEntity dest=dests.get(0);
        Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(c,"Batch to pick — "+(override==null?"FIFO head":"FIFO override"),
                readOnly(c,com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · "+programme(batch)+" · "+mainGrade(batch)+" · "+fmt(batchWeight(batch))+" kg")));
        LinearLayout bin=new LinearLayout(c);bin.setOrientation(LinearLayout.VERTICAL);bin.setPadding(dp(16),dp(14),dp(16),dp(14));bin.setBackground(bg(0xFFE2F0E7,20,0));
        bin.addView(text("PICK FROM BIN",13,0xFF0E6B3C,true));bin.addView(text(source.getCode(),24,0xFF1C1B1A,true));
        bin.addView(text(labelZone(source.getZone())+" · Bay "+source.getBay()+" · Rack "+source.getRack()+" · Level "+source.getLevel(),14,0xFF244331,false));
        form.addView(bin,margin(-1,-2,0,12,0,12));
        form.addView(field(c,"Deliver to",readOnly(c,"Dispatch — "+dest.getCode())));
        form.addView(field(c,canViewWarehouseOfferDetails(offer)?"Buyer":"Sale",
                readOnly(c,canViewWarehouseOfferDetails(offer)?offer.buyerName+" · "+offer.offerReference:"Approved sale")));
        markMapLocation(source.getCode(),false);
        android.app.Dialog sheet=WarehouseSheet.show(requireActivity(),"Directed picking",session.getUserName()+" · "+currentShift(batch),form,"Cancel","Confirm pick",dialog->{
            com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch current=approvedOfferFor(batch);
            if(current==null||!Objects.equals(current.saleId,offer.saleId)){toast("Sale record not found — do not dispatch");return false;}
            moveBatch(batch,source,dest,"Dispatch pick"+(override==null?"":" · "+override));return true;
        });
        sheet.setOnDismissListener(d->clearMapMarks());
    }
    private void confirmDispatch(QualityBatchEntity batch,WarehouseLocationEntity source){
        if(dispatchRecheckPending){toast("Checking sale approval. Please wait.");return;}
        if(source==null||!"DISPATCH".equals(source.getZone())||!Objects.equals(source.getCurrentBatchId(),batch.getId())){
            toast("Dispatch bin changed. Refresh Warehouse.");return;
        }
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())){toast("No access to confirm dispatch.");return;}
        com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch prior=approvedOfferFor(batch);
        if(prior==null){toast(saleStateText(batch));return;}
        dispatchRecheckPending=true;
        portalApiClient.listWarehouseDispatches(farmId,new com.afrinuts.farmos.data.remote.PortalApiClient.SaleOffersCallback(){
            @Override public void onSuccess(List<com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch> offers){
                dispatchRecheckPending=false;
                if(!isAdded())return;
                saleLookupGeneration++;saleOffersRequested=true;saleLookupComplete=true;saleLookupError=null;
                applyDispatchOffers(offers);
                com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch current=approvedOfferFor(batch);
                if(current==null||!Objects.equals(prior.saleId,current.saleId)
                        ||!Objects.equals(prior.buyerId,current.buyerId)){
                    render();toast("Sale record changed. Refresh and review before dispatch.");return;
                }
                verifyFinanceGate(batch, current, source, waived -> openConfirmDispatch(batch,source));
            }
            @Override public void onError(String message){
                dispatchRecheckPending=false;
                if(!isAdded())return;
                saleLookupGeneration++;saleLookupComplete=true;saleLookupError=message==null?"Check portal access":message;
                approvedAssignments.clear();saleOffersByBatch.clear();render();toast(saleStateText(batch));
            }
        });
    }
    private void verifyFinanceGate(QualityBatchEntity batch,
            com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer, WarehouseLocationEntity dispatchBin,
            java.util.function.Consumer<Boolean> allowed) {
        if (offer == null) { toast("Cannot verify upfront — do not dispatch"); return; }
        portalApiClient.financeGate(farmId,offer.saleId,batch.getBatchNumber(),
            new com.afrinuts.farmos.data.remote.PortalApiClient.FinanceCallback() {
                public void onSuccess(com.google.gson.JsonObject result) {
                    if (!isAdded()) return;
                    if (result.has("verified") && result.get("verified").getAsBoolean()
                            && result.has("allowed") && result.get("allowed").getAsBoolean()) {
                        allowed.accept(result.has("waived") && result.get("waived").getAsBoolean()); return;
                    }
                    long expected=result.has("expectedUpfront")?result.get("expectedUpfront").getAsLong():0;
                    long received=result.has("received")?result.get("received").getAsLong():0;
                    boolean financeAmounts=result.has("expectedUpfront")&&result.has("received");
                    com.google.gson.JsonObject sale=new com.google.gson.JsonObject();
                    sale.addProperty("offerId",offer.saleId); sale.addProperty("buyerId",offer.buyerId);
                    sale.addProperty("isSimulation",result.has("isSimulation") && result.get("isSimulation").getAsBoolean());
                    com.google.gson.JsonObject info=new com.google.gson.JsonObject();
                    if(canViewWarehouseFinance()){
                        info.addProperty("expectedUpfront",expected); info.addProperty("received",received);
                        info.addProperty("outstanding",result.has("outstanding")?result.get("outstanding").getAsLong():0);
                    }
                    android.content.Context app=requireContext().getApplicationContext(); long farm=farmId;
                    new Thread(()->new com.afrinuts.farmos.utils.FinanceStore(app,farm).audit("DISPATCH_BLOCKED",sale,info)).start();
                    String reason="Dispatch blocked — payment not yet confirmed.";
                    LinearLayout blocked=new LinearLayout(requireContext());
                    blocked.setOrientation(LinearLayout.VERTICAL);
                    String message=financeAmounts
                            ?reason+"\nExpected upfront: "+expected+" FCFA\nReceived: "+received+
                                " FCFA\nThe pick stays staged until the receipt is recorded."
                            :reason+"\n"+com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+
                                " · "+fmt(batchWeight(batch))+" kg · "+dispatchBin.getCode()+
                                "\nThe pick stays staged. Finance will confirm when dispatch can proceed.";
                    blocked.addView(text(message,15,0xFFB3402A,true));
                    if ("CEO".equals(AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles()))) {
                        android.widget.Button waiver=new android.widget.Button(requireContext());
                        waiver.setText("Open sale to record CEO waiver");
                        waiver.setOnClickListener(v->{
                            android.content.Intent intent=new android.content.Intent(requireContext(),com.afrinuts.farmos.ui.finance.FinanceHubActivity.class);
                            intent.putExtra(com.afrinuts.farmos.ui.finance.FinanceHubActivity.EXTRA_FINANCE_SALE_ID,offer.saleId);
                            startActivity(intent);
                        });
                        blocked.addView(waiver);
                    }
                    WarehouseSheet.show(requireActivity(), "Dispatch blocked", "", blocked,
                        "Close","Confirm dispatch",d->false,button->button.setEnabled(false));
                }
                public void onError(String message) { if(isAdded()) toast("Cannot verify upfront — do not dispatch"); }
            });
    }
    private void openConfirmDispatch(QualityBatchEntity batch,WarehouseLocationEntity source){
        com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=approvedOfferFor(batch);
        if(offer==null){toast("Sale record not found — do not dispatch");return;}
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())){toast("No access to confirm dispatch.");return;}
        List<WarehousePartEntity> parts=completeParts(batch);
        // Both single-bin and split lots use the same approval and confirmation sheet.
        Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(c,"Batch to dispatch",readOnly(c,com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),programme(batch))+" · "+fmt(batchWeight(batch))+" kg")));
        form.addView(field(c,"From bin",readOnly(c,parts.isEmpty()?source.getCode():
                parts.stream().map(p->p.code).collect(java.util.stream.Collectors.joining(" + ")))));
        form.addView(field(c,canViewWarehouseOfferDetails(offer)?"Buyer / Sale Offer":"Sale",
                readOnly(c,canViewWarehouseOfferDetails(offer)?offer.buyerName+" · "+offer.offerReference:"Approved sale")));
        WarehouseSheet.show(requireActivity(),"Confirm dispatch",session.getUserName()+" · "+currentShift(batch),form,"Cancel","Confirm dispatch",dialog->{
            com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch current=approvedOfferFor(batch);
            if(current==null||!Objects.equals(current.saleId,offer.saleId)||!Objects.equals(current.buyerId,offer.buyerId)){
                toast("Sale record changed. Refresh and review before dispatch.");return false;
            }
            verifyFinanceGate(batch,current,source,waived->{
                dialog.dismiss();
                finishConfirmedDispatch(batch,source,offer,waived);
            });
            return false;
        });
    }
    private void finishConfirmedDispatch(QualityBatchEntity batch,WarehouseLocationEntity source,
            com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer, boolean waived) {
            List<WarehousePartEntity> tracked=partsByBatch.get(batch.getId());
            if(tracked!=null&&!tracked.isEmpty()&&tracked.stream().anyMatch(p->!p.confirmed)){
                toast("Parts are syncing. Refresh and retry.");return;
            }
            List<String> codes=new ArrayList<>();
            if(tracked==null||tracked.isEmpty())codes.add(source.getCode());else for(WarehousePartEntity p:tracked)codes.add(p.code);
            boolean normal=codes.stream().allMatch(code->normalDispatchPick(movementHistory,batch,code,null));
            String base="Dispatch → out";
            if(normal)dispatchOut(batch,source,offer,base+(WarehouseSupervisorOverride.required(session)?" · Supervisor confirmed":""),true,waived);
            else {
                for(WarehouseMoveEntity m:movementHistory)if(m.getBatchId()==batch.getId()&&codes.contains(m.getToCode())
                        &&m.getReason()!=null&&m.getReason().contains("FIFO override:"))base+=" · "+m.getReason();
                WarehouseSupervisorOverride.authorize(requireActivity(),session,base,
                        reason->dispatchOut(batch,source,offer,reason,false,waived));
            }

    }
    private void dispatchOut(QualityBatchEntity batch,WarehouseLocationEntity source,
                             com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer,String reason,boolean normal,boolean waived){
        if(!normal&&!WarehouseSupervisorOverride.valid(session,reason)){toast("An override reason is required");return;}
        List<WarehousePartEntity> tracked=partsByBatch.get(batch.getId());
        if(tracked!=null&&!tracked.isEmpty()){
            String who=session.getUserName(),shift=currentShift(batch);
            new Thread(()->{String[] failure={null};
                boolean ok=commitParts(db,batch,tracked,Collections.emptyList(),"OUT",who,shift,reason,true,session,normal,failure);
                if(ok && waived) auditWaivedDispatch(offer);
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast(ok?"Dispatch confirmed":failure[0]==null?"Dispatch failed. Refresh and retry.":failure[0]);});
            }).start();return;
        }
        if(source==null){toast("Dispatch bin changed. Refresh Warehouse.");return;}
        String operator=session.getUserName(),shift=currentShift(batch);
        new Thread(()->{
            long now=System.currentTimeMillis();QualityBatchEntity[] saved={null};WarehouseMoveEntity[] audit={null};
            try{
                db.runInTransaction(()->{
                    QualityBatchEntity fresh=db.qualityBatchDao().getBatchById(batch.getId());
                    WarehouseLocationEntity bin=db.warehouseDao().location(source.getCode());
                    long occupied=db.warehouseDao().locations(batch.getFarmId()).stream().filter(l->Objects.equals(l.getCurrentBatchId(),batch.getId())).count();
                    if(occupied!=1)throw new IllegalStateException("Parts are syncing. Refresh and retry.");
                    if(fresh==null||bin==null||(normal&&!normalDispatchPick(db,batch,source.getCode()))||!"DISPATCH".equals(bin.getZone())||!Objects.equals(bin.getCurrentBatchId(),batch.getId())
                            ||db.warehouseDao().releaseBatch(source.getCode(),batch.getId(),now)!=1)
                        throw new IllegalStateException("Dispatch location changed");
                    fresh.setLocationCode(null);fresh.setUpdatedAt(now);db.qualityBatchDao().update(fresh);
                    WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,batch.getId(),source.getCode(),null,
                            reason,operator,shift,now,false);
                    db.warehouseDao().addMove(move);saved[0]=fresh;audit[0]=move;
                });
                syncBatchLocation(saved[0]);syncWarehouseLocation(farmId,db,db.warehouseDao().location(source.getCode()));uploadMove(audit[0]);
                if(waived) auditWaivedDispatch(offer);
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast("Dispatch confirmed");});
            }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->{toast("Dispatch location changed. Refresh and retry.");load();});}
        }).start();
    }
    private void auditWaivedDispatch(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer) {
        com.google.gson.JsonObject sale=new com.google.gson.JsonObject();
        sale.addProperty("offerId",offer.saleId); sale.addProperty("buyerId",offer.buyerId);
        com.google.gson.JsonObject fields=new com.google.gson.JsonObject();
        new com.afrinuts.farmos.utils.FinanceStore(requireContext().getApplicationContext(),farmId)
            .audit("DISPATCH_WAIVED",sale,fields);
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
            if(fresh.partIndex==1){QualityBatchEntity b=db.qualityBatchDao().getBatchById(batch.getId());b.setLocationCode(dest.getCode());b.setUpdatedAt(now);db.qualityBatchDao().update(b);}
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
        }if(isRejectRcn(b)){toast(REJECT_BLOCK_REASON);return;}if(from==null)return;List<WarehouseLocationEntity> options=new ArrayList<>();for(WarehouseLocationEntity l:locations)if(from.getZone().equals(l.getZone())&&!l.getCode().equals(from.getCode())&&l.getCurrentBatchId()==null&&!"blocked".equalsIgnoreCase(l.getStatus())&&l.getCapacityKg()>=batchWeight(b)&&restrictionFits(l,programme(b))&&readyHeldCompatible(l,b))options.add(l);options.sort(Comparator.comparingDouble(WarehouseLocationEntity::getCapacityKg).thenComparingInt(l->adjacencyScore(l,b,from.getZone())).thenComparing(WarehouseLocationEntity::getCode));if(options.isEmpty()){toast("No eligible empty bin with enough capacity");return;}String[] choices=new String[options.size()];for(int i=0;i<choices.length;i++)choices[i]=options.get(i).getCode()+" · "+programme(b)+" · "+("HELD".equals(options.get(i).getZone())?"Held":"Ready")+" · empty";Context c=requireContext();LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);form.addView(field(c,"Batch to move",readOnly(c,com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))+" · "+programme(b)+" · "+mainGrade(b)+" · "+fmt(batchWeight(b))+" kg")));form.addView(field(c,"From bin",readOnly(c,from.getCode()+" · "+labelZone(from.getZone())+" · Bay "+from.getBay()+" · Rack "+from.getRack()+" · Level "+from.getLevel())));Spinner dest=picker(c,choices);form.addView(field(c,"To bin",dest));EditText reason=sheetInput(c,"Why is this batch moving?",false);reason.setMinHeight(dp(82));reason.setGravity(Gravity.TOP|Gravity.START);reason.setSingleLine(false);form.addView(field(c,"Reason (required)",reason));form.addView(text("Only eligible empty bins are listed — same programme, state, and sufficient capacity. Both bins’ movement histories record the reason.",13,0xFF8C867C,false),margin(-1,-2,0,10,0,0));WarehouseSheet.show(requireActivity(),"Move batch",session.getUserName()+" · "+currentShift(b),form,"Cancel","Confirm move",dialog->{String why=reason.getText().toString().trim();if(why.isEmpty()){reason.setError("A reason is required");return false;}moveBatch(b,from,options.get(Math.max(0,dest.getSelectedItemPosition())),why);return true;});}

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
                    fresh.setLocationCode(null);fresh.setUpdatedAt(now);
                    db.qualityBatchDao().update(fresh);db.warehouseDao().addMove(move);saved[0]=fresh;
                });
                syncBatchLocation(saved[0]);syncWarehouseLocation(farmId,db,db.warehouseDao().location(location.getCode()));uploadMove(move);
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
        if(!WarehouseSupervisorOverride.valid(session,reason)){toast("A warehouse override reason is required.");return;}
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
                    fresh.setLocationCode(dest.getCode());fresh.setUpdatedAt(now);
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
            syncWarehouseLocation(farmId,db,savedTo);
            if(sourceCode[0]!=null)syncWarehouseLocation(farmId,db,db.warehouseDao().location(sourceCode[0]));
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
                for(String code:result.touched)syncWarehouseLocation(farmId,db,db.warehouseDao().location(code));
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

    private void consolidatePackedStagingConsumption(QualityBatchEntity batch,WarehouseLocationEntity destination,
                                                     String reason,String expectedVerdict,Set<String> expectedBins,
                                                     double expectedKg,int expectedCartons){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),businessRoles())){
            toast("You cannot confirm warehouse moves");return;
        }
        if(!WarehouseSupervisorOverride.valid(session,reason)){toast("A typed Supervisor reason is required.");return;}
        String who=session.getUserName(),shift=currentShift(batch);
        new Thread(()->{
            try{
                WarehouseConsolidation.Result result=WarehouseConsolidation.confirmStagingConsumption(db,farmId,
                        batch.getId(),destination.getCode(),who,shift,reason,expectedVerdict,expectedBins,expectedKg,expectedCartons);
                syncBatchLocation(result.batch);
                for(String code:result.touched)syncWarehouseLocation(farmId,db,db.warehouseDao().location(code));
                for(WarehouseMoveEntity move:result.moves)uploadMove(move);
                try{
                    FirebaseFirestore fs=FirebaseFirestore.getInstance();
                    com.google.firebase.firestore.CollectionReference collection=fs.collection("farms")
                            .document(String.valueOf(farmId)).collection("warehouse_parts");
                    com.google.firebase.firestore.WriteBatch writes=fs.batch();
                    for(WarehousePartEntity old:result.removed)writes.delete(collection.document(old.id));
                    Map<String,Object> data=new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(result.part),
                            new com.google.gson.reflect.TypeToken<Map<String,Object>>(){}.getType());
                    writes.set(collection.document(result.part.id),data);writes.commit();
                }catch(Exception ignored){}
                if(isAdded())requireActivity().runOnUiThread(()->{selected=destination;load();toast("Staging consumption confirmed · packed lot put away");});
            }catch(Exception e){
                if(isAdded())requireActivity().runOnUiThread(()->{toast("Cannot clear staging: "+e.getMessage());load();});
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
        form.addView(field(requireContext(),"Packed batch",readOnly(requireContext(),com.afrinuts.farmos.utils.LotDisplay.shortId(b.getBatchNumber(),programme(b))+" · "+fmt(batchWeight(b))+" kg")));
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
    private boolean fitsBatch(WarehouseLocationEntity l,QualityBatchEntity b){
        int count=recordedUnits(b);
        return WarehouseSplitPlanner.standardRcnPallet(l)&&count>0
                ? WarehouseSplitPlanner.fitsPart(l,count,batchWeight(b)) : l.getCapacityKg()>=batchWeight(b);
    }
    private List<WarehouseLocationEntity> eligible(QualityBatchEntity b,String zone,String programme){List<WarehouseLocationEntity> out=new ArrayList<>();if(isRejectRcn(b)||zone==null)return out;for(WarehouseLocationEntity l:locations)if(zone.equals(l.getZone())&&l.getCurrentBatchId()==null&&!processingReserved(l.getCode())&&!partsByCode.containsKey(l.getCode())&&!("blocked".equalsIgnoreCase(l.getStatus()))&&fitsBatch(l,b)&&restrictionFits(l,programme)&&readyHeldCompatible(l,b))out.add(l);out.sort(Comparator.comparingDouble(WarehouseLocationEntity::getCapacityKg).thenComparingInt(l->adjacencyScore(l,b,zone)).thenComparing(WarehouseLocationEntity::getCode));return out;}
    private int adjacencyScore(WarehouseLocationEntity candidate,QualityBatchEntity entering,String zone){QualityBatchEntity oldest=null;WarehouseLocationEntity anchor=null;for(WarehouseLocationEntity l:locations){if(!zone.equals(l.getZone())||l.getCurrentBatchId()==null)continue;QualityBatchEntity b=batches.get(l.getCurrentBatchId());if(b==null||!readyHeldCompatible(l,b))continue;StageRecordEntity s=latest.get(b.getId());boolean belongs="RCN".equals(zone)?isRcn(b)&&s==null:"STAGING".equals(zone)?s!=null&&s.getStage()<9:"HELD".equals(zone)?"FAIL".equalsIgnoreCase(b.getKernelQcVerdict()):isPacked(b);if(!belongs)continue;if(oldest==null||queueDate(b,zone)<queueDate(oldest,zone)||(queueDate(b,zone)==queueDate(oldest,zone)&&String.valueOf(b.getBatchNumber()).compareTo(String.valueOf(oldest.getBatchNumber()))<0)){oldest=b;anchor=l;}}if(anchor==null)return 0;int dist=Math.abs(numeric(anchor.getRack())-numeric(candidate.getRack()))*100+Math.abs(anchor.getLevel()-candidate.getLevel());if(!Objects.equals(anchor.getBay(),candidate.getBay()))dist+=10000;return dist;}
    private long queueDate(QualityBatchEntity b,String zone){if("FINISHED".equals(zone)||"DISPATCH".equals(zone)){StageRecordEntity s=latest.get(b.getId());if(s!=null)return s.getDate();}return b.getProcessingDate();}
    private int numeric(String s){try{return Integer.parseInt(s);}catch(Exception ignored){return 0;}}
    private boolean restrictionFits(WarehouseLocationEntity l,String p){return WarehouseProgramme.fits(l,p,locations);}
    private boolean readyHeldCompatible(WarehouseLocationEntity l,QualityBatchEntity b){
        return WarehouseProgramme.readyHeldCompatible(l,isRejectRcn(b),b.getKernelQcVerdict(),locations);
    }
    private String targetZone(QualityBatchEntity b){if(disposed(b)||isRejectRcn(b)||awaitingKernelQc(b))return null;if("FAIL".equalsIgnoreCase(b.getKernelQcVerdict()))return "HELD";if(isPacked(b))return "FINISHED";StageRecordEntity s=latest.get(b.getId());if(s!=null&&s.getStage()>0&&s.getStage()<9)return null;return "RCN";}
    private boolean isRcn(QualityBatchEntity b){return b.isRcn();}
    private boolean isPacked(QualityBatchEntity b){StageRecordEntity s=latest.get(b.getId());return s!=null&&s.getStage()>=9||"KERNEL".equalsIgnoreCase(b.getProductType());}
    private String programme(QualityBatchEntity b){return WarehouseProgramme.of(b);}
    private double batchWeight(QualityBatchEntity b){StageRecordEntity s=latest.get(b.getId());return isPacked(b)&&s!=null&&s.getStage()==9&&s.getOutputWeightKg()>0?s.getOutputWeightKg():isPacked(b)&&b.getKernelOutputKg()>0?b.getKernelOutputKg():b.getWeightKg();}

    private static final String SETUP_AUDIT_PREFIX="Warehouse setup · ";
    private static boolean mixedZone(String zone){return "HELD".equals(zone)||"DISPATCH".equals(zone);}
    private static String[] programmeOptions(String zone){return mixedZone(zone)?new String[]{"Mixed (either programme)","ORG","CONV"}:new String[]{"ORG","CONV"};}
    private static String programmeSelection(Object value){return "Mixed (either programme)".equals(value)?"ANY":String.valueOf(value);}
    private static boolean validProgramme(String zone,String p){return "ORG".equals(p)||"CONV".equals(p)||(mixedZone(zone)&&"ANY".equals(p));}
    private String nextBay(String zone,String programme){
        return WarehouseBayCodes.next(zone,zonePrefix(zone),programme,locations,movementHistory);
    }
    private String zonePrefix(String zone){return new String[]{"RCN","STG","FIN","HELD","DSP"}[Math.max(0,Arrays.asList(ZONES).indexOf(zone))];}
    private double practicalDefault(String zone){return "RCN".equals(zone)?1440:"STAGING".equals(zone)||"DISPATCH".equals(zone)?2500:1500;}
    private String moduleCode(String zone,String bay,int rack,int level){return zonePrefix(zone)+"-"+bay+"-"+String.format(Locale.ROOT,"%02d",rack)+"-"+level;}
    private void showBaySetup(){
        if(!scaleFixture&&!AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles()))return;
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        final boolean[] newBay={true};final Button[] submit={null};
        final Runnable[] rebuild={null};
        rebuild[0]=()->{
            form.removeAllViews();
            LinearLayout modes=new LinearLayout(requireContext());Button bayMode=button("New bay",newBay[0]),binMode=button("New bin",!newBay[0]);
            if(newBay[0])binMode.setBackgroundColor(0x00000000);else bayMode.setBackgroundColor(0x00000000);
            modes.setBackground(bg(0xFFECE4D5,28,0));modes.setPadding(dp(4),dp(4),dp(4),dp(4));
            modes.addView(bayMode,new LinearLayout.LayoutParams(0,dp(44),1));modes.addView(binMode,new LinearLayout.LayoutParams(0,dp(44),1));form.addView(modes,margin(-1,-2,0,0,0,12));
            bayMode.setOnClickListener(v->{newBay[0]=true;rebuild[0].run();});binMode.setOnClickListener(v->{newBay[0]=false;rebuild[0].run();});
            Spinner zone=picker(requireContext(),new String[]{"RCN — RCN store","STG — Processing staging","FIN — Finished kernels","HELD — Held / quarantine","DSP — Dispatch"});
            Spinner programme=picker(requireContext(),programmeOptions("RCN"));
            EditText racks=sheetInput(requireContext(),"10",true),levels=sheetInput(requireContext(),"3",true),cap=sheetInput(requireContext(),"1440",true);
            racks.setText(newBay[0]?"10":"11");levels.setText(newBay[0]?"3":"1");cap.setText("1440");
            Spinner bay=picker(requireContext(),new String[]{"No bays"});TextView locked=text("—",16,0xFF0E6B3C,true);
            locked.setGravity(Gravity.CENTER_VERTICAL);locked.setPadding(dp(12),0,dp(8),0);
            locked.setBackground(bg(0xFFE2F0E7,16,0xFFB9D6C3));
            LinearLayout preview=new LinearLayout(requireContext());preview.setOrientation(LinearLayout.VERTICAL);
            preview.setGravity(Gravity.CENTER);preview.setPadding(dp(14),dp(16),dp(14),dp(16));preview.setMinimumHeight(dp(94));
            GradientDrawable previewBackground=bg(0xFFF1ECE3,22,0);
            previewBackground.setStroke(dp(1),0xFFD8CBB5,dp(3),dp(3));preview.setBackground(previewBackground);
            TextView previewLabel=text(newBay[0]?"GENERATED BAY — PRINT THESE CODES\nON THE RACKS":"GENERATED CODE — PRINT THIS ON THE RACK",12,0xFF59544C,true);
            previewLabel.setGravity(Gravity.CENTER);preview.addView(previewLabel);
            TextView previewCode=text("",28,0xFF1C1B1A,true);previewCode.setGravity(Gravity.CENTER);
            preview.addView(previewCode,margin(-1,-2,0,5,0,0));
            TextView explanation=text("",14,0xFF8C867C,false),error=text("",13,0xFFB3402A,true);
            form.addView(field(requireContext(),"Zone",zone));
            if(newBay[0]){
                form.addView(pair(requireContext(),field(requireContext(),"Programme",programme),numberField("Capacity per bin (kg)",cap)));
                form.addView(pair(requireContext(),numberField("Racks",racks),numberField("Levels",levels)));
            }else{
                form.addView(field(requireContext(),"Bay",bay));
                form.addView(pair(requireContext(),numberField("Rack",racks),numberField("Level",levels)));
            }
            if(!newBay[0])form.addView(pair(requireContext(),numberField("Capacity (kg)",cap),field(requireContext(),"Programme · locked",locked)));
            for(int i=1;i<form.getChildCount();i++){
                View row=form.getChildAt(i);LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)row.getLayoutParams();
                lp.bottomMargin=dp(14);row.setLayoutParams(lp);
            }
            form.addView(preview,margin(-1,-2,0,0,0,8));form.addView(explanation);form.addView(error);
            final List<String> bayKeys=new ArrayList<>();
            Runnable loadBays=()->{
                bayKeys.clear();TreeMap<String,List<WarehouseLocationEntity>> map=new TreeMap<>();
                String z=ZONES[zone.getSelectedItemPosition()];
                for(WarehouseLocationEntity l:locations)if(z.equals(l.getZone()))map.computeIfAbsent(l.getBay(),k->new ArrayList<>()).add(l);
                List<String> labels=new ArrayList<>();for(Map.Entry<String,List<WarehouseLocationEntity>> e:map.entrySet()){
                    bayKeys.add(e.getKey());labels.add("Bay "+bayName(z,e.getKey())+" · "+designation(e.getValue())+" · "+used(e.getValue())+"/"+e.getValue().size());
                }
                if(labels.isEmpty())labels.add("No bays in this zone");
                bay.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,labels));
            };
            Runnable update=()->{
                String z=ZONES[zone.getSelectedItemPosition()];
                String pr=newBay[0]?programmeSelection(programme.getSelectedItem()):"";
                String b=newBay[0]?nextBay(z,pr):bay.getSelectedItemPosition()>=0&&bay.getSelectedItemPosition()<bayKeys.size()?bayKeys.get(bay.getSelectedItemPosition()):"";
                if(!newBay[0]){for(WarehouseLocationEntity l:locations)if(z.equals(l.getZone())&&b.equals(l.getBay())){pr=programmeOf(l);break;}locked.setText(pr.isEmpty()?"—":("ANY".equals(pr)?"Mixed":pr)+" · from bay");}
                int r=positive(racks),lv=positive(levels),n= newBay[0]&&r>0&&lv>0&&r<=499&&lv<=499?r*lv:1;
                String message="";
                if(b.isEmpty())message="Create a bay first.";
                else if(r<=0||lv<=0||newBay[0]&&(long)r*lv>499)message="Enter positive dimensions. A single atomic save supports up to 499 bins.";
                else if(capacityValue(cap)<=0)message="Enter a positive capacity.";
                else if(!newBay[0]&&locationCodeUsed(moduleCode(z,b,r,lv)))message="That location code already exists or was retired.";
                if(message.isEmpty()){
                    String first=moduleCode(z,b,newBay[0]?1:r,newBay[0]?1:lv);
                    String last=moduleCode(z,b,r,lv);
                    previewCode.setText(newBay[0]?zonePrefix(z)+"-"+b:first);
                    explanation.setText(newBay[0]?"Creates "+n+" empty bins · "+first+" … "+last+" · "+
                            fmt(n*capacityValue(cap))+" kg practical capacity · "+("HELD".equals(z)?"Held":"Ready")+
                            ". "+("ANY".equals(pr)?"Mixed bay — ORG and CONV lots may sit in neighbouring bins, never mixed in one bin. ":"")+"The bay code is the next "+("ANY".equals(pr)?"Mixed":pr)+" code in "+labelZone(z)+
                            " — generated, never typed, never reused. Legacy bays A, B and C keep their labels and lot locations. New bays use codes such as RCN-O02; existing bays are never renumbered.":
                            "One empty bin joins Bay "+bayName(z,b)+". Its programme is the bay’s — locked, generated and never reused.");
                }else{previewCode.setText("—");explanation.setText("");}
                error.setText(message);if(submit[0]!=null){submit[0].setText(newBay[0]?"Add bay":"Add bin");submit[0].setEnabled(message.isEmpty());submit[0].setAlpha(message.isEmpty()?1f:.45f);}
            };
            final String[] previous={""};
            zone.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> a){}
                public void onItemSelected(AdapterView<?> a,View v,int pos,long id){
                    String z=ZONES[pos];if(!z.equals(previous[0])){previous[0]=z;if(newBay[0])programme.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,programmeOptions(z)));cap.setText(String.valueOf((int)practicalDefault(z)));if(newBay[0])levels.setText("STAGING".equals(z)||"DISPATCH".equals(z)?"1":"3");if(!newBay[0])loadBays.run();}update.run();
                }
            });
            AdapterView.OnItemSelectedListener listen=new AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> a){} public void onItemSelected(AdapterView<?> a,View v,int p,long id){update.run();}
            };
            programme.setOnItemSelectedListener(listen);bay.setOnItemSelectedListener(listen);
            android.text.TextWatcher watcher=new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int st,int count,int after){}
                public void onTextChanged(CharSequence s,int st,int before,int count){update.run();}
                public void afterTextChanged(android.text.Editable e){}
            };
            racks.addTextChangedListener(watcher);levels.addTextChangedListener(watcher);cap.addTextChangedListener(watcher);
            if(!newBay[0])loadBays.run();update.run();
            form.setTag((Runnable)()->{});
            // Capture the current form values when the sheet's save button is pressed.
            form.setTag((java.util.function.Consumer<android.app.Dialog>)dialog->{
                String z=ZONES[zone.getSelectedItemPosition()];
                if(!newBay[0]&&(bay.getSelectedItemPosition()<0||bay.getSelectedItemPosition()>=bayKeys.size())){error.setText("Create a bay first.");return;}
                String b=newBay[0]?nextBay(z,programmeSelection(programme.getSelectedItem())):bayKeys.get(bay.getSelectedItemPosition());
                String pr=newBay[0]?programmeSelection(programme.getSelectedItem()):"";
                if(!newBay[0])for(WarehouseLocationEntity l:locations)if(z.equals(l.getZone())&&b.equals(l.getBay())){pr=programmeOf(l);break;}
                if(!validProgramme(z,pr)){error.setText("Assign a valid programme to this bay first.");return;}
                saveWarehouseSetup(z,b,pr,newBay[0],positive(racks),positive(levels),capacityValue(cap),dialog,error,submit[0]);
            });
        };
        rebuild[0].run();
        WarehouseSheet.showScrollableActions(requireActivity(),"Add bay / bin","Management only · five zones fixed — add bays and bins inside them",form,"Cancel","Save",dialog->{
            @SuppressWarnings("unchecked") java.util.function.Consumer<android.app.Dialog> save=(java.util.function.Consumer<android.app.Dialog>)form.getTag();
            if(save!=null)save.accept(dialog);return false;
        },button->{submit[0]=button;button.setText(newBay[0]?"Add bay":"Add bin");});
    }
    private Button findSheetButton(View view,String label){
        View root=view.getRootView();return findButton(root,label);
    }
    private Button findButton(View v,String label){
        if(v instanceof Button&&label.contentEquals(((Button)v).getText()))return (Button)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){Button b=findButton(g.getChildAt(i),label);if(b!=null)return b;}}
        return null;
    }
    private int positive(EditText e){try{return Integer.parseInt(e.getText().toString().trim());}catch(Exception ex){return 0;}}
    private double capacityValue(EditText e){try{return Double.parseDouble(e.getText().toString().trim());}catch(Exception ex){return 0;}}
    private boolean locationCodeUsed(String code){
        for(WarehouseLocationEntity l:locations)if(code.equals(l.getCode()))return true;
        for(WarehouseMoveEntity m:movementHistory)if(m.getReason()!=null&&m.getReason().startsWith(SETUP_AUDIT_PREFIX)&&m.getReason().contains("\nCodes: "+code+"\n"))return true;
        return false;
    }
    private void saveWarehouseSetup(String zone,String bay,String programme,boolean whole,int racks,int levels,double cap,
                                    android.app.Dialog dialog,TextView error,Button submit){
        if(scaleFixture){error.setText("Simulation · changes are not saved.");return;}
        if(!validProgramme(zone,programme)||racks<=0||levels<=0||cap<=0||bay.isEmpty()||whole&&(long)racks*levels>499){error.setText("Check the setup fields.");return;}
        if(submit!=null)submit.setEnabled(false);
        android.content.Context app=requireContext().getApplicationContext();String who=session.getUserName();
        List<WarehouseLocationEntity> created=new ArrayList<>();
        new Thread(()->{
            try{
                db.runInTransaction(()->{
                    List<WarehouseLocationEntity> current=db.warehouseDao().locations(farmId);
                    List<WarehouseMoveEntity> auditHistory=db.warehouseDao().moves(farmId);
                    for(WarehouseLocationEntity l:current)if(zone.equals(l.getZone())&&bay.equals(l.getBay())){
                        if(whole)throw new IllegalStateException("That bay already exists. Try again.");
                        if(!programme.equals(programmeOf(l)))throw new IllegalStateException("Programme must match the bay.");
                    }
                    List<WarehouseLocationEntity> added=new ArrayList<>();List<String> codes=new ArrayList<>();
                    long now=System.currentTimeMillis();
                    for(int r=whole?1:racks;r<=racks;r++)for(int lv=whole?1:levels;lv<=levels;lv++){
                        String code=moduleCode(zone,bay,r,lv);
                        for(WarehouseLocationEntity l:current)if(code.equals(l.getCode()))throw new IllegalStateException("That location code already exists");
                        for(WarehouseMoveEntity m:auditHistory)if(m.getReason()!=null&&m.getReason().startsWith(SETUP_AUDIT_PREFIX)&&m.getReason().contains("\nCodes: "+code+"\n"))throw new IllegalStateException("Retired location codes cannot be reused.");
                        codes.add(code);added.add(new WarehouseLocationEntity(code,farmId,zone,bay,String.format(Locale.ROOT,"%02d",r),lv,cap,programme,"HELD".equals(zone)?"held":"available",null,now,false));
                    }
                    for(WarehouseLocationEntity l:added)db.warehouseDao().putLocation(l);
                    created.addAll(added);
                    String id=UUID.randomUUID().toString();
                    String reason=SETUP_AUDIT_PREFIX+(whole?"New bay":"New bin")+" · "+programme+"\nCodes: "+String.join("\nCodes: ",codes)+"\n";
                    db.warehouseDao().addMove(new WarehouseMoveEntity(id,farmId,0,null,codes.get(0),reason,who,"Setup",now,false));
                    db.syncDao().insert(new SyncEntity("warehouse_setup",id,String.valueOf(farmId),SyncEntity.SyncAction.CREATE));
                });
                com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();
                if(isAdded())requireActivity().runOnUiThread(()->{
                    dialog.dismiss();load();toast("Warehouse capacity added");
                    new WarehouseMultiBinSheets(requireActivity()).rackPlates(created,programme,whole,()->{
                        long now=System.currentTimeMillis();
                        new Thread(()->{for(WarehouseLocationEntity bin:created){
                            WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,0,null,
                                    bin.getCode(),"Rack plate printed",who,"Setup",now,false);
                            db.warehouseDao().addMove(move);syncWarehouseMove(farmId,move);
                        }
                        com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();
                        }).start();
                    });
                });
            }catch(RuntimeException ex){if(isAdded())requireActivity().runOnUiThread(()->{error.setText(ex.getMessage());if(submit!=null)submit.setEnabled(true);});}
        }).start();
    }

    private void showLocationEditor(WarehouseLocationEntity original){
        if(!AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles()))return;
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        form.addView(field(requireContext(),"Location",readOnly(requireContext(),original.getCode())));
        form.addView(field(requireContext(),"Programme · from bay",readOnly(requireContext(),programmeOf(original))));
        EditText rack=sheetInput(requireContext(),"Rack",true),level=sheetInput(requireContext(),"Level",true),capacity=sheetInput(requireContext(),"Capacity (kg)",true);
        rack.setText(original.getRack());level.setText(String.valueOf(original.getLevel()));capacity.setText(String.valueOf((long)original.getCapacityKg()));
        boolean occupied=original.getCurrentBatchId()!=null;rack.setEnabled(!occupied);level.setEnabled(!occupied);
        form.addView(pair(requireContext(),field(requireContext(),"Rack",rack),field(requireContext(),"Level",level)));
        form.addView(field(requireContext(),"Capacity (kg)",capacity));
        form.addView(text(occupied?"Move the batch out before changing this location code.":"Capacity corrections are for setup errors only. The zone and bay remain fixed.",13,0xFF625D55,false));
        WarehouseSheet.showScrollableActions(requireActivity(),"Edit location","Management only",form,"Cancel","Save changes",dialog->{
            int r=positive(rack),lv=positive(level);double cap=capacityValue(capacity);
            if(r<=0||lv<=0||!Double.isFinite(cap)||cap<=0){capacity.setError("Enter positive values");return false;}
            String code=moduleCode(original.getZone(),original.getBay(),r,lv);
            if(occupied&&!code.equals(original.getCode())){toast("Move the batch out before changing this location code");return false;}
            android.content.Context app=requireContext().getApplicationContext();String who=session.getUserName();
            new Thread(()->{
                try{
                    db.runInTransaction(()->{
                        WarehouseLocationEntity current=db.warehouseDao().location(original.getCode());
                        if(current==null)throw new IllegalStateException("Location changed. Refresh and try again.");
                        boolean rename=!code.equals(current.getCode());
                        if(rename&&current.getCurrentBatchId()!=null)throw new IllegalStateException("Move the batch out before changing this location code");
                        if(rename){
                            if(db.warehouseDao().location(code)!=null)throw new IllegalStateException("That location code already exists");
                            for(WarehouseMoveEntity m:db.warehouseDao().moves(farmId))
                                if(m.getReason()!=null&&m.getReason().startsWith(SETUP_AUDIT_PREFIX)&&m.getReason().contains("\nCodes: "+code+"\n"))
                                    throw new IllegalStateException("Retired location codes cannot be reused.");
                            if(db.warehouseDao().deleteEmptyLocation(current.getCode())!=1)throw new IllegalStateException("Location changed.");
                            current=new WarehouseLocationEntity(code,farmId,current.getZone(),current.getBay(),String.format(Locale.ROOT,"%02d",r),lv,cap,current.getProgrammeRestriction(),current.getStatus(),null,System.currentTimeMillis(),false);
                        }else{current.setCapacityKg(cap);current.setUpdatedAt(System.currentTimeMillis());current.setSynced(false);}
                        db.warehouseDao().putLocation(current);
                        String id=UUID.randomUUID().toString();
                        String reason=SETUP_AUDIT_PREFIX+"Edit location\nCodes: "+code+"\nCodes: "+original.getCode()+"\n";
                        db.warehouseDao().addMove(new WarehouseMoveEntity(id,farmId,0,original.getCode(),code,reason,who,"Setup",System.currentTimeMillis(),false));
                        db.syncDao().insert(new SyncEntity("warehouse_setup",id,String.valueOf(farmId),SyncEntity.SyncAction.UPDATE));
                    });
                    com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();
                    if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast("Location updated");});
                }catch(RuntimeException ex){if(isAdded())requireActivity().runOnUiThread(()->toast(ex.getMessage()));}
            }).start();return true;
        });
    }
    private String defaultCapacityHint(String zone){switch(zone){case "RCN":return "1500";case "STAGING":return "2500";case "FINISHED":case "HELD":return "1500";case "DISPATCH":return "2500";default:return "1500";}}
    private Spinner picker(Context c,String[] values){
        Spinner s=new Spinner(c,Spinner.MODE_DROPDOWN);
        s.setAdapter(new ArrayAdapter<String>(c,android.R.layout.simple_spinner_dropdown_item,values){
            @Override public View getDropDownView(int position,View convertView,ViewGroup parent){
                TextView item=text(getItem(position),16,0xFF1C1B1A,false);
                item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(16),0,dp(16),0);
                item.setMinHeight(dp(48));return item;
            }
        });
        s.setPopupBackgroundDrawable(bg(0xFFFFFFFF,16,0xFFE8DDC9));
        GradientDrawable field=bg(0xFFF6F1E7,16,0xFFE8DDC9);
        android.graphics.drawable.Drawable arrow=androidx.core.content.ContextCompat.getDrawable(c,com.afrinuts.farmos.R.drawable.ic_chevron_down).mutate();
        android.graphics.drawable.LayerDrawable background=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{field,arrow});
        background.setLayerInset(1,0,0,dp(12),0);background.setLayerSize(1,dp(18),dp(18));
        background.setLayerGravity(1,Gravity.RIGHT|Gravity.CENTER_VERTICAL);s.setBackground(background);
        s.setPadding(dp(10),0,dp(34),0);return s;
    }
    private EditText sheetInput(Context c,String hint,boolean number){EditText e=new EditText(c);e.setSingleLine(true);e.setTextSize(16);e.setHint(hint);e.setPadding(dp(14),0,dp(14),0);e.setBackground(bg(0xFFF6F1E7,16,0xFFE8DDC9));if(number)e.setInputType(InputType.TYPE_CLASS_NUMBER);return e;}
    private View numberField(String label,EditText input){
        LinearLayout control=new LinearLayout(requireContext());control.setGravity(Gravity.CENTER_VERTICAL);
        control.setPadding(dp(12),0,dp(8),0);control.setBackground(bg(0xFFF6F1E7,16,0xFFE8DDC9));
        input.setBackgroundColor(0x00000000);input.setPadding(0,0,0,0);
        control.addView(input,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout steps=new LinearLayout(requireContext());steps.setOrientation(LinearLayout.VERTICAL);
        steps.setGravity(Gravity.CENTER);steps.setBackground(bg(0xFFECE4D5,8,0));
        for(int direction:new int[]{1,-1}){
            TextView arrow=text(direction>0?"⌃":"⌄",13,0xFF625D55,true);
            arrow.setGravity(Gravity.CENTER);arrow.setContentDescription((direction>0?"Increase ":"Decrease ")+label);
            steps.addView(arrow,new LinearLayout.LayoutParams(dp(24),dp(17)));
            arrow.setOnClickListener(v->{int next=Math.max(1,positive(input)+direction);
                input.setText(String.valueOf(next));input.setSelection(input.length());});
        }
        control.addView(steps,new LinearLayout.LayoutParams(-2,-2));
        return field(requireContext(),label,control);
    }
    private boolean containsFieldInput(View view){
        if(view instanceof EditText||view instanceof Spinner)return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(containsFieldInput(group.getChildAt(i)))return true;}
        return false;
    }
    private View field(Context c,String label,View control){LinearLayout box=new LinearLayout(c);box.setOrientation(LinearLayout.VERTICAL);TextView t=text(label,13,0xFF403C36,true);box.addView(t,margin(-1,-2,0,0,0,6));int h=Math.max(control.getMinimumHeight(),dp(52));boolean content=control instanceof ViewGroup&&!containsFieldInput(control);if(control instanceof TextView&&!(control instanceof EditText)||content){control.setMinimumHeight(h);box.addView(control,new LinearLayout.LayoutParams(-1,-2));}else box.addView(control,new LinearLayout.LayoutParams(-1,h));return box;}
    private LinearLayout pair(Context c,View left,View right){LinearLayout row=new LinearLayout(c);row.addView(left,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,-2,1);rp.leftMargin=dp(12);row.addView(right,rp);return row;}
    private int indexOf(String[] values,String value){for(int i=0;i<values.length;i++)if(Objects.equals(values[i],value))return i;return 0;}
    private String conflictingBayProgramme(String zone,String bay,String requested,WarehouseLocationEntity editing){if(!"RCN".equals(zone)&&!"STAGING".equals(zone)&&!"FINISHED".equals(zone))return null;if(!"ORG".equalsIgnoreCase(requested)&&!"CONV".equalsIgnoreCase(requested))return null;for(WarehouseLocationEntity location:locations){if(!zone.equals(location.getZone())||!bay.equalsIgnoreCase(location.getBay()))continue;if(editing!=null&&editing.getCode().equals(location.getCode()))continue;String current=location.getProgrammeRestriction();if(("ORG".equalsIgnoreCase(current)||"CONV".equalsIgnoreCase(current))&&!requested.equalsIgnoreCase(current))return current.toUpperCase(Locale.ROOT);}return null;}
    private String zoneCode(String zone,String bay,String rack,String level){String prefix="RCN";for(int i=0;i<ZONES.length;i++)if(ZONES[i].equals(zone)){prefix=new String[]{"RCN","STG","FIN","HELD","DSP"}[i];break;}return prefix+"-"+(bay.isEmpty()?"A":bay.toUpperCase(Locale.ROOT))+"-"+(rack.isEmpty()?"01":String.format(Locale.ROOT,"%02d",Integer.parseInt(rack)))+"-"+(level.isEmpty()?"1":level);}

    private void showLocationActions(View anchor,WarehouseLocationEntity location,boolean canManage,boolean canDelete){
        LinearLayout content=new LinearLayout(requireContext());content.setOrientation(LinearLayout.VERTICAL);content.setPadding(0,dp(6),0,dp(6));content.setBackground(bg(0xFFFFFFFF,12,0));
        android.widget.PopupWindow popup=new android.widget.PopupWindow(content,dp(220),ViewGroup.LayoutParams.WRAP_CONTENT,true);popup.setBackgroundDrawable(bg(0xFFFFFFFF,12,0));popup.setOutsideTouchable(true);popup.setElevation(dp(12));popup.setAnimationStyle(android.R.style.Animation_Dialog);
        if(canManage)addLocationAction(content,"Change bay programme",()->{popup.dismiss();showBayDesignation(location);});
        if(canManage)addLocationAction(content,"blocked".equalsIgnoreCase(location.getStatus())?"Unblock location":"Block location",()->{popup.dismiss();toggleBlocked(location);});
        if(canDelete)addLocationAction(content,"Delete location",()->{popup.dismiss();confirmDeleteLocation(location);});
        if(canDeleteEntireBay())addLocationAction(content,"Delete entire bay",()->{popup.dismiss();confirmDeleteBay(location.getZone(),location.getBay());});
        popup.showAsDropDown(anchor,0,dp(4),Gravity.END);
    }
    private void showBayDesignation(WarehouseLocationEntity location){
        if(!AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles()))return;
        List<WarehouseLocationEntity> bayBins=new ArrayList<>();
        for(WarehouseLocationEntity l:locations)if(location.getZone().equals(l.getZone())&&location.getBay().equals(l.getBay()))bayBins.add(l);
        if(used(bayBins)>0){toast("Only a completely empty bay can change programme.");return;}
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        String[] options=programmeOptions(location.getZone());
        Spinner programme=picker(requireContext(),options);
        for(int i=0;i<options.length;i++)if(programmeSelection(options[i]).equals(programmeOf(location)))programme.setSelection(i);
        EditText reason=sheetInput(requireContext(),"Reason for change",false);
        form.addView(field(requireContext(),"Programme",programme));form.addView(field(requireContext(),"Required reason",reason));
        form.addView(text("All bins in this empty bay change together. Existing codes and rack labels stay fixed.",13,0xFF625D55,false));
        WarehouseSheet.showScrollableActions(requireActivity(),"Change bay programme","Management only",form,"Cancel","Save change",dialog->{
            String next=programmeSelection(programme.getSelectedItem()),why=reason.getText().toString().trim().replaceAll("[\r\n]+"," ");
            if(!validProgramme(location.getZone(),next)){toast("Invalid programme");return false;}
            if(why.isEmpty()){reason.setError("A reason is required");return false;}
            android.content.Context app=requireContext().getApplicationContext();String who=session.getUserName();
            new Thread(()->{
                try{
                    db.runInTransaction(()->{
                        List<WarehouseLocationEntity> current=new ArrayList<>();
                        for(WarehouseLocationEntity l:db.warehouseDao().locations(farmId))
                            if(location.getZone().equals(l.getZone())&&location.getBay().equals(l.getBay()))current.add(l);
                        if(current.isEmpty()||current.size()>499||used(current)>0)throw new IllegalStateException("Bay must be completely empty.");
                        List<String> codes=new ArrayList<>();long now=System.currentTimeMillis();
                        for(WarehouseLocationEntity l:current){codes.add(l.getCode());l.setProgrammeRestriction(next);l.setUpdatedAt(now);l.setSynced(false);db.warehouseDao().putLocation(l);}
                        String id=UUID.randomUUID().toString();
                        String audit=SETUP_AUDIT_PREFIX+"Change programme · "+next+" · "+why+"\nCodes: "+String.join("\nCodes: ",codes)+"\n";
                        db.warehouseDao().addMove(new WarehouseMoveEntity(id,farmId,0,null,codes.get(0),audit,who,"Setup",now,false));
                        db.syncDao().insert(new SyncEntity("warehouse_setup",id,String.valueOf(farmId),SyncEntity.SyncAction.UPDATE));
                    });
                    com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();
                    if(isAdded())requireActivity().runOnUiThread(()->{
                        selected=null;load();toast("Bay programme updated");
                        new WarehouseMultiBinSheets(requireActivity()).rackPlates(bayBins,next,true,()->{
                            long now=System.currentTimeMillis();
                            new Thread(()->{for(WarehouseLocationEntity bin:bayBins){
                                WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farmId,0,null,
                                        bin.getCode(),"Rack plate printed",who,"Setup",now,false);
                                db.warehouseDao().addMove(move);syncWarehouseMove(farmId,move);
                            }com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();}).start();
                        });
                    });
                }catch(RuntimeException ex){if(isAdded())requireActivity().runOnUiThread(()->toast(ex.getMessage()));}
            }).start();return true;
        });
    }
    private void addLocationAction(LinearLayout menu,String label,Runnable action){TextView item=text(label,16,0xFF59544C,false);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(18),0,dp(18),0);item.setBackgroundResource(android.R.drawable.list_selector_background);menu.addView(item,new LinearLayout.LayoutParams(-1,dp(56)));item.setOnClickListener(v->action.run());}
    private boolean canDeleteEntireBay(){
        UserEntity.UserRole role=session.getUserRole();
        return !scaleFixture&&(role==UserEntity.UserRole.OWNER||role==UserEntity.UserRole.CEO);
    }
    private List<WarehouseLocationEntity> bayBins(List<WarehouseLocationEntity> all,String zone,String bay){
        List<WarehouseLocationEntity> result=new ArrayList<>();
        for(WarehouseLocationEntity l:all)if(zone.equals(l.getZone())&&bay.equals(l.getBay()))result.add(l);
        result.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        return result;
    }
    private List<String> bayCodes(List<WarehouseLocationEntity> bins){
        List<String> codes=new ArrayList<>();for(WarehouseLocationEntity l:bins)codes.add(l.getCode());return codes;
    }
    private Set<String> remoteBayTargets(List<String> codes) throws Exception {
        return com.afrinuts.farmos.data.warehouse.WarehouseBaySafety.remoteTargets(
            FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farmId)),codes);
    }
    private String bayBlock(String name,List<WarehouseLocationEntity> bins,Set<String> targets){
        Set<String> open=new HashSet<>(targets);
        for(WarehouseProcessingPickEntity pick:db.processingPickDao().all(farmId))
            if("PENDING".equals(pick.status)||"BLOCKED".equals(pick.status)){open.add(pick.sourceBin);open.add(pick.stagingBin);}
        for(WarehouseTask task:browserTasks)if(task.destination!=null&&!task.destination.isEmpty())open.add(task.destination);
        return com.afrinuts.farmos.data.warehouse.WarehouseBaySafety.localBlock(name,bins,db.warehouseDao().parts(farmId),open);
    }
    private void confirmDeleteBay(String zone,String bay){
        if(!canDeleteEntireBay())return;
        String name=bayName(zone,bay);
        new Thread(()->{
            try{
                List<WarehouseLocationEntity> bins=bayBins(db.warehouseDao().locations(farmId),zone,bay);
                Set<String> targets=remoteBayTargets(bayCodes(bins));
                String block=bayBlock(name,bins,targets);
                if(isAdded())requireActivity().runOnUiThread(()->{
                    if(!canDeleteEntireBay())return;
                    if(block!=null){toast(block);return;}
                    if(bins.size()>499){toast("Bay exceeds the atomic deletion limit.");return;}
                    com.afrinuts.farmos.ui.FarmActionConfirmationDialog.show(requireContext(),"Delete entire bay?",
                        "Delete "+name+" in "+labelZone(zone)+" ("+bins.size()+" bins)? These codes are retired and never reused.",
                        "Delete",()->deleteBay(zone,bay,bayCodes(bins)));
                });
            }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->toast("Could not verify open tasks. Reconnect and try again."));}
        }).start();
    }
    private void deleteBay(String zone,String bay,List<String> approvedCodes){
        if(!canDeleteEntireBay())return;
        android.content.Context app=requireContext().getApplicationContext();String who=session.getUserName();
        String name=bayName(zone,bay);
        new Thread(()->{
            try{
                Set<String> targets=remoteBayTargets(approvedCodes);
                db.runInTransaction(()->{
                    List<WarehouseLocationEntity> bins=bayBins(db.warehouseDao().locations(farmId),zone,bay);
                    List<String> codes=bayCodes(bins);
                    if(!codes.equals(approvedCodes)||codes.size()>499)throw new IllegalStateException("Bay changed. Try again.");
                    String block=bayBlock(name,bins,targets);if(block!=null)throw new IllegalStateException(block);
                    for(String code:codes)if(db.warehouseDao().deleteEmptyLocation(code)!=1)
                        throw new IllegalStateException("Location changed: "+code);
                    long now=System.currentTimeMillis();String id=UUID.randomUUID().toString();
                    String audit=SETUP_AUDIT_PREFIX+"Delete bay · "+programmeOf(bins.get(0))+"\nCodes: "+String.join("\nCodes: ",codes)+"\n";
                    db.warehouseDao().addMove(new WarehouseMoveEntity(id,farmId,0,null,codes.get(0),audit,who,"Setup",now,false));
                    db.syncDao().insert(new SyncEntity("warehouse_setup",id,String.valueOf(farmId),SyncEntity.SyncAction.UPDATE));
                });
                com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();
                if(isAdded())requireActivity().runOnUiThread(()->{browse(zone,null);load();toast("Bay "+name+" deleted");});
            }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->toast(e.getMessage()==null?"Could not verify bay. Try again.":e.getMessage()));}
        }).start();
    }
    private void confirmDeleteLocation(WarehouseLocationEntity location){if(location.getCurrentBatchId()!=null){toast("Occupied locations cannot be deleted. Move the batch first.");return;}com.afrinuts.farmos.ui.FarmActionConfirmationDialog.show(requireContext(),"Delete location?","Delete "+location.getCode()+"? This only works while the bin is empty.","Delete",()->deleteLocation(location));}
    private void deleteLocation(WarehouseLocationEntity location){
        if(!AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles()))return;
        android.content.Context app=requireContext().getApplicationContext();String who=session.getUserName();
        new Thread(()->{
            try{
                db.runInTransaction(()->{
                    WarehouseLocationEntity current=db.warehouseDao().location(location.getCode());
                    if(current==null||current.getCurrentBatchId()!=null||db.warehouseDao().deleteEmptyLocation(location.getCode())!=1)
                        throw new IllegalStateException("Only an empty, unchanged location can be deleted.");
                    long now=System.currentTimeMillis();String id=UUID.randomUUID().toString();
                    String reason=SETUP_AUDIT_PREFIX+"Delete location\nCodes: "+location.getCode()+"\n";
                    db.warehouseDao().addMove(new WarehouseMoveEntity(id,farmId,0,location.getCode(),location.getCode(),reason,who,"Setup",now,false));
                    db.syncDao().insert(new SyncEntity("warehouse_setup",id,String.valueOf(farmId),SyncEntity.SyncAction.UPDATE));
                });
                com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();
                if(isAdded())requireActivity().runOnUiThread(()->{selected=null;load();toast("Location deleted");});
            }catch(RuntimeException e){if(isAdded())requireActivity().runOnUiThread(()->toast(e.getMessage()));}
        }).start();
    }
    private void toggleBlocked(WarehouseLocationEntity location){
        if(!AccessMap.canUseFab("WAREHOUSE_SETUP",session.getUserRole(),businessRoles())){
            toast("Only Warehouse managers can block bins");return;
        }
        android.content.Context app=requireContext().getApplicationContext();String who=session.getUserName();
        new Thread(()->{
            try{
                db.runInTransaction(()->{
                    WarehouseLocationEntity current=db.warehouseDao().location(location.getCode());
                    if(current==null||current.getCurrentBatchId()!=null)
                        throw new IllegalStateException("Move the batch out before blocking this location.");
                    String next="blocked".equalsIgnoreCase(current.getStatus())
                            ?("HELD".equals(current.getZone())?"held":"available"):"blocked";
                    long now=System.currentTimeMillis();
                    if(db.warehouseDao().setEmptyStatus(current.getCode(),next,now)!=1)
                        throw new IllegalStateException("Location changed. Refresh and try again.");
                    String id=UUID.randomUUID().toString();
                    String reason=SETUP_AUDIT_PREFIX+"Set status · "+next+"\nCodes: "+current.getCode()+"\n";
                    db.warehouseDao().addMove(new WarehouseMoveEntity(id,farmId,0,current.getCode(),current.getCode(),reason,who,"Setup",now,false));
                    db.syncDao().insert(new SyncEntity("warehouse_setup",id,String.valueOf(farmId),SyncEntity.SyncAction.UPDATE));
                });
                com.afrinuts.farmos.data.sync.SyncManager.getInstance(app).triggerAutoSync();
                if(isAdded())requireActivity().runOnUiThread(this::load);
            }catch(RuntimeException e){if(isAdded())requireActivity().runOnUiThread(()->toast(e.getMessage()));}
        }).start();
    }
    private void uploadMove(WarehouseMoveEntity x){syncWarehouseMove(x.getFarmId(),x);}

    private void task(LinearLayout host,String label,Runnable action){TextView t=text("›  "+label,13,0xFF1C1B1A,true);host.addView(t,margin(-1,-2,0,8,0,0));t.setOnClickListener(v->action.run());}
    private void value(LinearLayout host,String label,String v){LinearLayout row=new LinearLayout(requireContext());row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(10),0,dp(10));row.addView(text(label,13,0xFF625D55,false),new LinearLayout.LayoutParams(0,-2,1));TextView value=text(v==null?"—":v,14,0xFF1C1B1A,true);value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);row.addView(value,new LinearLayout.LayoutParams(0,-2,1));host.addView(row,new LinearLayout.LayoutParams(-1,-2));View divider=new View(requireContext());divider.setBackgroundColor(0xFFECE2CF);host.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}
    private void line(LinearLayout host,String left,String right,int size){LinearLayout r=new LinearLayout(requireContext());r.setGravity(Gravity.CENTER_VERTICAL);r.addView(text(left,size,0xFF1C1B1A,true),new LinearLayout.LayoutParams(0,-2,1));r.addView(text(right,12,0xFF625D55,true));host.addView(r,margin(-1,-2,0,0,0,14));}
    private LinearLayout card(LinearLayout parent,int color,int radius,Runnable noOp){LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.setBackground(bg(color,radius,0x00FFFFFF));parent.addView(c,margin(-1,-2,0,0,0,16));return c;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));return t;}
    private Button button(String s,boolean green){Button b=new Button(requireContext());b.setText(s);b.setAllCaps(false);b.setTextColor(green?0xFFFFFFFF:0xFF1C1B1A);b.setBackground(bg(green?0xFF0E6B3C:0xFFF3EAD8,999,0x00FFFFFF));return b;}
    private Button dispatchActionButton(String label,boolean green){
        Button b=button(label,green);
        b.setSingleLine(true);b.setMaxLines(1);b.setEllipsize(null);
        b.setPadding(dp(4),0,dp(4),0);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setTextSize(13);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(b,10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        return b;
    }
    private TextView saleStateView(QualityBatchEntity batch){
        TextView view=text(saleStateText(batch),14,0xFFB3402A,true);
        if(saleLookupError!=null)view.setOnClickListener(v->{saleOffersRequested=false;loadSaleOffers();});
        return view;
    }
    private EditText input(String hint,boolean number){EditText e=new EditText(requireContext());e.setSingleLine(true);e.setHint(hint);e.setTextSize(14);if(number)e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);return e;}
    private GradientDrawable bg(int color,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    private LinearLayout.LayoutParams margin(int w,int h,int l,int t,int r,int b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));p.setMargins(dp(l),dp(t),dp(r),dp(b));return p;}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}private String fmt(double v){return String.format(Locale.US,"%,.0f",v);}private String labelZone(String z){for(int i=0;i<ZONES.length;i++)if(ZONES[i].equals(z))return ZONE_LABELS[i];return z;}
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
    private boolean saleLookupComplete;
    private int saleLookupGeneration;
    private boolean dispatchRecheckPending;
    private String batchKey(String value){return DispatchOfferLookup.key(value);}
    private void applyDispatchOffers(List<com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch> offers){
        approvedAssignments.clear();saleOffersByBatch.clear();
        if(offers!=null)for(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer:offers){
            if(isBlank(offer.batchId)||isBlank(offer.buyerId))continue;
            saleOffersByBatch.put(batchKey(offer.batchId),offer);
            approvedAssignments.computeIfAbsent(offer.buyerId,k->new HashSet<>()).add(offer.batchId);
        }
    }
    private void loadSaleOffers(){
        if(saleOffersRequested)return;
        saleOffersRequested=true;saleLookupComplete=false;saleLookupError=null;
        approvedAssignments.clear();saleOffersByBatch.clear();
        final int generation=++saleLookupGeneration;
        if(isAdded())render();
        portalApiClient.listWarehouseDispatches(farmId,new com.afrinuts.farmos.data.remote.PortalApiClient.SaleOffersCallback(){
            @Override public void onSuccess(List<com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch> offers){
                if(!isAdded()||generation!=saleLookupGeneration)return;
                applyDispatchOffers(offers);saleLookupComplete=true;saleLookupError=null;render();
            }
            @Override public void onError(String message){
                if(!isAdded()||generation!=saleLookupGeneration)return;
                saleLookupComplete=true;saleLookupError=message==null?"Check portal access":message;render();
            }
        });
    }
    private String saleStateText(QualityBatchEntity batch){
        return DispatchOfferLookup.state(saleLookupComplete,saleLookupError,approvedOfferFor(batch)!=null);
    }
    private boolean isApprovedOffer(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer){
        if(offer==null||!"ACCEPTED".equalsIgnoreCase(offer.status)||isBlank(offer.buyerId)
                ||isBlank(offer.saleId)||isBlank(offer.batchId))return false;
        Set<String> assigned=approvedAssignments.get(offer.buyerId);
        if(assigned==null)return false;
        for(String id:assigned)if(batchKey(id).equals(batchKey(offer.batchId)))return true;
        return false;
    }
    private com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch saleOfferFor(QualityBatchEntity batch){
        return batch==null?null:DispatchOfferLookup.resolve(saleOffersByBatch,batch.getBatchNumber(),WarehouseProgramme.of(batch));
    }
    private com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch approvedOfferFor(QualityBatchEntity batch){
        com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer=saleOfferFor(batch);
        return isApprovedOffer(offer)?offer:null;
    }
    private String businessRoles(){if(overviewBusinessRoles!=null)return overviewBusinessRoles;return requireActivity() instanceof PlantHubActivity?((PlantHubActivity)requireActivity()).getBusinessRoles():"";}
    private boolean canViewWarehouseFinance(){String capacity=AccessMap.financeCapacity(session.getUserRole(),businessRoles());return "CEO".equals(capacity)||"CFO".equals(capacity);}
    private boolean canViewWarehouseOfferDetails(com.afrinuts.farmos.data.remote.PortalApiClient.SaleOfferBatch offer){
        if(canViewWarehouseFinance())return true;
        return "COMMERCIAL_DIRECTOR".equals(AccessMap.financeCapacity(session.getUserRole(),businessRoles()))
                &&offer!=null&&!isBlank(offer.buyerName)&&!isBlank(offer.offerReference);
    }
    private void toast(String s){if(!isAdded())return;if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper()){requireActivity().runOnUiThread(()->toast(s));return;}Toast.makeText(requireContext(),s,Toast.LENGTH_SHORT).show();}
}
