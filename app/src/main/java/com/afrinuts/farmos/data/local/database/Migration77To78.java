package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Adds the parent-derived area to assignment history rows for scoped sync. */
public final class Migration77To78 extends Migration {
    public Migration77To78() { super(77, 78); }

    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE `task_assignments` ADD COLUMN `workArea` TEXT");
    }
}
