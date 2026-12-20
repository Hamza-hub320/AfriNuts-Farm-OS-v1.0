package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration71To72 extends Migration {
    public Migration71To72() { super(71, 72); }
    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE batch_traceability ADD COLUMN duplicateOfTraceId INTEGER");
        db.execSQL("ALTER TABLE batch_traceability ADD COLUMN status TEXT");
    }
}
