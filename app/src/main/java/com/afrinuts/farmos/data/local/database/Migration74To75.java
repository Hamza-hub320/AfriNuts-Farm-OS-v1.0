package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration74To75 extends Migration {
    public Migration74To75() { super(74,75); }
    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `finance_records` (`id` TEXT NOT NULL, `farmId` INTEGER NOT NULL, `saleId` TEXT NOT NULL, `kind` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, `synced` INTEGER NOT NULL, PRIMARY KEY(`id`))");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_finance_records_farmId_saleId` ON `finance_records` (`farmId`, `saleId`)");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_finance_records_farmId_kind` ON `finance_records` (`farmId`, `kind`)");
    }
}
