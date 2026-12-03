package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import com.afrinuts.farmos.data.local.entity.AttendanceEntity;
import java.util.List;

@Dao
public interface AttendanceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void insert(AttendanceEntity attendance);
    @Update void update(AttendanceEntity attendance);
    @Query("SELECT * FROM attendance WHERE attendanceId = :id LIMIT 1") AttendanceEntity getById(String id);
    @Query("SELECT * FROM attendance WHERE employeeId = :employeeId AND date = :date LIMIT 1") AttendanceEntity getForEmployeeDate(String employeeId, long date);
    @Query("SELECT * FROM attendance WHERE date = :date AND farmId = :farmId") List<AttendanceEntity> getForDate(long date, long farmId);
    @Query("SELECT * FROM attendance WHERE employeeId = :employeeId ORDER BY date DESC") List<AttendanceEntity> getForEmployee(String employeeId);
    @Query("SELECT COUNT(*) FROM attendance WHERE employeeId = :employeeId AND date >= :from AND date < :to AND status = 'PRESENT'") int countPresent(String employeeId, long from, long to);
    @Query("SELECT COUNT(*) FROM attendance WHERE employeeId = :employeeId AND date >= :from AND date < :to AND status = 'ABSENT_LEAVE'") int countLeave(String employeeId, long from, long to);
}
