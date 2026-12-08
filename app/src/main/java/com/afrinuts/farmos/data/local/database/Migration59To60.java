package com.afrinuts.farmos.data.local.database;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration59To60 extends Migration {
    public Migration59To60() { super(59, 60); }

    @Override
    public void migrate(@NonNull SupportSQLiteDatabase database) {
        database.execSQL("ALTER TABLE employees ADD COLUMN workArea TEXT NOT NULL DEFAULT 'FIELD'");
        database.execSQL("ALTER TABLE employees ADD COLUMN isSeniorTeam INTEGER NOT NULL DEFAULT 0");
        database.execSQL("ALTER TABLE users ADD COLUMN employeeId TEXT NOT NULL DEFAULT ''");
        database.execSQL("ALTER TABLE users ADD COLUMN businessRoles TEXT NOT NULL DEFAULT ''");
    }
}
