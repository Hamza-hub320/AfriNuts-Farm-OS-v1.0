package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration58To59 extends Migration {
    public Migration58To59() { super(58, 59); }
    @Override public void migrate(SupportSQLiteDatabase database) {
        database.execSQL("CREATE TABLE IF NOT EXISTS `employees` (`employeeId` TEXT NOT NULL, `name` TEXT NOT NULL, `role` TEXT, `site` TEXT, `fixedDays` TEXT, `startDate` INTEGER NOT NULL, `status` TEXT NOT NULL, `leaveEntitlementDays` INTEGER NOT NULL, `farmId` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isSynced` INTEGER NOT NULL, PRIMARY KEY(`employeeId`), FOREIGN KEY(`farmId`) REFERENCES `farms`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_employees_farmId` ON `employees` (`farmId`)");
        database.execSQL("CREATE TABLE IF NOT EXISTS `attendance` (`attendanceId` TEXT NOT NULL, `employeeId` TEXT NOT NULL, `date` INTEGER NOT NULL, `status` TEXT NOT NULL, `recordedBy` TEXT, `recordedAt` INTEGER NOT NULL, `farmId` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isSynced` INTEGER NOT NULL, PRIMARY KEY(`attendanceId`), FOREIGN KEY(`employeeId`) REFERENCES `employees`(`employeeId`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`farmId`) REFERENCES `farms`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_attendance_employeeId` ON `attendance` (`employeeId`)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_attendance_date` ON `attendance` (`date`)");
    }
}
