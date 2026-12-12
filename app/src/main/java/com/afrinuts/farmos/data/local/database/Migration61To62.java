package com.afrinuts.farmos.data.local.database;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration61To62 extends Migration {
    public Migration61To62() { super(61, 62); }
    @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN kernelQcDate INTEGER NOT NULL DEFAULT 0");
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN kernelQcBy TEXT");
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN kernelQcVerdict TEXT");
    }
}
