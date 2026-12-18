package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration67To68 extends Migration {
    public Migration67To68(){super(67,68);}
    @Override public void migrate(SupportSQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS plant_machines (id TEXT NOT NULL PRIMARY KEY, farmId INTEGER NOT NULL, stage INTEGER NOT NULL, name TEXT, type TEXT, installedDate INTEGER NOT NULL, capacityKgPerHour REAL NOT NULL, status TEXT, scheduledMinutes INTEGER NOT NULL, lastMaintenance INTEGER NOT NULL, nextMaintenance INTEGER NOT NULL, measuredKgPerHour REAL NOT NULL, measurementDate INTEGER NOT NULL, updatedAt INTEGER NOT NULL, createdBy TEXT)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_plant_machines_farmId ON plant_machines(farmId)");
        db.execSQL("CREATE TABLE IF NOT EXISTS machine_downtimes (id TEXT NOT NULL PRIMARY KEY, farmId INTEGER NOT NULL, machineId TEXT, machineName TEXT, sourceStageRecordId TEXT, stage INTEGER NOT NULL, cause TEXT, minutes INTEGER NOT NULL, date INTEGER NOT NULL, shift TEXT, note TEXT, createdBy TEXT, createdById TEXT, createdAt INTEGER NOT NULL, editedBy TEXT, editedById TEXT, editReason TEXT, updatedAt INTEGER NOT NULL, revision INTEGER NOT NULL, historyJson TEXT)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_machine_downtimes_farmId ON machine_downtimes(farmId)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_machine_downtimes_machineId ON machine_downtimes(machineId)");
    }
}
