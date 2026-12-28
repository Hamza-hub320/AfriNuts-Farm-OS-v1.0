package com.afrinuts.farmos.utils;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AccountingAttentionPolicyTest {
    @Test public void deduplicatesByKindAndLotReference(){
        List<AccountingAttentionPolicy.Finding> findings=new ArrayList<>();
        AccountingAttentionPolicy.add(findings,"DISPATCH_COST","AFN-CONV-427B72","missing cost",0,false);
        AccountingAttentionPolicy.add(findings,"DISPATCH_COST","AFN-CONV-427B72","missing cost again",0,false);
        AccountingAttentionPolicy.add(findings,"DISPATCH_DETAILS","AFN-CONV-427B72","no lot details",0,false);
        assertEquals(2,findings.size());assertEquals("missing cost",findings.get(0).reason);
    }
    @Test public void statementDifferencesAreComputedFromLedgerFiguresWithoutScreenVisit(){
        List<AccountingAttentionPolicy.Finding> findings=AccountingAttentionPolicy.statementDifferences(100,90,500,450,"January 2027");
        assertEquals(2,findings.size());assertEquals("TRIAL_DIFFERENCE",findings.get(0).kind);assertEquals("BALANCE_DIFFERENCE",findings.get(1).kind);
        assertTrue(findings.get(0).reason.contains("10 FCFA"));assertTrue(findings.get(1).reason.contains("50 FCFA"));
    }
    @Test public void simFindingsAreExcludedFromAttentionCount(){
        List<AccountingAttentionPolicy.Finding> findings=new ArrayList<>();AccountingAttentionPolicy.add(findings,"DISPATCH_COST","SIM-1","missing cost",0,true);AccountingAttentionPolicy.add(findings,"DISPATCH_COST","LOT-1","missing cost",0,false);
        assertEquals(1,AccountingAttentionPolicy.counted(findings));
    }
    @Test public void statementFindingsSortBeforeLotFindings(){
        List<AccountingAttentionPolicy.Finding> findings=new ArrayList<>();AccountingAttentionPolicy.add(findings,"INTAKE_COST","AFN-LOT-B","intake",0,false);AccountingAttentionPolicy.add(findings,"DISPATCH_COST","AFN-LOT-Z","dispatch",0,false);findings.addAll(AccountingAttentionPolicy.statementDifferences(2,1,3,2,"January 2027"));
        assertTrue(AccountingAttentionPolicy.ordered(findings).get(0).kind.endsWith("DIFFERENCE"));assertEquals("DISPATCH_COST",AccountingAttentionPolicy.ordered(findings).get(2).kind);
    }
}
