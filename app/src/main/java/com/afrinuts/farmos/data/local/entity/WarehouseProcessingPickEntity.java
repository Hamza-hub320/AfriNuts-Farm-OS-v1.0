package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** One physical RCN-to-staging move in a processing request. */
@Entity(tableName="warehouse_processing_picks", indices={@Index("farmId"), @Index("requestId"), @Index(value={"farmId","batchId"})})
public class WarehouseProcessingPickEntity {
    @PrimaryKey @NonNull public String id = "";
    @NonNull public String requestId = "";
    public long farmId, batchId;
    public int partIndex, totalParts, bags;
    @androidx.room.ColumnInfo(defaultValue="1") public int plantLine = 1;
    public double kg;
    public String sourceBin, stagingBin, status, reason, oldestBatch, requestedBy, requestedById, shift;
    public String confirmedBy, confirmedById, confirmedShift;
    public long createdAt, updatedAt, confirmedAt;
}
