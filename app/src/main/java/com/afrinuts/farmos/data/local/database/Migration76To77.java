package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Adds explicit area and creator ownership to tasks for supervisor scoping. */
public final class Migration76To77 extends Migration {
    public Migration76To77() { super(76, 77); }

    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `workArea` TEXT");
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `createdByUid` TEXT");
    }
}
