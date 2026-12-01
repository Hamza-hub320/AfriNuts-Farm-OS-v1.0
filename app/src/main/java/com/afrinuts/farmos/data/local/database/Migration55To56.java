package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration55To56 extends Migration {
    public Migration55To56() { super(55, 56); }

    @Override
    public void migrate(SupportSQLiteDatabase database) {
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN intakeGrade TEXT");
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN intakeRcnQualityScore REAL NOT NULL DEFAULT 0");
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN regradeGrade TEXT");
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN regradeRcnQualityScore REAL NOT NULL DEFAULT 0");
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN regradeDate INTEGER");
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN regradeBy TEXT");
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN regradeNote TEXT");
        database.execSQL("UPDATE quality_batches SET intakeGrade = qualityGrade, intakeRcnQualityScore = rcnQualityScore");
    }
}
