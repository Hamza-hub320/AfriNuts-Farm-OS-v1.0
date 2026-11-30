package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration54To55 extends Migration {

    public Migration54To55() {
        super(54, 55);
    }

    @Override
    public void migrate(SupportSQLiteDatabase database) {
        database.execSQL("ALTER TABLE blocks ADD COLUMN seedlingDate INTEGER");
    }
}
