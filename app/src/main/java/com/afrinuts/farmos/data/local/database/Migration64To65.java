package com.afrinuts.farmos.data.local.database;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration64To65 extends Migration {
    public Migration64To65(){super(64,65);}
    @Override public void migrate(@NonNull SupportSQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS warehouse_parts (id TEXT NOT NULL PRIMARY KEY, farmId INTEGER NOT NULL, batchId INTEGER NOT NULL, code TEXT NOT NULL, partIndex INTEGER NOT NULL, totalParts INTEGER NOT NULL, bags INTEGER NOT NULL, kg REAL NOT NULL, confirmed INTEGER NOT NULL, confirmedAt INTEGER NOT NULL, confirmedBy TEXT, shift TEXT, proposal TEXT, reason TEXT, printedAt INTEGER NOT NULL, printedShift TEXT, labelSnapshot TEXT)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_warehouse_parts_batchId_partIndex ON warehouse_parts(batchId,partIndex)");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_warehouse_parts_farmId_code ON warehouse_parts(farmId,code)");
    }
}
