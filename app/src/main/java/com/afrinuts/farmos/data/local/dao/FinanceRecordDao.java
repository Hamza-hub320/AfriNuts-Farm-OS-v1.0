package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.afrinuts.farmos.data.local.entity.FinanceRecordEntity;
import java.util.List;

@Dao
public interface FinanceRecordDao {
    @Insert void append(FinanceRecordEntity record);
    @Insert(onConflict=OnConflictStrategy.REPLACE) void cache(FinanceRecordEntity record);
    @Query("SELECT * FROM finance_records WHERE id=:id") FinanceRecordEntity get(String id);
    @Query("SELECT * FROM finance_records WHERE farmId=:farm AND kind!='CACHE'") List<FinanceRecordEntity> events(long farm);
    @Query("UPDATE finance_records SET synced=1 WHERE id=:id") void markSynced(String id);
}
