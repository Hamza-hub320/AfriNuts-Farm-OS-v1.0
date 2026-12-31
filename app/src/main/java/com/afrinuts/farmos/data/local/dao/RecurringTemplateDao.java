package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity;
import java.util.List;

@Dao
public interface RecurringTemplateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void save(RecurringTemplateEntity template);
    @Query("SELECT * FROM recurring_templates WHERE farmId=:farm ORDER BY title COLLATE NOCASE") List<RecurringTemplateEntity> forFarm(long farm);
    @Query("SELECT * FROM recurring_templates WHERE farmId=:farm AND recorderCapacity=:capacity ORDER BY title COLLATE NOCASE") List<RecurringTemplateEntity> forCapacity(long farm, String capacity);
    @Query("SELECT * FROM recurring_templates WHERE farmId=:farm AND id=:id LIMIT 1") RecurringTemplateEntity get(long farm, String id);
    @Query("DELETE FROM recurring_templates WHERE farmId=:farm AND id=:id") void removeLocal(long farm, String id);
    @Query("DELETE FROM recurring_templates WHERE farmId=:farm AND recorderCapacity!=:capacity AND synced=1") int purgeSyncedOtherCapacities(long farm,String capacity);
}
