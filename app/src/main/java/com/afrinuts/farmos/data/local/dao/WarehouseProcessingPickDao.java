package com.afrinuts.farmos.data.local.dao;

import androidx.room.*;
import com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity;
import java.util.List;

@Dao public interface WarehouseProcessingPickDao {
    @Insert(onConflict=OnConflictStrategy.REPLACE) void put(WarehouseProcessingPickEntity pick);
    @Query("SELECT * FROM warehouse_processing_picks WHERE id=:id LIMIT 1") WarehouseProcessingPickEntity get(String id);
    @Query("SELECT * FROM warehouse_processing_picks WHERE farmId=:farm ORDER BY createdAt,requestId,partIndex") androidx.lifecycle.LiveData<List<WarehouseProcessingPickEntity>> observe(long farm);
 @Query("SELECT * FROM warehouse_processing_picks WHERE farmId=:farm ORDER BY createdAt,requestId,partIndex") List<WarehouseProcessingPickEntity> all(long farm);
    @Query("SELECT * FROM warehouse_processing_picks WHERE requestId=:request ORDER BY partIndex") List<WarehouseProcessingPickEntity> request(String request);
    @Query("SELECT * FROM warehouse_processing_picks WHERE farmId=:farm AND batchId=:batch AND status IN ('PENDING','BLOCKED')") List<WarehouseProcessingPickEntity> pending(long farm,long batch);
    @Query("SELECT stagingBin FROM warehouse_processing_picks WHERE farmId=:farm AND status='PENDING' AND stagingBin IS NOT NULL") List<String> reserved(long farm);
}
