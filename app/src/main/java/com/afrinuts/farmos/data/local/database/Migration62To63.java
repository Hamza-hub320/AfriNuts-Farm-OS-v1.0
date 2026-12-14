package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration62To63 extends Migration {
 public Migration62To63(){super(62,63);}
 @Override public void migrate(SupportSQLiteDatabase db){
  db.execSQL("ALTER TABLE quality_batches ADD COLUMN locationCode TEXT");
  db.execSQL("CREATE TABLE IF NOT EXISTS warehouse_locations (code TEXT NOT NULL PRIMARY KEY, farmId INTEGER NOT NULL, zone TEXT, bay TEXT, rack TEXT, level INTEGER NOT NULL, capacityKg REAL NOT NULL, programmeRestriction TEXT, status TEXT, currentBatchId INTEGER, updatedAt INTEGER NOT NULL, isSynced INTEGER NOT NULL)");
  db.execSQL("CREATE TABLE IF NOT EXISTS location_moves (id TEXT NOT NULL PRIMARY KEY, farmId INTEGER NOT NULL, batchId INTEGER NOT NULL, fromCode TEXT, toCode TEXT, reason TEXT, movedBy TEXT, movedAt INTEGER NOT NULL, isSynced INTEGER NOT NULL)");
  db.execSQL("CREATE INDEX IF NOT EXISTS index_warehouse_locations_farmId_zone_bay_rack_level ON warehouse_locations (farmId, zone, bay, rack, level)");
  db.execSQL("CREATE INDEX IF NOT EXISTS index_location_moves_farmId_movedAt ON location_moves (farmId, movedAt)");
 }
}
