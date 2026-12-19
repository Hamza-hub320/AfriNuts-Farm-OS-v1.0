package com.afrinuts.farmos.data.local.database;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
public class Migration69To70 extends Migration {
    public Migration69To70(){super(69,70);}
    @Override public void migrate(SupportSQLiteDatabase db){
        for(String col:new String[]{"batchStatus TEXT","cancelledBy TEXT","cancelReason TEXT","cancelRejectedReason TEXT",
                "cancelledAt INTEGER NOT NULL DEFAULT 0","cancelRequestedAt INTEGER NOT NULL DEFAULT 0"})
            db.execSQL("ALTER TABLE quality_batches ADD COLUMN "+col);
    }
}
