package com.afrinuts.farmos.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class FinanceStateTest {
    @Test public void roundsUpfrontAndDerivesStates() {
        assertEquals(1700000,FinanceState.upfront(3400000,50));
        assertEquals(51,FinanceState.upfront(101,50));
        assertEquals("INVOICED",FinanceState.state(true,false,false,1000000,3400000,1700000));
        assertEquals("UPFRONT_RECEIVED",FinanceState.state(true,false,false,1700000,3400000,1700000));
        assertEquals("DELIVERED",FinanceState.state(true,true,true,1700000,3400000,1700000));
        assertEquals("BALANCE_RECEIVED",FinanceState.state(true,true,true,3400000,3400000,1700000));
        assertEquals("BALANCE_RECEIVED",FinanceState.state(true,false,false,3400000,3400000,1700000));
    }
    @Test public void reversalRemovesOnlyLinkedReceipt() {
        JsonArray events=new JsonArray();
        JsonObject receipt=new JsonObject();receipt.addProperty("id","r");receipt.addProperty("kind","RECEIPT");receipt.addProperty("amountFcfa",100);
        JsonObject reversal=new JsonObject();reversal.addProperty("kind","RECEIPT_REVERSAL");reversal.addProperty("reversesId","r");
        events.add(receipt);assertEquals(100,FinanceState.received(events));events.add(reversal);assertEquals(0,FinanceState.received(events));
    }
    @org.junit.Test public void attentionTracksOperationalShortfallRegardlessOfSimulation() {
        org.junit.Assert.assertTrue(FinanceState.dispatchNeedsAttention(true,1500000,0,0,false));
        org.junit.Assert.assertTrue(FinanceState.dispatchNeedsAttention(true,1500000,1000000,0,false));
        org.junit.Assert.assertFalse(FinanceState.dispatchNeedsAttention(true,1500000,1500000,0,false));
        org.junit.Assert.assertFalse(FinanceState.dispatchNeedsAttention(true,1500000,0,0,true));
        org.junit.Assert.assertFalse(FinanceState.dispatchNeedsAttention(false,1500000,0,0,false));
    }
}
