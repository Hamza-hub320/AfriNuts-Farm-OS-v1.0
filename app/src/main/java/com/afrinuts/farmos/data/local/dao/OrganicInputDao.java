package com.afrinuts.farmos.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.*;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import java.util.List;

@Dao
public interface OrganicInputDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) long insert(OrganicInputEntity input);
    @Insert(onConflict = OnConflictStrategy.ABORT) long insertAbort(OrganicInputEntity input);
    @Update void update(OrganicInputEntity input);
    @Delete void delete(OrganicInputEntity input);
    @Query("DELETE FROM organic_inputs WHERE inputId = :inputId") void deleteById(String inputId);
    @Query("SELECT * FROM organic_inputs WHERE certificationId = :certificationId ORDER BY applicationDate DESC")
    List<OrganicInputEntity> getInputsByCertificationId(String certificationId);
    @Query("SELECT * FROM organic_inputs WHERE certificationId = :certificationId ORDER BY applicationDate DESC")
    LiveData<List<OrganicInputEntity>> getInputsByCertificationIdLiveData(String certificationId);
    @Query("SELECT * FROM organic_inputs WHERE inputId = :inputId") OrganicInputEntity getInputById(String inputId);
    @Query("SELECT * FROM organic_inputs WHERE inputId = :inputId") LiveData<OrganicInputEntity> getInputByIdLiveData(String inputId);
    @Query("SELECT * FROM organic_inputs WHERE isSynced = 0 ORDER BY createdAt ASC") List<OrganicInputEntity> getUnsyncedInputs();
    @Query("UPDATE organic_inputs SET isSynced = 1 WHERE inputId = :inputId") void markAsSynced(String inputId);
    @Query("SELECT inputId FROM organic_inputs WHERE inputId LIKE :prefix || '%' ORDER BY inputId DESC LIMIT 1")
    String getMaxOrganicInputIdForPrefix(String prefix);
}
