package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration52To53 extends Migration {

    public Migration52To53() {
        super(52, 53);
    }

    @Override
    public void migrate(SupportSQLiteDatabase database) {
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN kernelOutputKg REAL NOT NULL DEFAULT 0");
    }
}
