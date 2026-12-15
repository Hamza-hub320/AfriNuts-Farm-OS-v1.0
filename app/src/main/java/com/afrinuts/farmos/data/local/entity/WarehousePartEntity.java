package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** A physical part of a batch. Planned parts reserve bins until confirmed. */
@Entity(tableName="warehouse_parts", indices={@Index(value={"batchId","partIndex"}),@Index(value={"farmId","code"},unique=true)})
public class WarehousePartEntity {
    @PrimaryKey @NonNull public String id;
    public long farmId;
    public long batchId;
    @NonNull public String code;
    public int partIndex;
    public int totalParts;
    public int bags;
    public double kg;
    public boolean confirmed;
    public long confirmedAt;
    public String confirmedBy;
    public String shift;
    public String proposal;
    public String reason;
    public long printedAt;
    public String printedShift;
    public String labelSnapshot;
    public WarehousePartEntity(@NonNull String id,long farmId,long batchId,@NonNull String code,int partIndex,int totalParts,
                              int bags,double kg,boolean confirmed,long confirmedAt,String confirmedBy,String shift,
                              String proposal,String reason,long printedAt,String printedShift,String labelSnapshot){
        this.id=id;this.farmId=farmId;this.batchId=batchId;this.code=code;this.partIndex=partIndex;
        this.totalParts=totalParts;this.bags=bags;this.kg=kg;this.confirmed=confirmed;
        this.confirmedAt=confirmedAt;this.confirmedBy=confirmedBy;this.shift=shift;this.proposal=proposal;
        this.reason=reason;this.printedAt=printedAt;this.printedShift=printedShift;this.labelSnapshot=labelSnapshot;
    }
}
