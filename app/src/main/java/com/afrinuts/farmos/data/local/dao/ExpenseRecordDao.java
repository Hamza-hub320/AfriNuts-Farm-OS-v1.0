package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import java.util.List;

@Dao
public interface ExpenseRecordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void save(ExpenseRecordEntity expense);
    @Query("SELECT * FROM expense_records_v2 WHERE farmId=:farm ORDER BY incurredDate DESC, createdAt DESC")
    List<ExpenseRecordEntity> byFarm(long farm);
    @Query("SELECT * FROM expense_records_v2 WHERE farmId=:farm AND recorderUid=:uid ORDER BY incurredDate DESC, createdAt DESC")
    List<ExpenseRecordEntity> byRecorder(long farm, String uid);
    @Query("SELECT * FROM expense_records_v2 WHERE farmId=:farm AND recurringTemplateId=:templateId ORDER BY incurredDate DESC, createdAt DESC")
    List<ExpenseRecordEntity> byRecurringTemplate(long farm, String templateId);
    @Query("SELECT * FROM expense_records_v2 WHERE farmId=:farm AND recorderUid!=:uid")
    List<ExpenseRecordEntity> byOtherRecorders(long farm, String uid);
    @Query("SELECT * FROM expense_records_v2 WHERE farmId=:farm AND recorderUid=:uid AND synced=0")
    List<ExpenseRecordEntity> unsyncedByRecorder(long farm, String uid);
    @Query("DELETE FROM expense_records_v2 WHERE farmId=:farm AND id=:id")
    void deleteById(long farm, String id);
    @Query("SELECT * FROM expense_records_v2 WHERE farmId=:farm AND id=:id LIMIT 1")
    ExpenseRecordEntity get(long farm, String id);
    @Query("SELECT COUNT(*) FROM expense_records_v2 WHERE farmId=:farm AND state='DRAFT'")
    int draftCount(long farm);
    @Query("UPDATE expense_records_v2 SET synced=1 WHERE id=:id") void markSynced(String id);
}
