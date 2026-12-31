package com.afrinuts.farmos.data.local.database;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Adds category-level auto approval and travel destination rates. */
public final class Migration83To84 extends Migration {
    public Migration83To84() { super(83, 84); }
    @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE expense_categories ADD COLUMN autoApprovalEnabled INTEGER NOT NULL DEFAULT 1");
        db.execSQL("ALTER TABLE expense_categories ADD COLUMN travelRatesJson TEXT NOT NULL DEFAULT '{}'");
    }
}
