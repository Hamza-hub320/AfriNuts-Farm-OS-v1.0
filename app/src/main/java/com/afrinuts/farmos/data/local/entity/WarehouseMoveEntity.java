package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import androidx.room.Ignore;

@Entity(tableName = "location_moves", indices = {@Index(value={"farmId","movedAt"})})
public class WarehouseMoveEntity {
    @PrimaryKey @NonNull private String id; private long farmId; private long batchId; private String fromCode; private String toCode; private String reason; private String movedBy; private String shift; private long movedAt; private boolean isSynced;
    @Ignore public WarehouseMoveEntity(@NonNull String id,long farmId,long batchId,String fromCode,String toCode,String reason,String movedBy,long movedAt,boolean isSynced){this(id,farmId,batchId,fromCode,toCode,reason,movedBy,"Shift A",movedAt,isSynced);}
    public WarehouseMoveEntity(@NonNull String id,long farmId,long batchId,String fromCode,String toCode,String reason,String movedBy,String shift,long movedAt,boolean isSynced){this.id=id;this.farmId=farmId;this.batchId=batchId;this.fromCode=fromCode;this.toCode=toCode;this.reason=reason;this.movedBy=movedBy;this.shift=shift;this.movedAt=movedAt;this.isSynced=isSynced;}
    @NonNull public String getId(){return id;} public long getFarmId(){return farmId;} public long getBatchId(){return batchId;} public String getFromCode(){return fromCode;} public String getToCode(){return toCode;} public String getReason(){return reason;} public String getMovedBy(){return movedBy;} public String getShift(){return shift;} public long getMovedAt(){return movedAt;} public boolean isSynced(){return isSynced;}
    public void setId(@NonNull String v){id=v;} public void setFarmId(long v){farmId=v;} public void setBatchId(long v){batchId=v;} public void setFromCode(String v){fromCode=v;} public void setToCode(String v){toCode=v;} public void setReason(String v){reason=v;} public void setMovedBy(String v){movedBy=v;} public void setShift(String v){shift=v;} public void setMovedAt(long v){movedAt=v;} public void setSynced(boolean v){isSynced=v;}
}
