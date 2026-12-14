package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "warehouse_locations", indices = {@Index(value={"farmId","zone","bay","rack","level"})})
public class WarehouseLocationEntity {
    @PrimaryKey @NonNull private String code;
    private long farmId; private String zone; private String bay; private String rack; private int level;
    private double capacityKg; private String programmeRestriction; private String status; private Long currentBatchId;
    private long updatedAt; private boolean isSynced;
    public WarehouseLocationEntity(@NonNull String code,long farmId,String zone,String bay,String rack,int level,double capacityKg,String programmeRestriction,String status,Long currentBatchId,long updatedAt,boolean isSynced){this.code=code;this.farmId=farmId;this.zone=zone;this.bay=bay;this.rack=rack;this.level=level;this.capacityKg=capacityKg;this.programmeRestriction=programmeRestriction;this.status=status;this.currentBatchId=currentBatchId;this.updatedAt=updatedAt;this.isSynced=isSynced;}
    @NonNull public String getCode(){return code;} public long getFarmId(){return farmId;} public String getZone(){return zone;} public String getBay(){return bay;} public String getRack(){return rack;} public int getLevel(){return level;} public double getCapacityKg(){return capacityKg;} public String getProgrammeRestriction(){return programmeRestriction;} public String getStatus(){return status;} public Long getCurrentBatchId(){return currentBatchId;} public long getUpdatedAt(){return updatedAt;} public boolean isSynced(){return isSynced;}
    public void setCode(@NonNull String v){code=v;} public void setFarmId(long v){farmId=v;} public void setZone(String v){zone=v;} public void setBay(String v){bay=v;} public void setRack(String v){rack=v;} public void setLevel(int v){level=v;} public void setCapacityKg(double v){capacityKg=v;} public void setProgrammeRestriction(String v){programmeRestriction=v;} public void setStatus(String v){status=v;} public void setCurrentBatchId(Long v){currentBatchId=v;} public void setUpdatedAt(long v){updatedAt=v;} public void setSynced(boolean v){isSynced=v;}
}
