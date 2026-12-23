package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.RevenueEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.google.gson.JsonObject;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Read-only sale data for document formatting. Never persisted as a revenue record. */
public final class SaleInvoiceDocument {
    private SaleInvoiceDocument() {}
    public static RevenueEntity loadOnWorker(String batchNumber,long farmId) throws Exception {
        CountDownLatch ready=new CountDownLatch(1);
        JsonObject[] result=new JsonObject[1];
        String[] error=new String[1];
        new PortalApiClient().saleInvoiceForBatch(batchNumber,new PortalApiClient.FinanceCallback(){
            public void onSuccess(JsonObject response){result[0]=response;ready.countDown();}
            public void onError(String message){error[0]=message;ready.countDown();}
        });
        if(!ready.await(35,TimeUnit.SECONDS))throw new IllegalStateException("Could not load sale invoice. Please retry.");
        if(error[0]!=null)throw new IllegalStateException(error[0]);
        if(result[0]==null || !result[0].has("offer") || result[0].get("offer").isJsonNull())return null;
        JsonObject offer=result[0].getAsJsonObject("offer");
        String number=FinanceState.str(offer,"invoiceNumber");
        if(number.isEmpty())return null;
        RevenueEntity display=new RevenueEntity(farmId,null,null,System.currentTimeMillis(),
            offer.get("totalWeightKg").getAsDouble(),offer.get("pricePerKgFcfa").getAsDouble(),
            FinanceState.str(offer,"buyerName"),null,null);
        display.setTotalAmount(offer.get("totalFcfa").getAsDouble());
        display.setInvoiceNumber(number);
        return display;
    }
}
