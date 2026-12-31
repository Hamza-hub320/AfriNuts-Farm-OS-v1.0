package com.afrinuts.farmos.data.local.database;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;

import com.afrinuts.farmos.data.local.converter.Converters;
import com.afrinuts.farmos.data.local.dao.AuditDao;
import com.afrinuts.farmos.data.local.dao.BatchTraceabilityDao;
import com.afrinuts.farmos.data.local.dao.BlockDao;
import com.afrinuts.farmos.data.local.dao.CertificationDao;
import com.afrinuts.farmos.data.local.dao.DocumentDao;
import com.afrinuts.farmos.data.local.dao.EmployeeDao;
import com.afrinuts.farmos.data.local.dao.AttendanceDao;
import com.afrinuts.farmos.data.local.dao.ExpenseDao;
import com.afrinuts.farmos.data.local.dao.ExpenseRecordDao;
import com.afrinuts.farmos.data.local.dao.ExpensePaymentDao;
import com.afrinuts.farmos.data.local.dao.ExpenseCategoryDao;
import com.afrinuts.farmos.data.local.dao.RecurringTemplateDao;
import com.afrinuts.farmos.data.local.dao.FarmDao;
import com.afrinuts.farmos.data.local.dao.InspectionDao;
import com.afrinuts.farmos.data.local.dao.OrganicInputDao;
import com.afrinuts.farmos.data.local.dao.IntegrityFindingDao;
import com.afrinuts.farmos.data.local.dao.IntegrityScanRunDao;
import com.afrinuts.farmos.data.local.dao.MasterTraceabilityDao;
import com.afrinuts.farmos.data.local.dao.PhotoDao;
import com.afrinuts.farmos.data.local.dao.QualityBatchDao;
import com.afrinuts.farmos.data.local.dao.RevenueDao;
import com.afrinuts.farmos.data.local.dao.SupplierCommitmentDao;
import com.afrinuts.farmos.data.local.dao.SupplierDao;
import com.afrinuts.farmos.data.local.dao.SupplierDisputeDao;
import com.afrinuts.farmos.data.local.dao.SupplierInspectionDao;
import com.afrinuts.farmos.data.local.dao.SupplierScoreSnapshotDao;
import com.afrinuts.farmos.data.local.dao.StageRecordDao;
import com.afrinuts.farmos.data.local.dao.SyncDao;
import com.afrinuts.farmos.data.local.dao.TaskAssignmentDao;
import com.afrinuts.farmos.data.local.dao.TaskDao;
import com.afrinuts.farmos.data.local.dao.UserDao;
import com.afrinuts.farmos.data.local.dao.VerificationDao;
import com.afrinuts.farmos.data.local.dao.WeatherDao;
import com.afrinuts.farmos.data.local.dao.WarehouseDao;
import com.afrinuts.farmos.data.local.entity.AuditEntity;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.BlockEntity;
import com.afrinuts.farmos.data.local.entity.CertificationEntity;
import com.afrinuts.farmos.data.local.entity.DocumentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.data.local.entity.InspectionEntity;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import com.afrinuts.farmos.data.local.entity.AttendanceEntity;
import com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity;
import com.afrinuts.farmos.data.local.entity.IntegrityScanRunEntity;
import com.afrinuts.farmos.data.local.entity.MasterBatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.PhotoEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.RevenueEntity;
import com.afrinuts.farmos.data.local.entity.SupplierCommitmentEntity;
import com.afrinuts.farmos.data.local.entity.SupplierDisputeEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.SupplierInspectionEntity;
import com.afrinuts.farmos.data.local.entity.SupplierScoreSnapshotEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.TaskAssignmentHistoryEntity;
import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.local.entity.VerificationEntity;
import com.afrinuts.farmos.data.local.entity.WeatherCacheEntity;
import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity;
import com.afrinuts.farmos.data.local.entity.WarehousePartEntity;

/**
 * Main database configuration for AfriNuts Farm OS.
 */
@Database(
        entities = {
                com.afrinuts.farmos.data.local.entity.FinanceRecordEntity.class,
                com.afrinuts.farmos.data.local.entity.AccountEntity.class,
                com.afrinuts.farmos.data.local.entity.JournalEntryEntity.class,
                com.afrinuts.farmos.data.local.entity.JournalLineEntity.class,
                FarmEntity.class,
                BlockEntity.class,
                ExpenseEntity.class,
                ExpenseRecordEntity.class,
                ExpensePaymentEntity.class,
                ExpenseCategoryEntity.class,
                RecurringTemplateEntity.class,
                RevenueEntity.class,
                TaskEntity.class,
                TaskAssignmentHistoryEntity.class,
                WeatherCacheEntity.class,
                UserEntity.class,
                PhotoEntity.class,
                SyncEntity.class,
                QualityBatchEntity.class,
                SupplierEntity.class,
                BatchTraceabilityEntity.class,
                MasterBatchTraceabilityEntity.class,
                CertificationEntity.class,
                AuditEntity.class,
                InspectionEntity.class,
                VerificationEntity.class,
                DocumentEntity.class,
                OrganicInputEntity.class,
                EmployeeEntity.class,
                AttendanceEntity.class,
                // HalalInputEntity.class,  // Add when implemented
                // HACCPPlanEntity.class,  // Add when implemented
                // PRPEntity.class,  // Add when implemented
                // CCPMonitoringEntity.class,  // Add when implemented
                // PremiumDistributionEntity.class,  // Add when implemented
                // CooperativeMemberEntity.class  // Add when implemented
                SupplierCommitmentEntity.class,
                SupplierInspectionEntity.class,
                SupplierDisputeEntity.class,
                SupplierScoreSnapshotEntity.class,
                IntegrityScanRunEntity.class,
                IntegrityFindingEntity.class,
                StageRecordEntity.class,
                WarehouseLocationEntity.class,
                WarehouseMoveEntity.class,
                WarehousePartEntity.class,
                com.afrinuts.farmos.data.local.entity.PlantMachineEntity.class,
                com.afrinuts.farmos.data.local.entity.MachineDowntimeEntity.class,
                com.afrinuts.farmos.data.local.entity.WarehouseProcessingPickEntity.class,

        },
        version = 85,
        exportSchema = true
)
@TypeConverters({Converters.class})
public abstract class AppDatabase extends RoomDatabase {

    // DAO declarations
    public abstract FarmDao farmDao();

    public abstract BlockDao blockDao();

    public abstract ExpenseDao expenseDao();
    public abstract ExpenseRecordDao expenseRecordDao();
    public abstract ExpensePaymentDao expensePaymentDao();
    public abstract ExpenseCategoryDao expenseCategoryDao();
    public abstract RecurringTemplateDao recurringTemplateDao();

    public abstract RevenueDao revenueDao();

    public abstract TaskDao taskDao();

    public abstract WeatherDao weatherDao();

    public abstract UserDao userDao();

    public abstract PhotoDao photoDao();

    public abstract com.afrinuts.farmos.data.local.dao.FinanceRecordDao financeRecordDao();
    public abstract com.afrinuts.farmos.data.local.dao.AccountingDao accountingDao();

    public abstract SyncDao syncDao();

    public abstract TaskAssignmentDao taskAssignmentDao();

    public abstract QualityBatchDao qualityBatchDao();

    public abstract SupplierDao supplierDao();
    public abstract BatchTraceabilityDao batchTraceabilityDao();
    public abstract MasterTraceabilityDao masterTraceabilityDao();
    public abstract CertificationDao certificationDao();
    public abstract AuditDao auditDao();
    public abstract InspectionDao inspectionDao();
    public abstract VerificationDao verificationDao();
    public abstract DocumentDao documentDao();
    public abstract OrganicInputDao organicInputDao();
    public abstract EmployeeDao employeeDao();
    public abstract AttendanceDao attendanceDao();
    public abstract SupplierCommitmentDao supplierCommitmentDao();
    public abstract SupplierInspectionDao supplierInspectionDao();
    public abstract SupplierDisputeDao supplierDisputeDao();
    public abstract SupplierScoreSnapshotDao supplierScoreSnapshotDao();
    public abstract IntegrityScanRunDao integrityScanRunDao();
    public abstract IntegrityFindingDao integrityFindingDao();
    public abstract com.afrinuts.farmos.data.local.dao.PlantMachineDao plantMachineDao();
    public abstract StageRecordDao stageRecordDao();
    public abstract WarehouseDao warehouseDao();
    public abstract com.afrinuts.farmos.data.local.dao.WarehouseProcessingPickDao processingPickDao();

    private static volatile AppDatabase INSTANCE;

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    "afrinuts_farm_os.db"
                            )
                            .addMigrations(
                                    new Migration1To2(),
                                    new Migration2To3(),
                                    new Migration3To4(),
                                    new Migration4To5(),
                                    new Migration5To6(),
                                    new Migration6To7(),
                                    new Migration7To8(),
                                    new Migration8To9(),
                                    new Migration9To10(),
                                    new Migration10To11(),
                                    new Migration11To12(),
                                    new Migration12To13(),
                                    new Migration13To14(),
                                    new Migration14To15(),
                                    new Migration15To16(),
                                    new Migration16To17(),
                                    new Migration17To18(),
                                    new Migration18To19(),
                                    new Migration19To20(),
                                    new Migration20To21(),
                                    new Migration21To22(),
                                    new Migration22To23(),
                                    new Migration23To24(),
                                    new Migration24To25(),
                                    new Migration25To26(),
                                    new Migration26To27(),
                                    new Migration27To28(),
                                    new Migration28To29(),
                                    new Migration29To30(),
                                    new Migration30To31(),
                                    new Migration31To32(),
                                    new Migration32To33(),
                                    new Migration33To34(),
                                    new Migration34To35(),
                                    new Migration35To36(),
                                    new Migration36To37(),
                                    new Migration37To38(),
                                    new Migration38To39(),
                                    new Migration39To40(),
                                    new Migration40To41(),
                                    new Migration41To42(),
                                    new Migration42To43(),
                                    new Migration43To44(),
                                    new Migration44To45(),
                                    new Migration45To46(),
                                    new Migration46To47(),
                                    new Migration47To48(),
                                    new Migration48To49(),
                                    new Migration49To50(),
                                    new Migration50To51(),
                                    new Migration51To52(),
                                    new Migration52To53(),
                                    new Migration53To54(),
                                    new Migration54To55(),
                                    new Migration55To56(),
                                    new Migration56To57(),
                                    new Migration57To58(),
                                    new Migration58To59(),
                                    new Migration59To60(),
                                    new Migration60To61(),
                                    new Migration61To62(),
                                    new Migration62To63(),
                                    new Migration63To64(),
                                    new Migration64To65(),
                                    new Migration65To66(),
                                    new Migration66To67(),
                                    new Migration67To68(), new Migration68To69(), new Migration69To70(), new Migration70To71(), new Migration71To72(), new Migration72To73(), new Migration73To74(), new Migration74To75(), new Migration75To76(), new Migration76To77(), new Migration77To78(), new Migration78To79(), new Migration79To80(), new Migration80To81(), new Migration81To82(), new Migration82To83(), new Migration83To84(), new Migration84To85()

                            )
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
