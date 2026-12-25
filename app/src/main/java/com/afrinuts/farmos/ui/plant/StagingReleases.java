package com.afrinuts.farmos.ui.plant;

import android.content.Context;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;

import java.util.*;

/** Releases one physical pallet and retains its history in the movement record. */
public final class StagingReleases {
    private static void queue(AppDatabase db,long farm,String type,String id,SyncEntity.SyncAction action){
        db.syncDao().insert(new SyncEntity(type,id,String.valueOf(farm),action));
    }
    public static List<String> occupied(AppDatabase db,long farm,long batch){
        List<String> result=new ArrayList<>();
        for(WarehouseLocationEntity l:db.warehouseDao().locations(farm))
            if("STAGING".equals(l.getZone())&&Objects.equals(l.getCurrentBatchId(),batch))result.add(l.getCode());
        Collections.sort(result);return result;
    }
    static void release(Context context,long farm,long batch,String code,SessionManager session){
        if(!AccessMap.canUseFab("WAREHOUSE_CONFIRM",session.getUserRole(),session.getBusinessRoles()))throw new IllegalStateException("Warehouse confirmation required.");
        AppDatabase db=AppDatabase.getInstance(context);
        QualityBatchEntity[] saved=new QualityBatchEntity[1];
        WarehouseMoveEntity[] audit=new WarehouseMoveEntity[1];
        String[] deleted=new String[1];
        db.runInTransaction(()->{
            if(session.getUserRole()==UserEntity.UserRole.OPERATOR){
                UserEntity user=db.userDao().getUserByUid(session.getUserUid());
                if(!com.afrinuts.farmos.utils.PlantAssignment.allows(user, 2))
                    throw new IllegalStateException("Your assignment must include Stage 2 to release this pallet.");
            }
            QualityBatchEntity b=db.qualityBatchDao().getBatchById(batch);
            WarehouseLocationEntity bin=db.warehouseDao().location(code);
            if(b==null||b.getFarmId()!=farm||bin==null||bin.getFarmId()!=farm||!"STAGING".equals(bin.getZone())
                    ||!Objects.equals(bin.getCurrentBatchId(),batch))
                throw new IllegalStateException("Bin changed. Refresh and try again.");
            List<StageRecordEntity> stages=db.stageRecordDao().getByBatchId(String.valueOf(batch));
            int latest=0;for(StageRecordEntity stage:stages)latest=Math.max(latest,stage.getStage());
            if(latest!=1)throw new IllegalStateException("Stage 1 must be complete and Stage 2 must be ready to receive.");
            List<WarehousePartEntity> parts=db.warehouseDao().batchParts(farm,batch);
            WarehousePartEntity part=null;
            for(WarehousePartEntity p:parts)if(code.equals(p.code)&&p.confirmed)part=p;
            if(part==null&&!parts.isEmpty())throw new IllegalStateException("Staging part changed.");
            int index=part==null?1:part.partIndex,total=part==null?1:part.totalParts;
            int bags=part==null?0:part.bags;double kg=part==null?b.getWeightKg():part.kg;
            long now=System.currentTimeMillis();
            if(db.warehouseDao().releaseBatch(code,batch,now)!=1)throw new IllegalStateException("Bin changed. Refresh and try again.");
            if(part!=null){db.warehouseDao().deletePart(part.id);deleted[0]=part.id;}
            String reason="Released to calibration · "+index+" of "+total+" · "+(part==null?"":bags+" bags · ")
                    +String.format(Locale.US,kg==Math.rint(kg)?"%,.0f":"%,.2f",kg)+" kg";
            WarehouseMoveEntity move=new WarehouseMoveEntity(UUID.randomUUID().toString(),farm,batch,code,null,
                    reason,session.getUserName(),WarehouseFragment.currentShift(db,b),now,false);
            db.warehouseDao().addMove(move);audit[0]=move;
            String location=null;
            for(WarehousePartEntity p:db.warehouseDao().batchParts(farm,batch)){
                WarehouseLocationEntity l=db.warehouseDao().location(p.code);
                if(p.confirmed&&l!=null&&"STAGING".equals(l.getZone())&&Objects.equals(l.getCurrentBatchId(),batch)){
                    location=p.code;break;
                }
            }
            b.setLocationCode(location);b.setUpdatedAt(now);b.setSynced(false);
            db.qualityBatchDao().update(b);saved[0]=b;
            if(deleted[0]!=null)queue(db,farm,"warehouse_parts",deleted[0],SyncEntity.SyncAction.DELETE);
            queue(db,farm,"warehouse_locations",code,SyncEntity.SyncAction.UPDATE);
            queue(db,farm,"location_moves",move.getId(),SyncEntity.SyncAction.UPDATE);
            queue(db,farm,"warehouse_batch_location",String.valueOf(batch),SyncEntity.SyncAction.UPDATE);
        });
        SyncManager.getInstance(context).triggerAutoSync();
    }
    private StagingReleases(){}
}
