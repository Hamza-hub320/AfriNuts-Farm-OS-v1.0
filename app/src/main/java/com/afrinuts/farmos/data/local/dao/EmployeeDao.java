package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import java.util.List;

@Dao
public interface EmployeeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void insert(EmployeeEntity employee);
    @Update void update(EmployeeEntity employee);
    @Query("DELETE FROM employees WHERE employeeId = :id") void deleteById(String id);
    @Query("SELECT * FROM employees WHERE employeeId = :id LIMIT 1") EmployeeEntity getById(String id);
    @Query("SELECT * FROM employees WHERE farmId = :farmId AND status = 'ACTIVE' ORDER BY name COLLATE NOCASE") List<EmployeeEntity> getActive(long farmId);
    @Query("SELECT * FROM employees WHERE farmId = :farmId ORDER BY name COLLATE NOCASE") List<EmployeeEntity> getAll(long farmId);
    @Query("SELECT COUNT(*) FROM employees WHERE farmId = :farmId AND status = 'ACTIVE'") int countActive(long farmId);
}
