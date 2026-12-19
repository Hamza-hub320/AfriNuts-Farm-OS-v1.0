package com.afrinuts.farmos.data.local.dao;

import androidx.room.*;
import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity;
import java.util.List;
import com.afrinuts.farmos.data.local.entity.WarehousePartEntity;

@Dao public interface WarehouseDao {
 @Query("SELECT * FROM warehouse_parts WHERE farmId=:farmId ORDER BY batchId,partIndex") List<WarehousePartEntity> parts(long farmId);
 @Query("SELECT * FROM warehouse_parts WHERE farmId=:farmId AND batchId=:batchId ORDER BY partIndex") List<WarehousePartEntity> batchParts(long farmId,long batchId);
 @Query("DELETE FROM warehouse_parts WHERE id=:id") void deletePart(String id);
 @Insert(onConflict=OnConflictStrategy.REPLACE) void putPart(WarehousePartEntity part);
 @Insert(onConflict=OnConflictStrategy.ABORT) void insertPart(WarehousePartEntity part);
 @Query("DELETE FROM warehouse_parts WHERE farmId=:farmId AND batchId=:batchId") void deleteParts(long farmId,long batchId);
 @Query("SELECT * FROM warehouse_locations WHERE farmId=:farmId ORDER BY zone,bay,rack,level") List<WarehouseLocationEntity> locations(long farmId);
 @Query("SELECT * FROM warehouse_locations WHERE code=:code LIMIT 1") WarehouseLocationEntity location(String code);
 @Insert(onConflict=OnConflictStrategy.REPLACE) void putLocation(WarehouseLocationEntity location);
 @Query("DELETE FROM warehouse_locations WHERE code=:code AND currentBatchId IS NULL") int deleteEmptyLocation(String code);
 @Query("UPDATE warehouse_locations SET status=:status,updatedAt=:updatedAt,isSynced=0 WHERE code=:code AND currentBatchId IS NULL") int setEmptyStatus(String code,String status,long updatedAt);
 @Query("UPDATE warehouse_locations SET currentBatchId=:batchId,status=:status,updatedAt=:updatedAt,isSynced=0 WHERE code=:code") void occupy(String code,Long batchId,String status,long updatedAt);
 @Query("UPDATE warehouse_locations SET currentBatchId=:batchId,status='full',updatedAt=:updatedAt,isSynced=0 WHERE code=:code AND currentBatchId IS NULL AND status!='blocked' AND NOT EXISTS (SELECT 1 FROM warehouse_locations WHERE currentBatchId=:batchId)") int claimEmpty(String code,long batchId,long updatedAt);
 @Query("UPDATE warehouse_locations SET currentBatchId=:batchId,status='full',updatedAt=:updatedAt,isSynced=0 WHERE code=:code AND currentBatchId IS NULL AND status!='blocked'") int claimPart(String code,long batchId,long updatedAt);
 @Query("UPDATE warehouse_locations SET currentBatchId=NULL,status='available',updatedAt=:updatedAt,isSynced=0 WHERE code=:code AND currentBatchId=:batchId") int releaseBatch(String code,long batchId,long updatedAt);
 @Transaction default boolean relocate(String fromCode,String toCode,long batchId,long updatedAt){if(fromCode!=null&&!fromCode.isEmpty()&&releaseBatch(fromCode,batchId,updatedAt)!=1)return false;if(claimEmpty(toCode,batchId,updatedAt)!=1)throw new IllegalStateException("Destination was claimed concurrently");return true;}
 @Query("SELECT * FROM location_moves WHERE farmId=:farmId ORDER BY movedAt DESC") List<WarehouseMoveEntity> moves(long farmId);
 @Insert(onConflict=OnConflictStrategy.REPLACE) void addMove(WarehouseMoveEntity move);
 @Query("SELECT * FROM warehouse_locations WHERE isSynced=0") List<WarehouseLocationEntity> unsyncedLocations();
 @Query("SELECT * FROM location_moves WHERE isSynced=0") List<WarehouseMoveEntity> unsyncedMoves();
 @Query("UPDATE warehouse_locations SET isSynced=1 WHERE code=:code") void markLocationSynced(String code);
 @Query("UPDATE location_moves SET isSynced=1 WHERE id=:id") void markMoveSynced(String id);
}
