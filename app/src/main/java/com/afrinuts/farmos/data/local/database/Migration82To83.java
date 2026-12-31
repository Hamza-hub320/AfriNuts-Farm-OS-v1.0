package com.afrinuts.farmos.data.local.database;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Adds correction links, reversal metadata and append-only expense history. */
public final class Migration82To83 extends Migration {
    public Migration82To83() { super(82, 83); }
    @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN correctionOfId TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN historyJson TEXT NOT NULL DEFAULT '[]'");
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN reversalReason TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN reversedByUid TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN reversedAt INTEGER NOT NULL DEFAULT 0");
    }
}
