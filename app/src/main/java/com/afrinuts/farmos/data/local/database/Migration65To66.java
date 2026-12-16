package com.afrinuts.farmos.data.local.database;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration65To66 extends Migration {
    public Migration65To66(){super(65,66);}
    @Override public void migrate(@NonNull SupportSQLiteDatabase db){
        db.execSQL("ALTER TABLE processing_stage_records ADD COLUMN processingPickId TEXT");
        db.execSQL("CREATE TABLE IF NOT EXISTS warehouse_processing_picks (id TEXT NOT NULL PRIMARY KEY, requestId TEXT NOT NULL, farmId INTEGER NOT NULL, batchId INTEGER NOT NULL, partIndex INTEGER NOT NULL, totalParts INTEGER NOT NULL, bags INTEGER NOT NULL, kg REAL NOT NULL, sourceBin TEXT, stagingBin TEXT, status TEXT, reason TEXT, oldestBatch TEXT, requestedBy TEXT, requestedById TEXT, shift TEXT, confirmedBy TEXT, confirmedById TEXT, confirmedShift TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, confirmedAt INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_warehouse_processing_picks_farmId ON warehouse_processing_picks(farmId)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_warehouse_processing_picks_requestId ON warehouse_processing_picks(requestId)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_warehouse_processing_picks_farmId_batchId ON warehouse_processing_picks(farmId,batchId)");
    }
}
