package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration73To74 extends Migration {
    public Migration73To74() { super(73,74); }
    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE warehouse_processing_picks ADD COLUMN plantLine INTEGER NOT NULL DEFAULT 1");
    }
}
