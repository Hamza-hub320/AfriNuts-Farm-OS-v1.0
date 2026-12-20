package com.afrinuts.farmos.data.local.database;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration70To71 extends Migration {
    public Migration70To71() { super(70, 71); }
    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE users ADD COLUMN plantLine INTEGER");
        db.execSQL("ALTER TABLE users ADD COLUMN plantStages TEXT");
        db.execSQL("UPDATE users SET plantLine = 1, plantStages = CASE WHEN plantStage IS NOT NULL THEN CAST(plantStage AS TEXT) ELSE '' END WHERE role = 'OPERATOR'");
    }
}
