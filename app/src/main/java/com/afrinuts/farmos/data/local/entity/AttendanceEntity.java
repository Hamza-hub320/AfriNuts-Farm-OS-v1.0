package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "attendance",
        foreignKeys = {
                @ForeignKey(entity = EmployeeEntity.class, parentColumns = "employeeId", childColumns = "employeeId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = FarmEntity.class, parentColumns = "id", childColumns = "farmId", onDelete = ForeignKey.CASCADE)
        }, indices = {@Index(value = {"employeeId"}), @Index(value = {"date"})})
public class AttendanceEntity implements java.io.Serializable {
    @NonNull @PrimaryKey private String attendanceId = "";
    @NonNull private String employeeId = "";
    private long date;
    @NonNull private String status = "";
    private String recordedBy;
    private long recordedAt;
    private long farmId;
    private long createdAt;
    private long updatedAt;
    private boolean isSynced;

    public AttendanceEntity() { }
    @NonNull public String getAttendanceId() { return attendanceId; }
    public void setAttendanceId(@NonNull String value) { attendanceId = value; }
    @NonNull public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(@NonNull String value) { employeeId = value; }
    public long getDate() { return date; }
    public void setDate(long value) { date = value; }
    @NonNull public String getStatus() { return status; }
    public void setStatus(@NonNull String value) { status = value; }
    public String getRecordedBy() { return recordedBy; }
    public void setRecordedBy(String value) { recordedBy = value; }
    public long getRecordedAt() { return recordedAt; }
    public void setRecordedAt(long value) { recordedAt = value; }
    public long getFarmId() { return farmId; }
    public void setFarmId(long value) { farmId = value; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long value) { createdAt = value; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long value) { updatedAt = value; }
    public boolean isSynced() { return isSynced; }
    public void setSynced(boolean value) { isSynced = value; }
}
