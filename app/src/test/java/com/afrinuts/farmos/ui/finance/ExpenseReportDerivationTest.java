package com.afrinuts.farmos.ui.finance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.afrinuts.farmos.data.local.dao.AccountingDao;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class ExpenseReportDerivationTest {
    private static final long FARM = 7;
    private static final YearMonth DECEMBER = YearMonth.of(2026, 12);
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 1);

    @Test public void decemberAllocationIncludesLotOnceAndBalances() {
        List<ExpenseRecordEntity> expenses = Arrays.asList(
                expense("lot", "Transport to buyer", 300_000, "LOT", "LOT-B3529C"),
                expense("inspection", "Inspection", 75_000, "NONE", ""),
                expense("farm", "Farm inputs", 40_000, "NONE", ""),
                expense("fuel", "Fuel", 25_000, "NONE", ""),
                expense("labour", "Casual labour", 10_000, "NONE", ""));
        ExpenseReportDerivation.Report r = build(expenses, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        assertEquals(450_000, r.approved);
        assertEquals(450_000, r.unpaid);
        assertEquals(1, r.lotRows.size());
        assertEquals(300_000, r.lotRows.get(0).approved);
        assertEquals(2, r.allocationRows.size());
        assertEquals(450_000, sum(r.allocationRows));
        assertEquals(300_000, allocation(r, "LOT").approved);
        assertEquals(150_000, allocation(r, "NONE").approved);
    }

    @Test public void dualApprovalIsOnePairAndAmountIsCountedOnce() {
        ExpenseRecordEntity e = expense("dual", "Transport", 90_000, "NONE", "");
        e.approvalsJson = "[{\"capacity\":\"CEO\"},{\"capacity\":\"CFO\"}]";
        ExpenseReportDerivation.Report r = build(Collections.singletonList(e), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        assertEquals(1, r.pairRows.size());
        assertEquals(90_000, r.pairRows.get(0).approved);
        assertTrue(r.pairRows.get(0).name.contains("CEO + CFO"));
        assertEquals(r.approved, sum(r.pairRows));
    }

    @Test public void supplierPaidIsPaymentPeriodScopedAndUnpaidRemainsAllOutstanding() {
        ExpenseRecordEntity e = expense("nov", "Transport", 80_000, "NONE", "");
        e.incurredDate = "2026-11-20";
        ExpensePaymentEntity payment = new ExpensePaymentEntity();
        payment.id = "payment"; payment.expenseId = e.id; payment.amount = 80_000; payment.valueDate = "2027-01-02";
        ExpenseReportDerivation.Report r = build(Collections.singletonList(e), Collections.singletonList(payment), Collections.emptyList(), Collections.emptyList());
        assertEquals(0, r.supplierRows.get(0).paid);
        assertEquals(0, r.supplierRows.get(0).approved);
        assertEquals(0, r.supplierRows.get(0).unpaid);
    }

    @Test public void overdueActiveTemplateIsIncludedAndPausedTemplateIsNot() {
        RecurringTemplateEntity overdue = template("overdue", "2026-12-15", "ACTIVE");
        RecurringTemplateEntity paused = template("paused", "2026-12-20", "PAUSED");
        RecurringTemplateEntity upcoming = template("upcoming", "2027-01-20", "ACTIVE");
        ExpenseReportDerivation.Report r = build(Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Arrays.asList(overdue, paused, upcoming));
        assertEquals(1, r.overdueCommitments.size());
        assertEquals("overdue", r.overdueCommitments.get(0).id);
        assertEquals(12_000, r.overdueGuide);
        assertEquals(1, r.commitment30.size());
        assertEquals("upcoming", r.commitment30.get(0).id);
    }

    @Test public void otherWaitingAndSimAreExcludedAndReviewedAutoApprovalIsClosed() {
        ExpenseCategoryEntity other = category("OTHER", "Other", "699");
        ExpenseRecordEntity waiting = expense("other-wait", "Other", 12_000, "NONE", "");
        waiting.categoryKey = "OTHER"; waiting.state = "SUBMITTED";
        ExpenseRecordEntity sim = expense("sim", "Transport", 400_000, "LOT", "SIM-LOT"); sim.simulation = true;
        ExpenseRecordEntity reviewed = expense("reviewed", "Farm inputs", 40_000, "NONE", ""); reviewed.autoApproved = true; reviewed.autoReviewReviewedAt = 100;
        ExpenseReportDerivation.Report r = build(Arrays.asList(waiting, sim, reviewed), Collections.emptyList(), Collections.singletonList(other), Collections.emptyList());
        assertEquals(40_000, r.approved);
        assertEquals(1, r.otherRows.size());
        assertEquals(1, r.otherWaiting);
        assertEquals(12_000, r.otherRows.get(0).expense.amountTtc);
        assertTrue(r.autoReview.isEmpty());
        assertEquals(1, r.simCount);
    }

    @Test public void ageingBoundariesAreInclusiveAtThirtySixtyAndNinety() {
        assertEquals(0, ExpenseReportDerivation.ageBucket(0));
        assertEquals(1, ExpenseReportDerivation.ageBucket(1));
        assertEquals(1, ExpenseReportDerivation.ageBucket(30));
        assertEquals(2, ExpenseReportDerivation.ageBucket(31));
        assertEquals(2, ExpenseReportDerivation.ageBucket(60));
        assertEquals(3, ExpenseReportDerivation.ageBucket(61));
        assertEquals(3, ExpenseReportDerivation.ageBucket(90));
        assertEquals(4, ExpenseReportDerivation.ageBucket(91));
    }

    @Test public void assetsAndRecoverableVatAreNamedOutsideClassSixAndMissingJournalIsNamed() {
        ExpenseRecordEntity asset = expense("asset", "Equipment", 75_000, "NONE", "");
        asset.capitalTreatment = "ASSET"; asset.amountHt = 70_000; asset.vatAmount = 5_000;
        ExpenseRecordEntity ordinary = expense("ordinary", "Transport", 300_000, "NONE", "");
        ExpenseReportDerivation.Report r = build(Arrays.asList(asset, ordinary), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        assertEquals(375_000, r.approved);
        assertEquals(70_000, r.capAsset);
        assertEquals(5_000, r.recoverableVat);
        assertEquals(300_000, r.ledgerExpected);
        assertEquals(1, r.missingJournal.size());
        assertEquals("ordinary", r.missingJournal.get(0).id);
    }

    private static ExpenseReportDerivation.Report build(List<ExpenseRecordEntity> expenses, List<ExpensePaymentEntity> payments,
            List<ExpenseCategoryEntity> categories, List<RecurringTemplateEntity> templates) {
        AccountingDao accounting = mock(AccountingDao.class);
        when(accounting.entries(FARM)).thenReturn(Collections.emptyList());
        return ExpenseReportDerivation.build(DECEMBER, TODAY, expenses, payments, categories, templates, accounting, FARM);
    }
    private static ExpenseRecordEntity expense(String id,String category,long amount,String allocation,String lot) {
        ExpenseRecordEntity e = new ExpenseRecordEntity();e.id=id;e.farmId=FARM;e.reference="EXP-"+id;e.categoryKey=category;e.accountCode="612";e.payeeName="Bakary Camara";e.supplierId="supplier";e.amountTtc=amount;e.amountHt=amount;e.incurredDate="2026-12-30";e.dueDate="2027-01-31";e.state="APPROVED";e.allocationKind=allocation;e.allocationLotRef=lot;e.recorderCapacity="COMMERCIAL_DIRECTOR";e.approvalsJson="[{\"capacity\":\"CEO\"}]";return e;
    }
    private static ExpenseCategoryEntity category(String key,String name,String account) {ExpenseCategoryEntity c=new ExpenseCategoryEntity();c.key=key;c.name=name;c.accountCode=account;return c;}
    private static RecurringTemplateEntity template(String id,String due,String status) {RecurringTemplateEntity t=new RecurringTemplateEntity();t.id=id;t.status=status;t.firstDueDate=due;t.nextDueDate=due;t.frequency="Monthly";t.guideAmount=12_000;t.recorderCapacity="FARM_DIRECTOR";return t;}
    private static long sum(List<ExpenseReportDerivation.Summary> rows){long n=0;for(ExpenseReportDerivation.Summary row:rows)n+=row.approved;return n;}
    private static ExpenseReportDerivation.Summary allocation(ExpenseReportDerivation.Report r,String kind){for(ExpenseReportDerivation.Summary row:r.allocationRows)if(row.key.startsWith(kind+"|"))return row;throw new AssertionError("Missing allocation "+kind);}
}
