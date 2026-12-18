package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName="plant_machines", indices={@Index("farmId")})
public class PlantMachineEntity {
    @PrimaryKey @NonNull public String id="";
    public long farmId;
    public int stage;
    public String name="";
    public String type="";
    public long installedDate;
    // Zero means no capacity has been recorded.
    public double capacityKgPerHour;
    public String status="UNKNOWN";
    public int scheduledMinutes;
    public long lastMaintenance;
    public long nextMaintenance;
    public double measuredKgPerHour;
    public long measurementDate;
    public long updatedAt;
    public String createdBy="";
}
