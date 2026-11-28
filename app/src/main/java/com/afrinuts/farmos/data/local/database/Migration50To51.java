package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public class Migration50To51 extends Migration {

    public Migration50To51() {
        super(50, 51);
    }

    @Override
    public void migrate(SupportSQLiteDatabase database) {
        database.execSQL(
                "CREATE TABLE IF NOT EXISTS `suppliers_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`farmId` INTEGER NOT NULL, " +
                        "`name` TEXT, " +
                        "`type` TEXT, " +
                        "`contactPerson` TEXT, " +
                        "`phone` TEXT, " +
                        "`email` TEXT, " +
                        "`location` TEXT, " +
                        "`region` TEXT, " +
                        "`country` TEXT, " +
                        "`latitude` REAL NOT NULL, " +
                        "`longitude` REAL NOT NULL, " +
                        "`hasLocation` INTEGER NOT NULL, " +
                        "`photoUrl` TEXT, " +
                        "`yearsFarming` INTEGER NOT NULL, " +
                        "`bio` TEXT, " +
                        "`quote` TEXT, " +
                        "`farmSize` REAL NOT NULL, " +
                        "`firebreakProtection` INTEGER NOT NULL, " +
                        "`sustainableHarvesting` INTEGER NOT NULL, " +
                        "`noChildLabor` INTEGER NOT NULL, " +
                        "`registrationNumber` TEXT, " +
                        "`taxId` TEXT, " +
                        "`averageQualityScore` REAL NOT NULL, " +
                        "`rating` INTEGER NOT NULL, " +
                        "`certificationType` TEXT, " +
                        "`certificationNumber` TEXT, " +
                        "`certificationExpiryDate` INTEGER NOT NULL, " +
                        "`isCertified` INTEGER NOT NULL, " +
                        "`status` TEXT, " +
                        "`isActive` INTEGER NOT NULL, " +
                        "`notes` TEXT, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "`cooperativeName` TEXT, " +
                        "`cooperativeId` TEXT, " +
                        "`farmerIdNumber` TEXT, " +
                        "`isSynced` INTEGER NOT NULL, " +
                        "`dataConsentGiven` INTEGER NOT NULL, " +
                        "`dataConsentDate` INTEGER NOT NULL, " +
                        "`dataConsentScope` TEXT, " +
                        "`dataConsentSignedBy` TEXT, " +
                        "`dataConsentVersion` TEXT, " +
                        "`dataConsentText` TEXT, " +
                        "`dataConsentWithdrawnDate` TEXT, " +
                        "`dataConsentWithdrawnReason` TEXT, " +
                        "FOREIGN KEY(`farmId`) REFERENCES `farms`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE" +
                        ")"
        );

        String columns = "`id`, `farmId`, `name`, `type`, `contactPerson`, `phone`, `email`, " +
                "`location`, `region`, `country`, `latitude`, `longitude`, `hasLocation`, `photoUrl`, " +
                "`yearsFarming`, `bio`, `quote`, `farmSize`, `firebreakProtection`, `sustainableHarvesting`, " +
                "`noChildLabor`, `registrationNumber`, `taxId`, `averageQualityScore`, `rating`, " +
                "`certificationType`, `certificationNumber`, `certificationExpiryDate`, `isCertified`, " +
                "`status`, `isActive`, `notes`, `createdAt`, `updatedAt`, `cooperativeName`, `cooperativeId`, " +
                "`farmerIdNumber`, `isSynced`, `dataConsentGiven`, `dataConsentDate`, `dataConsentScope`, " +
                "`dataConsentSignedBy`, `dataConsentVersion`, `dataConsentText`, `dataConsentWithdrawnDate`, " +
                "`dataConsentWithdrawnReason`";
        database.execSQL("INSERT INTO `suppliers_new` (" + columns + ") SELECT " + columns + " FROM `suppliers`");
        database.execSQL("DROP TABLE `suppliers`");
        database.execSQL("ALTER TABLE `suppliers_new` RENAME TO `suppliers`");

        database.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_farmId` ON `suppliers` (`farmId`)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_type` ON `suppliers` (`type`)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_status` ON `suppliers` (`status`)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_rating` ON `suppliers` (`rating`)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_isActive` ON `suppliers` (`isActive`)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_hasLocation` ON `suppliers` (`hasLocation`)");
    }
}
