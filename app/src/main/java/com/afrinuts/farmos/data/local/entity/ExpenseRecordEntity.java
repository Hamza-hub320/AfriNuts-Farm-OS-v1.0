package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** Ledger-backed expense lifecycle record. All FCFA fields are integer cents/whole FCFA. */
@Entity(tableName = "expense_records_v2", indices = {
        @Index(value = {"farmId", "state"}),
        @Index(value = {"farmId", "recorderUid"}),
        @Index(value = {"farmId", "reference"})
})
public class ExpenseRecordEntity {
    @PrimaryKey @NonNull public String id = "";
    public long farmId;
    @NonNull public String reference = "";
    @NonNull public String categoryKey = "";
    @NonNull public String accountCode = "";
    @NonNull public String supplierId = "";
    @NonNull public String payeeName = "";
    public long amountHt;
    public long vatAmount;
    public long amountTtc;
    @NonNull public String capitalTreatment = "EXPENSE";
    @NonNull public String currency = "XOF";
    public long originalAmount;
    public long exchangeRateMicros;
    @NonNull public String incurredDate = "";
    @NonNull public String dueDate = "";
    @NonNull public String description = "";
    @NonNull public String attachmentRefsJson = "[]";
    public boolean noReceiptDeclared;
    public boolean payOnApproval;
    @NonNull public String paymentMethod = "BANK";
    @NonNull public String paymentReference = "";
    @NonNull public String paymentValueDate = "";
    @NonNull public String allocationKind = "NONE";
    @NonNull public String allocationLotRef = "";
    @NonNull public String allocationBlockId = "";
    @NonNull public String allocationProgramme = "";
    @NonNull public String allocationSplitsJson = "[]";
    @NonNull public String state = "DRAFT";
    @NonNull public String recorderUid = "";
    @NonNull public String recorderCapacity = "";
    public long submittedAt;
    @NonNull public String approvalsJson = "[]";
    public boolean autoApproved;
    @NonNull public String autoApprovalRuleVersion = "";
    public long autoReviewReviewedAt;
    @NonNull public String autoReviewReviewedBy = "";
    @NonNull public String rejectionReason = "";
    @NonNull public String returnNote = "";
    @NonNull public String journalEntryId = "";
    @NonNull public String reversalOfId = "";
    @NonNull public String reversedById = "";
    @NonNull public String correctionOfId = "";
    @NonNull public String historyJson = "[]";
    @NonNull public String reversalReason = "";
    @NonNull public String reversedByUid = "";
    public long reversedAt;
    public boolean simulation;
    @NonNull public String recurringTemplateId = "";
    @NonNull public String capitalAssetId = "";
    public long createdAt;
    public long updatedAt;
    public boolean synced;
}
