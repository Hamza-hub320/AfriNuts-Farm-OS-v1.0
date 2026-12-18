package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName="machine_downtimes", indices={@Index("farmId"),@Index("machineId")})
public class MachineDowntimeEntity {
    @PrimaryKey @NonNull public String id="";
    public long farmId;
    public String machineId="";
    public String machineName="";
    public String sourceStageRecordId="";
    public int stage;
    public String cause="";
    public int minutes;
    public long date;
    public String shift="";
    public String note="";
    public String createdBy="";
    public String createdById="";
    public long createdAt;
    public String editedBy="";
    public String editedById="";
    public String editReason="";
    public long updatedAt;
    @androidx.room.ColumnInfo(defaultValue="0") public long deletedAt;
    public int revision;
    public String historyJson="[]";
}
