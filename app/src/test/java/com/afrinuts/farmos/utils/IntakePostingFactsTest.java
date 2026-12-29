package com.afrinuts.farmos.utils;

import static org.junit.Assert.*;
import com.google.gson.JsonObject;
import org.junit.Test;

public class IntakePostingFactsTest {
    private static final long AMOUNT=3_000_000;
    private static IntakePostingFacts facts(double weight,long price,String supplier,String narration) {
        return new IntakePostingFacts("LOT-27EAE8","PREMIUM",weight,price,Math.round(weight*price),supplier,
                "Coopérative Agricole de Madinani",narration);
    }
    private static AccountingCore.Entry entry(IntakePostingFacts facts,String sourceId,String narration) {
        AccountingCore.Entry e=new AccountingCore.Entry();e.id="entry";e.sourceId=sourceId;e.sourceKind="INTAKE";e.total=facts.amount;e.narration=narration;
        JsonObject debit=new JsonObject();debit.addProperty("code","311");debit.addProperty("lotRef",facts.lot);debit.addProperty("debit",facts.amount);debit.addProperty("credit",0);e.lines.add(debit);
        JsonObject credit=new JsonObject();credit.addProperty("code","401");credit.addProperty("lotRef",facts.lot);credit.addProperty("subledgerRef",facts.supplierRef);credit.addProperty("debit",0);credit.addProperty("credit",facts.amount);e.lines.add(credit);return e;
    }
    @Test public void exactFactsIgnoreLaterBatchUpdatedAtAndMatchSupplierNarration() {
        String narration="Intake accepted — LOT-27EAE8 · PREMIUM · KOR 280 g/kg · 6000 kg × 500 FCFA/kg · supplier Coopérative Agricole de Madinani";
        IntakePostingFacts facts=facts(6000,500,"14",narration);
        AccountingCore.Entry existing=entry(facts,"INTAKE:42:"+facts.versionKey(),narration);
        assertTrue("same amount, grade, weight, price and supplier is the same intake",facts.matches(existing));
        assertEquals(facts.versionKey(),facts(6000,500,"14",narration).versionKey());
    }
    @Test public void legacySupplierlessNarrationDedupesOnlyWhenLedgerFactsMatch() {
        String full="Intake accepted — LOT-27EAE8 · PREMIUM · KOR 280 g/kg · 6000 kg × 500 FCFA/kg · supplier Coopérative Agricole de Madinani";
        String old="Intake accepted — LOT-27EAE8 · PREMIUM · KOR 280 g/kg · 6000 kg × 500 FCFA/kg";
        IntakePostingFacts facts=facts(6000,500,"14",full);
        assertTrue(facts.matches(entry(facts,"INTAKE:42",old)));
        assertFalse(facts(6000,500,"15",full).matches(entry(facts,"INTAKE:42",old)));
    }
    @Test public void olderCashewAcceptedNarrationStillRecognizesTheSameLotFacts() {
        String legacy="Cashew accepted — LOT-27EAE8 · PREMIUM · 6000 kg × 500 FCFA/kg · supplier Coopérative Agricole de Madinani";
        IntakePostingFacts facts=facts(6000,500,"14",legacy);
        assertTrue(facts.matches(entry(facts,"INTAKE:42",legacy)));
    }
    @Test public void materialFactChangesProduceDifferentStableKeys() {
        IntakePostingFacts first=facts(6000,500,"14","first");
        assertNotEquals(first.versionKey(),facts(6000,480,"14","second").versionKey());
        assertNotEquals(first.versionKey(),facts(6001,500,"14","second").versionKey());
        assertNotEquals(first.versionKey(),facts(6000,500,"15","second").versionKey());
        assertEquals(AMOUNT,first.amount);
    }
}
