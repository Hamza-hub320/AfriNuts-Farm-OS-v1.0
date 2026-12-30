package com.afrinuts.farmos.data.local.database;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Adds the ledger-backed expense and shared payment tables. Legacy expenses stay untouched. */
public final class Migration79To80 extends Migration {
    public Migration79To80() { super(79, 80); }
    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS expense_records_v2 (id TEXT NOT NULL, farmId INTEGER NOT NULL, reference TEXT NOT NULL, categoryKey TEXT NOT NULL, accountCode TEXT NOT NULL, supplierId TEXT NOT NULL, payeeName TEXT NOT NULL, amountHt INTEGER NOT NULL, vatAmount INTEGER NOT NULL, amountTtc INTEGER NOT NULL, currency TEXT NOT NULL, originalAmount INTEGER NOT NULL, exchangeRateMicros INTEGER NOT NULL, incurredDate TEXT NOT NULL, dueDate TEXT NOT NULL, description TEXT NOT NULL, attachmentRefsJson TEXT NOT NULL, noReceiptDeclared INTEGER NOT NULL, allocationKind TEXT NOT NULL, allocationLotRef TEXT NOT NULL, allocationBlockId TEXT NOT NULL, allocationProgramme TEXT NOT NULL, allocationSplitsJson TEXT NOT NULL, state TEXT NOT NULL, recorderUid TEXT NOT NULL, recorderCapacity TEXT NOT NULL, submittedAt INTEGER NOT NULL, approvalsJson TEXT NOT NULL, autoApproved INTEGER NOT NULL, autoReviewReviewedAt INTEGER NOT NULL, autoReviewReviewedBy TEXT NOT NULL, rejectionReason TEXT NOT NULL, returnNote TEXT NOT NULL, journalEntryId TEXT NOT NULL, reversalOfId TEXT NOT NULL, reversedById TEXT NOT NULL, simulation INTEGER NOT NULL, recurringTemplateId TEXT NOT NULL, capitalAssetId TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, synced INTEGER NOT NULL, PRIMARY KEY(id))");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_expense_records_v2_farmId_state ON expense_records_v2(farmId,state)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_expense_records_v2_farmId_recorderUid ON expense_records_v2(farmId,recorderUid)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_expense_records_v2_farmId_reference ON expense_records_v2(farmId,reference)");
        db.execSQL("CREATE TABLE IF NOT EXISTS expense_payments (id TEXT NOT NULL, farmId INTEGER NOT NULL, expenseId TEXT NOT NULL, supplierId TEXT NOT NULL, payeeName TEXT NOT NULL, kind TEXT NOT NULL, amount INTEGER NOT NULL, method TEXT NOT NULL, accountCode TEXT NOT NULL, reference TEXT NOT NULL, valueDate TEXT NOT NULL, attachmentRefsJson TEXT NOT NULL, recordedByUid TEXT NOT NULL, recordedByCapacity TEXT NOT NULL, journalEntryId TEXT NOT NULL, reversalOfId TEXT NOT NULL, simulation INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, synced INTEGER NOT NULL, PRIMARY KEY(id))");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_expense_payments_farmId_expenseId ON expense_payments(farmId,expenseId)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_expense_payments_farmId_supplierId ON expense_payments(farmId,supplierId)");
        db.execSQL("CREATE TABLE IF NOT EXISTS expense_categories (key TEXT NOT NULL, farmId INTEGER NOT NULL, name TEXT NOT NULL, accountCode TEXT NOT NULL, evidenceRequired INTEGER NOT NULL, lotAllocatable INTEGER NOT NULL, active INTEGER NOT NULL, sortOrder INTEGER NOT NULL, recorderScopesJson TEXT NOT NULL, hasPostedExpenses INTEGER NOT NULL, PRIMARY KEY(farmId,key))");
    }
}
