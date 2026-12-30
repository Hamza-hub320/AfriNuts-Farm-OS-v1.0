package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Stores optional payment instructions that are posted only after approval. */
public final class Migration80To81 extends Migration {
    public Migration80To81() { super(80,81); }
    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN payOnApproval INTEGER NOT NULL DEFAULT 0");
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN paymentMethod TEXT NOT NULL DEFAULT 'BANK'");
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN paymentReference TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN paymentValueDate TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN capitalTreatment TEXT NOT NULL DEFAULT 'EXPENSE'");
    }
}
