package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import java.util.List;

@Dao public interface StageRecordDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) void insert(StageRecordEntity record);
    @Update void update(StageRecordEntity record);
    @Query("DELETE FROM processing_stage_records WHERE id = :id") void deleteById(String id);
    @Query("SELECT * FROM processing_stage_records WHERE id = :id LIMIT 1") StageRecordEntity getById(String id);
    @Query("SELECT * FROM processing_stage_records WHERE batchId = :batchId ORDER BY stage ASC, date ASC") List<StageRecordEntity> getByBatchId(String batchId);
    @Query("SELECT * FROM processing_stage_records ORDER BY date ASC") List<StageRecordEntity> getAll();
}
