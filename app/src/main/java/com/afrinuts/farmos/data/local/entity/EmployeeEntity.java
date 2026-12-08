package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "employees",
        foreignKeys = @ForeignKey(entity = FarmEntity.class, parentColumns = "id", childColumns = "farmId", onDelete = ForeignKey.CASCADE),
        indices = {@Index(value = {"farmId"})})
public class EmployeeEntity implements java.io.Serializable {
    @NonNull @PrimaryKey private String employeeId = "";
    @NonNull private String name = "";
    private String role;
    @NonNull @ColumnInfo(defaultValue = "'FIELD'") private String workArea = "FIELD";
    @ColumnInfo(defaultValue = "0") private boolean isSeniorTeam;
    private String site;
    private String fixedDays;
    private long startDate;
    @NonNull private String status = "ACTIVE";
    private int leaveEntitlementDays;
    private long farmId;
    private long createdAt;
    private long updatedAt;
    private boolean isSynced;

    public EmployeeEntity() { }
    @NonNull public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(@NonNull String value) { employeeId = value; }
    @NonNull public String getName() { return name; }
    public void setName(@NonNull String value) { name = value; }
    public String getRole() { return role; }
    public void setRole(String value) { role = value; }
    @NonNull public String getWorkArea() { return workArea; }
    public void setWorkArea(@NonNull String value) { workArea = value; }
    public boolean isSeniorTeam() { return isSeniorTeam; }
    public void setSeniorTeam(boolean value) { isSeniorTeam = value; }
    public String getSite() { return site; }
    public void setSite(String value) { site = value; }
    public String getFixedDays() { return fixedDays; }
    public void setFixedDays(String value) { fixedDays = value; }
    public long getStartDate() { return startDate; }
    public void setStartDate(long value) { startDate = value; }
    @NonNull public String getStatus() { return status; }
    public void setStatus(@NonNull String value) { status = value; }
    public int getLeaveEntitlementDays() { return leaveEntitlementDays; }
    public void setLeaveEntitlementDays(int value) { leaveEntitlementDays = value; }
    public long getFarmId() { return farmId; }
    public void setFarmId(long value) { farmId = value; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long value) { createdAt = value; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long value) { updatedAt = value; }
    public boolean isSynced() { return isSynced; }
    public void setSynced(boolean value) { isSynced = value; }
}
