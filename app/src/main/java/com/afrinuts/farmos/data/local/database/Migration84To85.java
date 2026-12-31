package com.afrinuts.farmos.data.local.database;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Adds role-owned recurring templates. No recorder UID or name is stored. */
public final class Migration84To85 extends Migration {
    public Migration84To85() { super(84, 85); }
    @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS recurring_templates (id TEXT NOT NULL PRIMARY KEY, farmId INTEGER NOT NULL, title TEXT NOT NULL, categoryKey TEXT NOT NULL, payeeName TEXT NOT NULL, guideAmount INTEGER NOT NULL, guideNote TEXT NOT NULL, frequency TEXT NOT NULL, firstDueDate TEXT NOT NULL, nextDueDate TEXT NOT NULL, endDate TEXT NOT NULL, recorderCapacity TEXT NOT NULL, allocation TEXT NOT NULL, evidenceRequired INTEGER NOT NULL, contractAttachment TEXT NOT NULL, authorisationRef TEXT NOT NULL, status TEXT NOT NULL, historyJson TEXT NOT NULL, lastDraftDueDate TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, createdByUid TEXT NOT NULL, updatedByUid TEXT NOT NULL, synced INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recurring_templates_farmId_recorderCapacity ON recurring_templates (farmId, recorderCapacity)");
    }
}
