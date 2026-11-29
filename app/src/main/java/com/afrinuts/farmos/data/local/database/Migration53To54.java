package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration53To54 extends Migration {

    public Migration53To54() {
        super(53, 54);
    }

    @Override
    public void migrate(SupportSQLiteDatabase database) {
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN kernelMoistureContent REAL NOT NULL DEFAULT 0");
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN kernelNutCountPerKg INTEGER NOT NULL DEFAULT 0");
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN kernelDefectiveRate REAL NOT NULL DEFAULT 0");
        database.execSQL("UPDATE quality_batches SET kernelMoistureContent = moistureContent, "
                + "kernelNutCountPerKg = nutCountPerKg, kernelDefectiveRate = defectiveRate "
                + "WHERE productType = 'KERNEL'");
    }
}
