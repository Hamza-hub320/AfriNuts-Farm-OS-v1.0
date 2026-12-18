package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration68To69 extends Migration {
    public Migration68To69() { super(68, 69); }
    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE machine_downtimes ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0");
    }
}
