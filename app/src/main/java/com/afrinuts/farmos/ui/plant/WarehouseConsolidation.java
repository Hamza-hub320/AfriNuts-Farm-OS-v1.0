package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.*;

/** Consolidates physical stock and its package records in the same local transaction. */
final class WarehouseConsolidation {
    static final class Result {
        QualityBatchEntity batch;
        WarehousePartEntity part;
        final List<WarehousePartEntity> removed=new ArrayList<>();
        final List<WarehouseMoveEntity> moves=new ArrayList<>();
        final Set<String> touched=new LinkedHashSet<>();
    }

    static Result collapse(AppDatabase db,long farm,long id,String destination,String who,String shift,
                           String reason,boolean recovery) {
        return collapse(db,farm,id,destination,who,shift,reason,recovery,false,null,
                Collections.emptySet(),0,0);
    }

    static Result confirmStagingConsumption(AppDatabase db,long farm,long id,String destination,String who,String shift,
                                            String reason,String expectedVerdict,Set<String> expectedStagingBins,
                                            double expectedKg,int expectedCartons) {
        return collapse(db,farm,id,destination,who,shift,reason,false,true,expectedVerdict,
                expectedStagingBins,expectedKg,expectedCartons);
    }

    private static Result collapse(AppDatabase db,long farm,long id,String destination,String who,String shift,
                                   String reason,boolean recovery,boolean consumptionConfirmation,
                                   String expectedVerdict,Set<String> expectedStagingBins,
                                   double expectedKg,int expectedCartons) {
        Result result=new Result();
        db.runInTransaction(()->{
            QualityBatchEntity batch=db.qualityBatchDao().getBatchById(id);
            if(batch==null||batch.getFarmId()!=farm||DisposalExits.isDisposed(db,id))throw new IllegalStateException("Batch changed or disposed");
            StageRecordEntity packed=null;
            for(StageRecordEntity stage:db.stageRecordDao().getByBatchId(String.valueOf(id)))
                if(stage.getStage()==9&&(packed==null||stage.getDate()>packed.getDate()))packed=stage;
            if(packed==null)throw new IllegalStateException("Packed record required");
            double kg=packed.getOutputWeightKg();
            int cartons=cartons(packed);
            if(kg<=0||cartons<=0)throw new IllegalStateException("Packed weight and carton count required");
            String verdict=batch.getKernelQcVerdict();
            if(!"PASS".equalsIgnoreCase(verdict)&&!"FAIL".equalsIgnoreCase(verdict))
                throw new IllegalStateException("Awaiting Kernel QC");
            if(consumptionConfirmation&&(!verdict.equalsIgnoreCase(expectedVerdict)
                    ||Math.abs(kg-expectedKg)>0.000001||cartons!=expectedCartons))
                throw new IllegalStateException("Packed output or Kernel QC changed. Refresh and review the staging task.");
            String zone="FAIL".equalsIgnoreCase(verdict)?"HELD":"FINISHED";
            WarehouseLocationEntity dest=db.warehouseDao().location(destination);
            String programme=WarehouseProgramme.of(batch);
            if(dest==null||dest.getFarmId()!=farm||!zone.equals(dest.getZone())||dest.getCapacityKg()+0.000001<kg
                    ||!WarehouseProgramme.fits(dest,programme,db.warehouseDao().locations(farm))
                    ||!WarehouseProgramme.readyHeldCompatible(dest,WarehouseFragment.isRejectRcn(batch),verdict,db.warehouseDao().locations(farm))
                    ||(!recovery&&("blocked".equalsIgnoreCase(dest.getStatus())||dest.getCurrentBatchId()!=null))
                    ||(recovery&&!Objects.equals(dest.getCurrentBatchId(),id)))
                throw new IllegalStateException("Destination changed");

            if(!recovery)for(WarehousePartEntity reserved:db.warehouseDao().parts(farm))
                if(destination.equals(reserved.code)&&reserved.batchId!=id)
                    throw new IllegalStateException("Destination reserved");
            if(!recovery&&db.processingPickDao().reserved(farm).contains(destination))
                throw new IllegalStateException("Destination reserved for processing");
            List<WarehouseLocationEntity> occupied=new ArrayList<>();
            for(WarehouseLocationEntity l:db.warehouseDao().locations(farm))
                if(Objects.equals(l.getCurrentBatchId(),id))occupied.add(l);
            List<WarehousePartEntity> old=db.warehouseDao().batchParts(farm,id);
            // Stage 2 releases staging into WIP. Packed stock may therefore be
            // in the packing area with no occupied source bin.
            if(occupied.isEmpty()&&(recovery||!old.isEmpty()))throw new IllegalStateException("No occupied source bins");
            occupied.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
            if(consumptionConfirmation){
                Set<String> currentStaging=new HashSet<>();
                for(WarehouseLocationEntity l:occupied){
                    if(!"STAGING".equals(l.getZone()))throw new IllegalStateException("Staging occupancy changed. Refresh and review the task.");
                    currentStaging.add(l.getCode());
                }
                if(currentStaging.isEmpty()||!currentStaging.equals(expectedStagingBins))
                    throw new IllegalStateException("Staging bins changed. Refresh and review the task.");
            }
            Set<String> occupiedCodes=new HashSet<>();
            for(WarehouseLocationEntity l:occupied){
                occupiedCodes.add(l.getCode());
                boolean finalBin=l.getCode().equals(destination);
                if(recovery ? (!finalBin&&!"STAGING".equals(l.getZone()))
                        : !("STAGING".equals(l.getZone())
                            ||("HELD".equals(zone)&&"FINISHED".equals(l.getZone()))
                            ||("FINISHED".equals(zone)&&"HELD".equals(l.getZone()))))
                    throw new IllegalStateException("Unexpected source zone");
            }
            if(!recovery){
                if(!old.isEmpty()){
                    Set<String> codes=new HashSet<>();
                    for(WarehousePartEntity p:old)if(!p.confirmed||!codes.add(p.code))throw new IllegalStateException("Parts incomplete");
                    if(!codes.equals(occupiedCodes))throw new IllegalStateException("Parts and occupied bins disagree");
                }else if(consumptionConfirmation){
                    throw new IllegalStateException("Staging parts are missing. Refresh and reconcile the staging bins.");
                }else if(occupied.size()>1)throw new IllegalStateException("Untracked occupied bins");
            }else{
                if(!destination.equals(batch.getLocationCode()))throw new IllegalStateException("Location changed");
                for(WarehousePartEntity p:old)if(!p.confirmed)throw new IllegalStateException("Unconfirmed parts");
                if(occupied.size()==1&&old.size()==1&&destination.equals(old.get(0).code)
                        &&Math.abs(old.get(0).kg-kg)<0.000001&&old.get(0).bags==cartons)
                    throw new IllegalStateException("Already consolidated");
            }
            long now=System.currentTimeMillis();
            result.removed.addAll(old);
            db.warehouseDao().deleteParts(farm,id);
            for(int index=0;index<occupied.size();index++){
                WarehouseLocationEntity l=occupied.get(index);
                result.touched.add(l.getCode());
                if(recovery&&l.getCode().equals(destination))continue;
                if(db.warehouseDao().releaseBatch(l.getCode(),id,now)!=1)throw new IllegalStateException("Source changed");
                if("blocked".equalsIgnoreCase(l.getStatus()))db.warehouseDao().occupy(l.getCode(),null,"blocked",now);
                WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farm,id,
                        l.getCode(),destination,("STAGING".equals(l.getZone())?"Staging released":"Source released")
                        +" on "+("HELD".equals(zone)?"Held":"Finished")+" putaway · source "+(index+1)+" of "+occupied.size()
                        +" · lot total "+String.format(Locale.US,"%,.0f",kg)+" kg / "+cartons+" cartons"
                        +(consumptionConfirmation?" · Supervisor-confirmed consumption by "+who+" · "+reason:
                                reason!=null&&reason.contains("Supervisor override: ")? " · "+reason.substring(reason.indexOf("Supervisor override: ")):""),who,shift,now,false);
                db.warehouseDao().addMove(move);result.moves.add(move);
            }
            if(!recovery&&db.warehouseDao().claimEmpty(destination,id,now)!=1)
                throw new IllegalStateException("Destination changed");
            result.touched.add(destination);
            if(!recovery){
                WarehouseMoveEntity putaway=new WarehouseMoveEntity(UUID.randomUUID().toString(),farm,id,
                        null,destination,reason,who,shift,now,false);
                db.warehouseDao().addMove(putaway);result.moves.add(putaway);
            }
            WarehousePartEntity part=new WarehousePartEntity(UUID.randomUUID().toString(),farm,id,destination,
                    1,1,cartons,kg,true,now,who,shift,destination,reason,0,null,null);
            db.warehouseDao().insertPart(part);
            batch.setLocationCode(destination);batch.setUpdatedAt(now);batch.setSynced(false);
            db.qualityBatchDao().update(batch);
            result.batch=batch;result.part=part;
        });
        return result;
    }

    static int cartons(StageRecordEntity stage) {
        try {
            JsonObject data=JsonParser.parseString(stage.getStageDataJson()).getAsJsonObject();
            double count=data.get("Carton count").getAsDouble();
            return count>0&&count<=Integer.MAX_VALUE&&count==Math.rint(count)?(int)count:0;
        }catch(Exception ignored){return 0;}
    }
    private WarehouseConsolidation(){}
}
