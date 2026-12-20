package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration72To73 extends Migration {
    public Migration72To73(){super(72,73);}
    @Override public void migrate(SupportSQLiteDatabase db){
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN cancelledByName TEXT");
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN cancelledByRole TEXT");
    }
}
