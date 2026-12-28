package com.afrinuts.farmos.utils;

import com.google.gson.JsonObject;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SupplierLedgerPositionTest {
    private static final LocalDate TODAY=LocalDate.of(2026,12,28);
    private static long day(LocalDate date){return date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();}
    private static AccountingCore.Entry entry(String id,String source,long date,String reversesId,String ref,long debit,long credit){
        AccountingCore.Entry e=new AccountingCore.Entry();e.id=id;e.sourceKind=source;e.date=date;e.reversesId=reversesId;
        JsonObject l=new JsonObject();l.addProperty("code","401");l.addProperty("subledgerRef",ref);l.addProperty("debit",debit);l.addProperty("credit",credit);l.addProperty("lotRef","LOT-AB12");e.lines.add(l);return e;
    }
    private static SupplierLedgerPosition.Position corrected(long correction){
        AccountingCore.Entry original=entry("original","INTAKE",day(TODAY.minusDays(18)),"","supplier-1",0,500);
        AccountingCore.Entry reversal=entry("reversal","INTAKE_CORRECTION_REVERSAL",day(TODAY.minusDays(3)),"original","",500,0);
        AccountingCore.Entry replacement=entry("replacement","INTAKE_CORRECTION",day(TODAY.minusDays(3)),"","supplier-1",0,correction);
        return SupplierLedgerPosition.calculate(Arrays.asList(original,reversal,replacement),TODAY);
    }
    @Test public void sameAmountCorrectionCountsOnceInDetailAndAgeing(){
        SupplierLedgerPosition.Position p=corrected(500);
        assertEquals(500,p.balances.get("supplier-1").longValue());assertEquals(500,p.detailTotal());assertEquals(500,p.agedTotal());
    }
    @Test public void changedCorrectionUsesOnlyCorrectedAmount(){
        SupplierLedgerPosition.Position p=corrected(800);
        assertEquals(800,p.balances.get("supplier-1").longValue());assertEquals(800,p.agedTotal());
    }
    @Test public void legacyEmptyReferenceReversalResolvesThroughReversesId(){
        AccountingCore.Entry original=entry("prior","INTAKE",day(TODAY.minusDays(12)),"","supplier-legacy",0,900);
        AccountingCore.Entry legacy=entry("legacy-reversal","INTAKE_CORRECTION_REVERSAL",day(TODAY.minusDays(2)),"prior","",900,0);
        AccountingCore.Entry replacement=entry("new","INTAKE_CORRECTION",day(TODAY.minusDays(2)),"","supplier-legacy",0,900);
        SupplierLedgerPosition.Position p=SupplierLedgerPosition.calculate(Arrays.asList(original,legacy,replacement),TODAY);
        assertEquals(900,p.balances.get("supplier-legacy").longValue());assertFalse(p.balances.containsKey(SupplierLedgerPosition.UNRECORDED));assertEquals(900,p.agedTotal());
    }
    @Test public void unattributableReferenceRemainsVisibleAndBalancesWithControl(){
        AccountingCore.Entry missing=entry("no-origin","MANUAL",day(TODAY.minusDays(1)),"","",0,125);
        SupplierLedgerPosition.Position p=SupplierLedgerPosition.calculate(List.of(missing),TODAY);
        assertEquals(125,p.balances.get(SupplierLedgerPosition.UNRECORDED).longValue());assertEquals(125,p.detailTotal());assertEquals(125,p.agedTotal());
    }
    @Test public void mixedDatedUndatedAndUnattributableLinesReconcile(){
        AccountingCore.Entry dated=entry("dated","INTAKE",day(TODAY.minusDays(45)),"","a",0,300);
        AccountingCore.Entry undated=entry("undated","MANUAL",0,"","b",0,200);
        AccountingCore.Entry unknown=entry("unknown","INTAKE",day(TODAY.minusDays(1)),"","",0,75);
        SupplierLedgerPosition.Position p=SupplierLedgerPosition.calculate(Arrays.asList(dated,undated,unknown),TODAY);
        assertEquals(575,p.detailTotal());assertEquals(p.detailTotal(),p.agedTotal());assertEquals(200,p.undated);assertEquals(300,p.buckets[1]);assertEquals(75,p.buckets[0]);
    }
}
