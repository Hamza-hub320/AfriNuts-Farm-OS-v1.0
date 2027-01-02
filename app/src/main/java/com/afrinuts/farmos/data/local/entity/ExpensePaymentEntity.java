package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** Shared expense/supplier payment machinery; money is always integer FCFA. */
@Entity(tableName = "expense_payments", indices = {
        @Index(value = {"farmId", "expenseId"}),
        @Index(value = {"farmId", "supplierId"})
})
public class ExpensePaymentEntity {
    @PrimaryKey @NonNull public String id = "";
    public long farmId;
    @NonNull public String expenseId = "";
    @androidx.room.Ignore @NonNull public String expenseRecorderUid = "";
    @NonNull public String supplierId = "";
    @NonNull public String payeeName = "";
    @NonNull public String kind = "EXPENSE_PAYMENT";
    public long amount;
    @NonNull public String method = "BANK";
    @NonNull public String accountCode = "521";
    @NonNull public String reference = "";
    @NonNull public String valueDate = "";
    @NonNull public String attachmentRefsJson = "[]";
    @NonNull public String recordedByUid = "";
    @NonNull public String recordedByCapacity = "";
    @NonNull public String journalEntryId = "";
    @NonNull public String reversalOfId = "";
    public boolean simulation;
    public long createdAt;
    public long updatedAt;
    public boolean synced;
}
