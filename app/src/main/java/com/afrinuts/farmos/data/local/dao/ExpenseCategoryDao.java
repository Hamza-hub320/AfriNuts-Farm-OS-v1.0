package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import java.util.List;

@Dao
public interface ExpenseCategoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void saveAll(List<ExpenseCategoryEntity> rows);
    @Query("SELECT * FROM expense_categories WHERE farmId=:farm ORDER BY sortOrder, name") List<ExpenseCategoryEntity> forFarm(long farm);
    @Query("SELECT * FROM expense_categories WHERE farmId=:farm AND key=:key LIMIT 1") ExpenseCategoryEntity get(long farm, String key);
    @Query("UPDATE expense_categories SET active=0 WHERE farmId=:farm AND key=:key") void deactivate(long farm, String key);
}
