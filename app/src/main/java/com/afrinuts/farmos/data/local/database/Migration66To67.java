package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration66To67 extends Migration {
    public Migration66To67() { super(66, 67); }

    @Override
    public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN bagCount INTEGER NOT NULL DEFAULT 0");
        // Recorded intake count supplied for this specific existing lot in fix note 32.
        db.execSQL("UPDATE quality_batches SET bagCount = 25 WHERE batchNumber = 'AFN-COOP-CONV-261217-746AFF' AND weightKg = 2000 AND bagCount = 0");
        db.execSQL("UPDATE quality_batches SET bagCount = 90 WHERE batchNumber = 'AFN-COOP-ORG-261218-65D030' AND weightKg = 7200 AND bagCount = 0");
    }
}
