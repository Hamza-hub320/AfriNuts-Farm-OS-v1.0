package com.afrinuts.farmos.ui.finance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.google.gson.JsonArray;
import org.junit.Test;

public class ExpenseApprovalRouteTest {
    private ExpenseApprovalRoute.Route route(long amount,boolean noReceipt,String category,boolean verified){
        return ExpenseApprovalRoute.classify(amount,noReceipt,true,verified,category,false,new JsonArray());
    }
    @Test public void boundariesAndEvidenceExplainTheRoute(){
        assertEquals(ExpenseApprovalRoute.Kind.AUTO,route(50000,false,"FUEL_LUBRICANTS",true).kind);
        assertEquals(ExpenseApprovalRoute.Kind.NO_RECEIPT,route(50000,true,"FUEL_LUBRICANTS",true).kind);
        assertTrue(route(50000,true,"FUEL_LUBRICANTS",true).copy.contains("never auto-approved"));
        assertEquals(ExpenseApprovalRoute.Kind.SINGLE,route(50001,false,"FUEL_LUBRICANTS",true).kind);
        assertEquals(ExpenseApprovalRoute.Kind.SINGLE,route(500000,false,"FUEL_LUBRICANTS",true).kind);
        assertEquals(ExpenseApprovalRoute.Kind.DUAL,route(500001,false,"FUEL_LUBRICANTS",true).kind);
        assertEquals(ExpenseApprovalRoute.Kind.EXCLUDED_CATEGORY,route(45000,false,"OTHER",true).kind);
        assertEquals(ExpenseApprovalRoute.Kind.RECEIPT_PENDING,route(40000,false,"FUEL_LUBRICANTS",false).kind);
        assertFalse(route(50001,false,"FUEL_LUBRICANTS",true).automatic);
    }

    @Test public void preMarkerVerifiedExpenseNamesChiefDecisionInsteadOfPromisingAutoApproval(){
        ExpenseRecordEntity expense = new ExpenseRecordEntity();
        expense.amountTtc = 40000;
        expense.noReceiptDeclared = false;
        expense.attachmentRefsJson = "[{\"path\":\"farms/1/expense_attachments/e1/receipt.pdf\"}]";
        expense.categoryKey = "FARM_INPUTS";
        expense.autoApprovalRuleVersion = "";
        ExpenseApprovalRoute.Route result = ExpenseApprovalRoute.forExpense(expense, true, new JsonArray());
        assertEquals(ExpenseApprovalRoute.Kind.SINGLE, result.kind);
        assertTrue(result.copy.contains("one chief must decide"));
    }
}
