package com.afrinuts.farmos.data.sync;

import static org.junit.Assert.*;

import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import org.junit.Test;

public class ExpenseRecordReconcilerTest {
    @Test public void failedSubmittedLocalAdoptsApprovedRemoteEvenWhenLocalTimestampIsNewer() {
        ExpenseRecordEntity local = record("SUBMITTED", 200, "[]");
        ExpenseRecordEntity remote = record("APPROVED", 100, "[]");
        assertTrue(ExpenseRecordReconciler.serverAdvanced(local, remote));
        assertEquals("APPROVED", ExpenseRecordReconciler.adopt(local, remote).state);
    }

    @Test public void returnedAndRejectedRemoteStatesAdvanceSubmittedLocal() {
        assertTrue(ExpenseRecordReconciler.serverAdvanced(record("SUBMITTED", 10, "[]"), record("RETURNED", 9, "[]")));
        assertTrue(ExpenseRecordReconciler.serverAdvanced(record("SUBMITTED", 10, "[]"), record("REJECTED", 9, "[]")));
    }

    @Test public void sameStateIsStillArbitratedByTimestampOutsideTheLifecycleHelper() {
        assertFalse(ExpenseRecordReconciler.serverAdvanced(record("SUBMITTED", 10, "[]"), record("SUBMITTED", 11, "[]")));
    }

    @Test public void staleReturnDoesNotOverwriteLocalResubmission(){
        ExpenseRecordEntity local=record("SUBMITTED",300,"[{\"id\":\"returned\",\"type\":\"RETURNED\",\"at\":100},{\"id\":\"resubmit\",\"type\":\"RESUBMITTED\",\"at\":300}]");local.submittedAt=300;
        ExpenseRecordEntity remote=record("RETURNED",200,"[{\"id\":\"returned\",\"type\":\"RETURNED\",\"at\":100}]");
        assertFalse(ExpenseRecordReconciler.serverAdvanced(local,remote));
    }

    @Test public void adoptionUnionsHistoryAndKeepsLocalPathForSameReceipt() {
        ExpenseRecordEntity local = record("SUBMITTED", 20, "[{\"id\":\"local-receipt\",\"type\":\"RECEIPT_ATTACHED\"}]");
        local.attachmentRefsJson = "[{\"storageId\":\"same-id\",\"name\":\"receipt.pdf\",\"localPath\":\"/device/receipt.pdf\"}]";
        ExpenseRecordEntity remote = record("APPROVED", 10, "[{\"id\":\"server-approved\",\"type\":\"APPROVED\"}]");
        remote.attachmentRefsJson = "[{\"path\":\"farms/1/expense_attachments/expense-1/same-id-receipt.pdf\",\"storageId\":\"same-id\",\"name\":\"receipt.pdf\",\"uploadedAt\":5}]";
        remote.synced = true;
        ExpenseRecordEntity adopted = ExpenseRecordReconciler.adopt(local, remote);
        assertTrue(adopted.historyJson.contains("local-receipt"));
        assertTrue(adopted.historyJson.contains("server-approved"));
        assertTrue(adopted.attachmentRefsJson.contains("/device/receipt.pdf"));
        assertTrue(adopted.synced);
    }

    private static ExpenseRecordEntity record(String state, long updatedAt, String history) {
        ExpenseRecordEntity entity = new ExpenseRecordEntity();
        entity.id = "expense-1";
        entity.farmId = 1;
        entity.state = state;
        entity.updatedAt = updatedAt;
        entity.historyJson = history;
        return entity;
    }
}
