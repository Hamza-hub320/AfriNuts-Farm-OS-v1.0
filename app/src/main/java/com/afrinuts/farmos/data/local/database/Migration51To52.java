package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration51To52 extends Migration {

    public Migration51To52() {
        super(51, 52);
    }

    @Override
    public void migrate(SupportSQLiteDatabase database) {
        database.execSQL("ALTER TABLE quality_batches ADD COLUMN aflatoxinB1Ppb REAL NOT NULL DEFAULT 0");
    }
}
