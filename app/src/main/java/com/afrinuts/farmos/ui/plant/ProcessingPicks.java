package com.afrinuts.farmos.ui.plant;

import android.app.Activity;
import android.widget.*;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import java.util.*;

/** Creates durable work orders. Only the warehouse confirmation moves stock. */
final class ProcessingPicks {
    private static String programme(QualityBatchEntity b){
        return WarehouseProgramme.of(b);
    }
    private static void enqueue(AppDatabase db,long farm,String type,String id){
        db.syncDao().insert(new SyncEntity(type,id,String.valueOf(farm),SyncEntity.SyncAction.UPDATE));
    }
    private static void save(AppDatabase db,WarehouseProcessingPickEntity p){
        db.processingPickDao().put(p);
        enqueue(db,p.farmId,"warehouse_processing_picks",p.id);
    }
    private static void kick(Activity a){SyncManager.getInstance(a.getApplicationContext()).triggerAutoSync();}
    private static void message(Activity a,String s){a.runOnUiThread(()->Toast.makeText(a,s,Toast.LENGTH_LONG).show());}
    private static List<WarehousePartEntity> sources(AppDatabase db,QualityBatchEntity b){
        List<WarehousePartEntity> parts=db.warehouseDao().batchParts(b.getFarmId(),b.getId());
        if(!parts.isEmpty()){
            for(WarehousePartEntity p:parts)if(!p.confirmed)throw new IllegalStateException("Confirm all putaway parts first.");
            return parts;
        }
        if(b.getLocationCode()==null)throw new IllegalStateException("Put the lot away first.");
        return Collections.singletonList(new WarehousePartEntity("processing-source-"+b.getId(),b.getFarmId(),b.getId(),
            b.getLocationCode(),1,1,0,b.getWeightKg(),true,0,null,null,null,null,0,null,null));
    }
    private static List<WarehouseLocationEntity> plan(AppDatabase db,QualityBatchEntity b,List<WarehousePartEntity> parts){
        List<WarehouseLocationEntity> bins=db.warehouseDao().locations(b.getFarmId());
        Map<String,WarehouseLocationEntity> map=new HashMap<>();for(WarehouseLocationEntity l:bins)map.put(l.getCode(),l);
        for(WarehousePartEntity p:parts){
            WarehouseLocationEntity l=map.get(p.code);
            if(l==null||!"RCN".equals(l.getZone())||!Objects.equals(l.getCurrentBatchId(),b.getId())
                ||"blocked".equalsIgnoreCase(l.getStatus()))throw new IllegalStateException("RCN source changed. Refresh Warehouse.");
        }
        Set<String> reserved=new HashSet<>(db.processingPickDao().reserved(b.getFarmId()));
        for(WarehousePartEntity p:db.warehouseDao().parts(b.getFarmId()))reserved.add(p.code);
        List<WarehouseLocationEntity> targets=WarehousePartMoves.destinations(parts,bins,"STAGING",programme(b),reserved);
        if(!targets.isEmpty()){
            // Held and Ready bays must remain separate within the same zone.
            for(WarehouseLocationEntity t:targets)for(WarehouseLocationEntity l:bins)
                if("STAGING".equals(l.getZone())&&Objects.equals(t.getBay(),l.getBay())&&l.getCurrentBatchId()!=null){
                    QualityBatchEntity other=db.qualityBatchDao().getBatchById(l.getCurrentBatchId());
                    if(other!=null&&"FAIL".equalsIgnoreCase(other.getKernelQcVerdict()))return Collections.emptyList();
                }
        }
        return targets;
    }
    static void request(Activity host,QualityBatchEntity batch,String reason,String shift,String oldest){
        SessionManager session=new SessionManager(host);
        UserEntity.UserRole role=session.getUserRole();
        AppDatabase db=AppDatabase.getInstance(host.getApplicationContext());
        new Thread(()->{
            try{
                UserEntity user=db.userDao().getUserByUid(session.getUserUid());
                if(user==null || !com.afrinuts.farmos.utils.AccessMap.canSendToProcessing(role,user.getBusinessRoles()))
                    throw new IllegalStateException("This role cannot send lots to processing.");
                QualityBatchEntity fresh=db.qualityBatchDao().getBatchById(batch.getId());
                if(fresh==null||DisposalExits.isDisposed(db,batch.getId())||!fresh.isInspected()||WarehouseFragment.isRejectRcn(fresh))
                    throw new IllegalStateException("An eligible inspected RCN lot is required.");
                if(!db.processingPickDao().pending(fresh.getFarmId(),fresh.getId()).isEmpty())
                    throw new IllegalStateException("Processing picks already exist for this lot.");
                List<WarehousePartEntity> parts=sources(db,fresh);
                List<WarehouseLocationEntity> targets=plan(db,fresh,parts);
                host.runOnUiThread(()->{
                    if(host.isFinishing())return;
                    LinearLayout form=new LinearLayout(host);form.setOrientation(1);
                    TextView info=new TextView(host);info.setTextSize(16);
                    StringBuilder text=new StringBuilder(fresh.getBatchNumber()).append("\n");
                    for(int i=0;i<parts.size();i++)text.append(i+1).append(" of ").append(parts.size()).append(" · ")
                        .append(parts.get(i).code).append(" → ").append(targets.isEmpty()?"Needs "+programme(fresh)+" Processing staging":targets.get(i).getCode()).append("\n");
                    TextView lineLabel=new TextView(host);lineLabel.setText("Processing line");
                    form.addView(lineLabel);
                    android.widget.Spinner lineSelector=new android.widget.Spinner(host);
                    lineSelector.setAdapter(new android.widget.ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,java.util.Collections.singletonList("Line 1")));
                    form.addView(lineSelector);
                    text.append("Stock stays in RCN until each pallet is picked.");
                    info.setText(text);form.addView(info);
                    WarehouseSheet.show(host,"Send to Processing",session.getUserName()+" · "+shift,form,"Cancel","Create pick tasks",d->{
                        final int selectedLine=lineSelector.getSelectedItemPosition()+1;
                        new Thread(()->{
                            try{
                                db.runInTransaction(()->{
                                    QualityBatchEntity b=db.qualityBatchDao().getBatchById(batch.getId());
                                    if(b==null||DisposalExits.isDisposed(db,batch.getId())||!db.processingPickDao().pending(b.getFarmId(),b.getId()).isEmpty())
                                        throw new IllegalStateException("A processing request already exists.");
                                    for(StageRecordEntity s:db.stageRecordDao().getByBatchId(String.valueOf(b.getId())))
                                        if(s.getStage()>=1)throw new IllegalStateException("Processing has already started.");
                                    List<WarehousePartEntity> current=sources(db,b);
                                    List<WarehouseLocationEntity> dest=plan(db,b,current);
                                    if(!dest.isEmpty()&&!targets.isEmpty()){
                                        for(int i=0;i<dest.size();i++)if(!dest.get(i).getCode().equals(targets.get(i).getCode()))
                                            throw new IllegalStateException("Staging changed. Send again to review.");
                                    }else if(dest.isEmpty()!=targets.isEmpty())throw new IllegalStateException("Staging changed. Send again to review.");
                                    String request=UUID.randomUUID().toString();long now=System.currentTimeMillis();
                                    for(int i=0;i<current.size();i++){
                                        WarehousePartEntity part=current.get(i);WarehouseProcessingPickEntity p=new WarehouseProcessingPickEntity();
                                        p.id=request+"-"+(i+1);p.requestId=request;p.farmId=b.getFarmId();p.batchId=b.getId();
                                        p.partIndex=i+1;p.totalParts=current.size();p.bags=part.bags;p.kg=part.kg;p.sourceBin=part.code;
                                        p.stagingBin=dest.isEmpty()?null:dest.get(i).getCode();p.status=dest.isEmpty()?"BLOCKED":"PENDING";
                                        p.reason=reason;p.oldestBatch=oldest;p.requestedBy=session.getUserName();p.requestedById=session.getUserUid();
                                        p.plantLine=selectedLine;p.shift=shift;p.createdAt=now;p.updatedAt=now;save(db,p);
                                    }
                                });
                                kick(host);message(host,"Processing pick tasks created");
                            }catch(Exception e){message(host,e.getMessage()==null?"Could not create pick tasks":e.getMessage());}
                        }).start();return true;
                    });
                });
            }catch(Exception e){message(host,e.getMessage()==null?"Could not prepare pick tasks":e.getMessage());}
        }).start();
    }
    static void replan(Activity host,String request,Runnable refresh){
        AppDatabase db=AppDatabase.getInstance(host.getApplicationContext());
        new Thread(()->{
            try{
                db.runInTransaction(()->{
                    List<WarehouseProcessingPickEntity> rows=db.processingPickDao().request(request);
                    if(rows.isEmpty())throw new IllegalStateException("Request not found.");
                    WarehouseProcessingPickEntity first=rows.get(0);
                    for(WarehouseProcessingPickEntity p:rows)if(!"BLOCKED".equals(p.status))throw new IllegalStateException("Request changed.");
                    QualityBatchEntity b=db.qualityBatchDao().getBatchById(first.batchId);
                    List<WarehousePartEntity> parts=sources(db,b);
                    List<WarehouseLocationEntity> dest=plan(db,b,parts);
                    if(dest.isEmpty())throw new IllegalStateException("Set up eligible "+programme(b)+" Processing staging bins.");
                    if(parts.size()!=rows.size())throw new IllegalStateException("Source parts changed.");
                    long now=System.currentTimeMillis();
                    for(int i=0;i<rows.size();i++){
                        WarehouseProcessingPickEntity p=rows.get(i);
                        if(!p.sourceBin.equals(parts.get(i).code))throw new IllegalStateException("Source parts changed.");
                        p.stagingBin=dest.get(i).getCode();p.status="PENDING";p.updatedAt=now;save(db,p);
                    }
                });kick(host);message(host,"Staging bins assigned");
            }catch(Exception e){message(host,e.getMessage());}
            host.runOnUiThread(refresh);
        }).start();
    }
    static void confirm(Activity host,String id,Runnable refresh){
        SessionManager session=new SessionManager(host);
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),session.getBusinessRoles()))return;
        AppDatabase db=AppDatabase.getInstance(host.getApplicationContext());
        new Thread(()->{
            try{
                WarehouseProcessingPickEntity p=db.processingPickDao().get(id);
                if(p==null||!"PENDING".equals(p.status))throw new IllegalStateException("Pick task changed.");
                for(WarehouseProcessingPickEntity earlier:db.processingPickDao().request(p.requestId))
                    if(earlier.partIndex<p.partIndex&&!"CONFIRMED".equals(earlier.status))
                        throw new IllegalStateException("Confirm earlier parts first.");
                host.runOnUiThread(()->{
                    LinearLayout form=new LinearLayout(host);form.setOrientation(1);
                    TextView info=new TextView(host);info.setTextSize(16);
                    info.setText("Part "+p.partIndex+" of "+p.totalParts+"\n"+p.sourceBin+" → "+p.stagingBin+"\n"+p.kg+" kg"+(p.bags>0?" · "+p.bags+" bags":""));form.addView(info);
                    WarehouseSheet.show(host,"Directed picking",session.getUserName()+" · "+p.shift,form,"Cancel","Confirm pick",d->{
                        WarehouseSupervisorOverride.authorize(host,session,"Directed processing pick",reason->{
                            new Thread(()->{
                                try{commit(db,p.id,session,reason);kick(host);message(host,"Pick confirmed");}
                                catch(Exception e){message(host,e.getMessage()==null?"Pick could not be confirmed":e.getMessage());}
                                host.runOnUiThread(refresh);
                            }).start();
                        });return true;
                    });
                });
            }catch(Exception e){message(host,e.getMessage());host.runOnUiThread(refresh);}
        }).start();
    }
    private static void commit(AppDatabase db,String id,SessionManager session,String override){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),session.getBusinessRoles()) || !WarehouseSupervisorOverride.valid(session,override))
            throw new IllegalStateException("Warehouse confirmation or Supervisor reason required.");
        db.runInTransaction(()->{
            WarehouseProcessingPickEntity p=db.processingPickDao().get(id);
            if(p==null||!"PENDING".equals(p.status))throw new IllegalStateException("Pick task changed.");
            QualityBatchEntity b=db.qualityBatchDao().getBatchById(p.batchId);
            WarehouseLocationEntity from=db.warehouseDao().location(p.sourceBin),to=db.warehouseDao().location(p.stagingBin);
            if(b==null||DisposalExits.isDisposed(db,p.batchId)||from==null||to==null||!"RCN".equals(from.getZone())||!"STAGING".equals(to.getZone())
                ||!Objects.equals(from.getCurrentBatchId(),p.batchId)||to.getCurrentBatchId()!=null
                ||"blocked".equalsIgnoreCase(to.getStatus())||to.getCapacityKg()+0.000001<p.kg
                ||!WarehouseProgramme.fits(to,programme(b),db.warehouseDao().locations(p.farmId)))
                throw new IllegalStateException("Source or staging bin changed. Refresh before picking.");
            List<WarehouseProcessingPickEntity> ordered=db.processingPickDao().request(p.requestId);
            for(WarehouseProcessingPickEntity earlier:ordered)if(earlier.partIndex<p.partIndex&&!"CONFIRMED".equals(earlier.status))
                throw new IllegalStateException("Confirm earlier parts first.");
            long now=System.currentTimeMillis();
            if(db.warehouseDao().releaseBatch(p.sourceBin,p.batchId,now)!=1||db.warehouseDao().claimPart(p.stagingBin,p.batchId,now)!=1)
                throw new IllegalStateException("Bin changed.");
            List<WarehousePartEntity> parts=db.warehouseDao().batchParts(p.farmId,p.batchId);
            WarehousePartEntity part=null;for(WarehousePartEntity x:parts)if(x.code.equals(p.sourceBin))part=x;
            if(part==null){
                if(p.totalParts!=1||!parts.isEmpty())throw new IllegalStateException("Source part changed.");
                part=new WarehousePartEntity("processing-source-"+p.batchId,p.farmId,p.batchId,p.sourceBin,1,1,p.bags,p.kg,true,now,session.getUserName(),p.shift,p.sourceBin,null,0,null,null);
            }
            part.code=p.stagingBin;part.proposal=p.stagingBin;part.printedAt=0;part.labelSnapshot=null;
            db.warehouseDao().putPart(part);enqueue(db,p.farmId,"warehouse_parts",part.id);
            p.status="CONFIRMED";p.confirmedAt=now;p.confirmedBy=session.getUserName();p.confirmedById=session.getUserUid();
            p.confirmedShift=WarehouseFragment.currentShift(db,b);p.updatedAt=Math.max(now,p.updatedAt+1);save(db,p);
            WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),p.farmId,p.batchId,p.sourceBin,p.stagingBin,
                WarehouseSupervisorOverride.required(session)?(p.reason==null?"FIFO directed pick — processing":p.reason)
                    +" · "+override.substring(override.indexOf("Supervisor override: ")):
                    (p.reason==null?"FIFO directed pick — processing":p.reason),session.getUserName(),p.confirmedShift,now,false);
            db.warehouseDao().addMove(move);enqueue(db,p.farmId,"location_moves",move.getId());
            enqueue(db,p.farmId,"warehouse_locations",p.sourceBin);enqueue(db,p.farmId,"warehouse_locations",p.stagingBin);
            List<WarehouseProcessingPickEntity> rows=db.processingPickDao().request(p.requestId);
            boolean complete=rows.size()==p.totalParts;for(WarehouseProcessingPickEntity x:rows)if(!"CONFIRMED".equals(x.status))complete=false;
            b.setLocationCode(rows.get(0).status.equals("CONFIRMED")?rows.get(0).stagingBin:rows.get(0).sourceBin);
            b.setUpdatedAt(now);b.setSynced(false);db.qualityBatchDao().update(b);
            enqueue(db,p.farmId,"warehouse_batch_location",String.valueOf(b.getId()));
            if(complete){
                for(StageRecordEntity old:db.stageRecordDao().getByBatchId(String.valueOf(p.batchId)))
                    if(old.getStage()==1)return;
                StageRecordEntity stage=new StageRecordEntity();stage.setId("STAGE-"+p.requestId+"-1");
                stage.setBatchId(String.valueOf(p.batchId));stage.setProcessingPickId(p.id);stage.setStage(1);stage.setInputWeightKg(b.getWeightKg());
                stage.setOutputWeightKg(b.getWeightKg());stage.setLossKg(0);stage.setOperatorId(p.requestedById);
                stage.setOperatorName(p.requestedBy);stage.setShift(p.shift);stage.setMachine("Intake / storage");
                com.google.gson.JsonObject lineData=new com.google.gson.JsonObject();
                lineData.addProperty("plantLine",p.plantLine>0?p.plantLine:1);stage.setStageDataJson(lineData.toString());
                stage.setDate(now);stage.setCreatedAt(now);stage.setUpdatedAt(now);
                stage.setLotAgeDays((int)Math.max(0,(now-b.getProcessingDate())/86400000L));
                if(p.reason!=null&&p.reason.startsWith("FIFO override:")){
                    com.google.gson.JsonObject audit=new com.google.gson.JsonObject();audit.addProperty("reason",p.reason);
                    audit.addProperty("pickedBatchId",b.getBatchNumber());audit.addProperty("oldestBatchId",p.oldestBatch);audit.addProperty("who",p.requestedBy);
                    audit.addProperty("whoId",p.requestedById);audit.addProperty("when",now);stage.setFifoOverrideJson(audit.toString());
                }
                db.stageRecordDao().insert(stage);enqueue(db,p.farmId,"processing_stage_records",stage.getId());
            }
        });
    }
    private ProcessingPicks(){}
}
