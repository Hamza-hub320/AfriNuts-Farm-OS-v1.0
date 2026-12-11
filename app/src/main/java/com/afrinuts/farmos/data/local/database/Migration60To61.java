package com.afrinuts.farmos.data.local.database;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration60To61 extends Migration {
    public Migration60To61() { super(60, 61); }
    @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE users ADD COLUMN plantStage INTEGER");
        db.execSQL("CREATE TABLE IF NOT EXISTS processing_stage_records (id TEXT NOT NULL, batchId TEXT, stage INTEGER NOT NULL, inputWeightKg REAL NOT NULL, outputWeightKg REAL NOT NULL, lossKg REAL NOT NULL, moisturePct REAL, operatorId TEXT, operatorName TEXT, shift TEXT, machine TEXT, date INTEGER NOT NULL, lotAgeDays INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, stageDataJson TEXT, correctionsJson TEXT, fifoOverrideJson TEXT, PRIMARY KEY(id))");
    }
}
