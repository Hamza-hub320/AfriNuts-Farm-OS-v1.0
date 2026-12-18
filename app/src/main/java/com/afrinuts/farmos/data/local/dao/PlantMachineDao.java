package com.afrinuts.farmos.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.afrinuts.farmos.data.local.entity.PlantMachineEntity;
import com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity;
import java.util.List;

@Dao
public interface PlantMachineDao {
    @Insert(onConflict=OnConflictStrategy.REPLACE) void putMachine(PlantMachineEntity machine);
    @Insert(onConflict=OnConflictStrategy.REPLACE) void putDowntime(MachineDowntimeEntity record);
    @Query("SELECT * FROM plant_machines WHERE farmId=:farm ORDER BY stage,name") List<PlantMachineEntity> machines(long farm);
    @Query("SELECT * FROM plant_machines WHERE farmId=:farm ORDER BY stage,name") LiveData<List<PlantMachineEntity>> observeMachines(long farm);
    @Query("SELECT * FROM machine_downtimes WHERE farmId=:farm ORDER BY date DESC,createdAt DESC") List<MachineDowntimeEntity> downtimes(long farm);
    @Query("SELECT * FROM machine_downtimes WHERE farmId=:farm ORDER BY date DESC,createdAt DESC") LiveData<List<MachineDowntimeEntity>> observeDowntimes(long farm);
    @Query("SELECT * FROM plant_machines WHERE id=:id") PlantMachineEntity machine(String id);
    @Query("SELECT * FROM machine_downtimes WHERE id=:id") MachineDowntimeEntity downtime(String id);
}
