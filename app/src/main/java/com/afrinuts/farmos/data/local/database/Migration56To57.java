package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration56To57 extends Migration {
    public Migration56To57() { super(56, 57); }

    @Override
    public void migrate(SupportSQLiteDatabase database) {
        database.execSQL("ALTER TABLE `integrity_findings` ADD COLUMN `ownerId` TEXT");
        database.execSQL("ALTER TABLE `integrity_findings` ADD COLUMN `ownerName` TEXT");
        database.execSQL("ALTER TABLE `integrity_findings` ADD COLUMN `assignedBy` TEXT");
        database.execSQL("ALTER TABLE `integrity_findings` ADD COLUMN `assignedAt` INTEGER");
    }
}
