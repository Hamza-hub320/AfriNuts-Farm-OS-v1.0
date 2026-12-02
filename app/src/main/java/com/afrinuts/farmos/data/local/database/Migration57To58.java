package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration57To58 extends Migration {
    public Migration57To58() { super(57, 58); }
    @Override public void migrate(SupportSQLiteDatabase database) {
        database.execSQL("CREATE TABLE IF NOT EXISTS `organic_inputs` (`inputId` TEXT NOT NULL, `certificationId` TEXT NOT NULL, `certificationName` TEXT, `inputType` TEXT, `inputName` TEXT NOT NULL, `inputSource` TEXT, `applicationDate` INTEGER NOT NULL, `blockId` TEXT, `quantity` REAL, `unit` TEXT, `operatorId` TEXT, `certificationCompliance` INTEGER NOT NULL, `approvalDate` INTEGER NOT NULL, `documentUrl` TEXT, `farmId` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isSynced` INTEGER NOT NULL, PRIMARY KEY(`inputId`), FOREIGN KEY(`certificationId`) REFERENCES `certifications`(`certificationId`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`farmId`) REFERENCES `farms`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_organic_inputs_certificationId` ON `organic_inputs` (`certificationId`)");
    }
}
