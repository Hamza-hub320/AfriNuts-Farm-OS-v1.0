package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Keeps the newest local trace for each lot before enforcing one trace per quality batch. */
public class Migration75To76 extends Migration {
    public Migration75To76() { super(75, 76); }

    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("DELETE FROM `batch_traceability` WHERE `qualityBatchId` IS NOT NULL " +
                "AND `id` NOT IN (SELECT MAX(`id`) FROM `batch_traceability` " +
                "WHERE `qualityBatchId` IS NOT NULL GROUP BY `qualityBatchId`)");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_batch_traceability_qualityBatchId` " +
                "ON `batch_traceability` (`qualityBatchId`)");
    }
}
