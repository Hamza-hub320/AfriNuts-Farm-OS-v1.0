package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public final class Migration81To82 extends Migration {
    public Migration81To82(){super(81,82);}
    @Override public void migrate(SupportSQLiteDatabase db){
        db.execSQL("ALTER TABLE expense_records_v2 ADD COLUMN autoApprovalRuleVersion TEXT NOT NULL DEFAULT ''");
    }
}
