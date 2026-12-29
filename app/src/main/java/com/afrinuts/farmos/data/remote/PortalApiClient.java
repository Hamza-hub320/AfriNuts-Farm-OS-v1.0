package com.afrinuts.farmos.data.remote;

import com.google.firebase.auth.FirebaseAuth;
import androidx.annotation.Nullable;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import okhttp3.OkHttpClient;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import retrofit2.http.Body;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.Url;

/** Calls the portal's authenticated admin actions used by Set Export. */
public class PortalApiClient {

    private static final String FUNCTION_URL =
            "https://www.afrinutsexport.com/.netlify/functions/buyerPortal";
    private static final String WORKFORCE_FUNCTION_URL =
            "https://www.afrinutsexport.com/.netlify/functions/workforceData";
    private static final String RETROFIT_BASE_URL = "https://www.afrinutsexport.com/";
    private static final PortalService SERVICE = new Retrofit.Builder()
            .baseUrl(RETROFIT_BASE_URL)
            .client(new OkHttpClient.Builder().build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(PortalService.class);

    public interface ResolveBuyerCallback {
        void onSuccess(String buyerId, boolean created);
        void onError(String message);
    }

    public interface AssignBatchesCallback {
        void onSuccess(String pendingId);
        void onError(String message);
    }

    public static class AcceptedOffer {
        public final String buyerName;
        public final String buyerEmail;
        public final String buyerId;
        public final String pricePerKgFcfa;
        public final String paymentTerms;
        public final String companyName;
        public final String contactPerson;
        public final String destination;
        public final String saleState;
        public final boolean approved;
        public final boolean pendingAssignment;
        public final boolean saleOffered;
        public final boolean upfrontWaived;
        public final String invoiceNumber;
        public final long approvedAt;
        public final long expectedUpfront;
        public final long receivedUpfront;
        public final long dispatchedAt;
        public final long receivedAt;
        public final long deliveredAt;
        public final String verificationCode;

        public AcceptedOffer(
                String buyerName,
                String buyerEmail,
                String buyerId,
                String pricePerKgFcfa,
                String paymentTerms,
                String companyName,
                String contactPerson,
                String destination,
                String saleState,
                boolean approved,
                boolean pendingAssignment,
                boolean saleOffered,
                boolean upfrontWaived,
                String invoiceNumber,
                long approvedAt,
                long expectedUpfront,
                long receivedUpfront,
                long dispatchedAt,
                long receivedAt,
                long deliveredAt,
                String verificationCode
        ) {
            this.buyerName = buyerName;
            this.buyerEmail = buyerEmail;
            this.buyerId = buyerId;
            this.pricePerKgFcfa = pricePerKgFcfa;
            this.paymentTerms = paymentTerms;
            this.companyName = companyName;
            this.contactPerson = contactPerson;
            this.destination = destination;
            this.saleState = saleState;
            this.approved = approved;
            this.pendingAssignment = pendingAssignment;
            this.saleOffered = saleOffered;
            this.upfrontWaived = upfrontWaived;
            this.invoiceNumber = invoiceNumber;
            this.approvedAt = approvedAt;
            this.expectedUpfront = expectedUpfront;
            this.receivedUpfront = receivedUpfront;
            this.dispatchedAt = dispatchedAt;
            this.receivedAt = receivedAt;
            this.deliveredAt = deliveredAt;
            this.verificationCode = verificationCode;
        }
    }

    public interface AcceptedOfferCallback {
        void onSuccess(AcceptedOffer offer);
        void onError(String message);
    }

    public static class SaleOfferBatch {
        public final String batchId;
        public final String buyerId;
        public final String offerReference;
        public String saleId;
        public final String productType;
        public final double saleWeightKg;
        public final String buyerName;
        public final String status;
        public final double pricePerKgFcfa;
        public final String saleState;
        public final boolean saleStateAvailable;
        public final boolean approved;
        public final boolean upfrontWaived;
        public final long expectedUpfront;
        public final long receivedUpfront;
        public final long dispatchedAt;
        public final long deliveredAt;

        SaleOfferBatch(String batchId, String buyerId, String offerReference, String productType, double saleWeightKg,
                       String buyerName, String status, double pricePerKgFcfa) {
            this(batchId, buyerId, offerReference, productType, saleWeightKg, buyerName, status,
                    pricePerKgFcfa, null, false, false, false, 0, 0, 0, 0);
        }

        SaleOfferBatch(String batchId, String buyerId, String offerReference, String productType, double saleWeightKg,
                       String buyerName, String status, double pricePerKgFcfa, String saleState,
                       boolean saleStateAvailable, boolean approved, boolean upfrontWaived,
                       long expectedUpfront, long receivedUpfront, long dispatchedAt, long deliveredAt) {
            this.batchId = batchId;
            this.buyerId = buyerId;
            this.offerReference = offerReference;
            this.saleId = offerReference;
            this.productType = productType;
            this.saleWeightKg = saleWeightKg;
            this.buyerName = buyerName;
            this.status = status;
            this.pricePerKgFcfa = pricePerKgFcfa;
            this.saleState = saleState;
            this.saleStateAvailable = saleStateAvailable;
            this.approved = approved;
            this.upfrontWaived = upfrontWaived;
            this.expectedUpfront = expectedUpfront;
            this.receivedUpfront = receivedUpfront;
            this.dispatchedAt = dispatchedAt;
            this.deliveredAt = deliveredAt;
        }
    }

    public interface SaleOffersCallback {
        void onSuccess(List<SaleOfferBatch> batches);
        void onError(String message);
    }

    public interface BatchAvailabilityCallback {
        void onSuccess(Map<String, Boolean> receivedByBatchNumber);
        void onError(String message);
    }

    public interface AddLeaveRequestCallback {
        void onSuccess(String leaveId, int workingDays);
        void onError(String message);
    }

    private interface ResponseCallback {
        void onSuccess(JsonObject body);
        void onError(String message);
    }

    private interface PortalService {
        @POST
        Call<JsonObject> post(
                @Url String url,
                @Header("Authorization") String authorization,
                @Body JsonObject body
        );
    }

    public void resolveBuyer(
            String email,
            String companyName,
            String contactPerson,
            ResolveBuyerCallback callback
    ) {
        JsonObject body = new JsonObject();
        body.addProperty("email", email);
        body.addProperty("companyName", companyName);
        body.addProperty("contactPerson", contactPerson);

        post(FUNCTION_URL, "admin_resolveBuyer", body, new ResponseCallback() {
            @Override
            public void onSuccess(JsonObject response) {
                String buyerId = stringValue(response, "buyerId");
                if (buyerId == null) {
                    callback.onError("The portal did not return a buyer ID.");
                    return;
                }
                callback.onSuccess(buyerId, response.has("created") && response.get("created").getAsBoolean());
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    public void assignBatches(
            String buyerId,
            List<String> batchIds,
            String mode,
            String kind,
            AssignBatchesCallback callback
    ) {
        JsonObject body = new JsonObject();
        body.addProperty("buyerId", buyerId);
        body.addProperty("mode", mode);
        body.addProperty("kind", kind);
        JsonArray ids = new JsonArray();
        for (String batchId : batchIds) ids.add(batchId);
        body.add("batchIds", ids);

        post(FUNCTION_URL, "admin_assignBatches", body, new ResponseCallback() {
            @Override
            public void onSuccess(JsonObject response) {
                String pendingId = stringValue(response, "pendingId");
                if (pendingId == null) {
                    callback.onError("The portal did not return a pending request ID.");
                    return;
                }
                callback.onSuccess(pendingId);
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    public void getAcceptedOffer(String batchNumber, AcceptedOfferCallback callback) {
        JsonObject body = new JsonObject();
        body.addProperty("batchNumber", batchNumber);

        post(FUNCTION_URL, "admin_getAcceptedOfferForBatch", body, new ResponseCallback() {
            @Override
            public void onSuccess(JsonObject response) {
                if (!response.has("offer") || response.get("offer").isJsonNull()) {
                    callback.onSuccess(response.has("saleState") && response.get("saleState").isJsonObject()
                            ? acceptedOfferFromJson(null, new JsonObject(), response.getAsJsonObject("saleState")) : null);
                    return;
                }

                JsonObject offer = response.getAsJsonObject("offer");
                JsonObject buyer = response.has("buyer") && response.get("buyer").isJsonObject()
                        ? response.getAsJsonObject("buyer")
                        : new JsonObject();
                callback.onSuccess(acceptedOfferFromJson(offer, buyer,
                        response.has("saleState") && response.get("saleState").isJsonObject()
                                ? response.getAsJsonObject("saleState") : new JsonObject()));
            }

            private AcceptedOffer acceptedOfferFromJson(JsonObject offer, JsonObject buyer, JsonObject state) {
                if (offer == null) offer = new JsonObject();
                return new AcceptedOffer(
                        stringValue(offer, "buyerName"),
                        stringValue(offer, "buyerEmail"),
                        stringValue(offer, "buyerId"),
                        stringValue(offer, "pricePerKgFcfa"),
                        stringValue(offer, "paymentTerms"),
                        stringValue(buyer, "companyName"),
                        stringValue(offer, "contactPerson") != null
                                ? stringValue(offer, "contactPerson") : stringValue(buyer, "contactPerson"),
                        stringValue(offer, "destination"),
                        stringValue(state, "state"),
                        booleanValue(state, "approved"),
                        booleanValue(state, "pendingAssignment"),
                        booleanValue(state, "saleOffered"),
                        booleanValue(state, "upfrontWaived"),
                        stringValue(state, "invoiceNumber"),
                        longValue(state, "approvedAt"),
                        longValue(state, "expectedUpfront"),
                        longValue(state, "receivedUpfront"),
                        longValue(state, "dispatchedAt"),
                        longValue(state, "receivedAt"),
                        longValue(state, "deliveredAt"),
                        stringValue(state, "verificationCode")
                );
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    public interface ProcessingQueueCallback {
        void onSuccess(java.util.Set<String> activeOffers, Map<String, Boolean> received);
        void onError(String message);
    }

    public void processingQueueStatus(ProcessingQueueCallback callback) {
        post(FUNCTION_URL, "processing_queue_status", new JsonObject(), new ResponseCallback() {
            @Override public void onSuccess(JsonObject response) {
                if (!response.has("activeOfferBatchIds") || !response.get("activeOfferBatchIds").isJsonArray()
                        || !response.has("receivedByBatchNumber") || !response.get("receivedByBatchNumber").isJsonObject()) {
                    callback.onError("Invalid portal queue response. Please retry.");
                    return;
                }
                try {
                    java.util.Set<String> active = new java.util.HashSet<>();
                    for (com.google.gson.JsonElement id : response.getAsJsonArray("activeOfferBatchIds"))
                        if (!id.isJsonNull()) active.add(id.getAsString().trim());
                    Map<String, Boolean> received = new HashMap<>();
                    for (Map.Entry<String, com.google.gson.JsonElement> e : response.getAsJsonObject("receivedByBatchNumber").entrySet())
                        received.put(e.getKey(), e.getValue().getAsBoolean());
                    callback.onSuccess(active, received);
                } catch (RuntimeException e) {
                    callback.onError("Invalid portal queue response. Please retry.");
                }
            }
            @Override public void onError(String message) { callback.onError(message); }
        });
    }

    public interface FinanceCallback {
        void onSuccess(JsonObject data);
        void onError(String message);
    }
    public void saleInvoiceForBatch(String batchNumber, FinanceCallback callback) {
        JsonObject body=new JsonObject();body.addProperty("batchNumber",batchNumber);
        post(FUNCTION_URL,"admin_getAcceptedOfferForBatch",body,new ResponseCallback(){
            public void onSuccess(JsonObject response){callback.onSuccess(response);}
            public void onError(String message){callback.onError(message);}
        });
    }
    public void financeSales(FinanceCallback callback) {
        post(FUNCTION_URL, "finance_listSales", new JsonObject(), new ResponseCallback() {
            public void onSuccess(JsonObject response) { callback.onSuccess(response); }
            public void onError(String message) { callback.onError(message); }
        });
    }
    public void financeGate(long farmId,String saleId,String batchId,FinanceCallback callback) {
        JsonObject body=new JsonObject(); body.addProperty("farmId",String.valueOf(farmId));
        body.addProperty("financeSaleId",saleId); body.addProperty("batchId",batchId);
        post(FUNCTION_URL.replace("buyerPortal","warehouseDispatch"), "", body, new ResponseCallback() {
            public void onSuccess(JsonObject response) { callback.onSuccess(response); }
            public void onError(String message) { callback.onError(message); }
        });
    }

    public void listSaleOffers(SaleOffersCallback callback) {
        post(FUNCTION_URL, "admin_listSaleOffers", new JsonObject(), new ResponseCallback() {
            @Override
            public void onSuccess(JsonObject response) {
                List<SaleOfferBatch> batches = new ArrayList<>();
                if (response.has("offers") && response.get("offers").isJsonArray()) {
                    JsonArray offers = response.getAsJsonArray("offers");
                    for (int i = 0; i < offers.size(); i++) {
                        if (!offers.get(i).isJsonObject()) continue;
                        JsonObject offer = offers.get(i).getAsJsonObject();
                        String buyerName = stringValue(offer, "buyerName");
                        String status = stringValue(offer, "status");
                        double price = numberValue(offer, "pricePerKgFcfa");
                        if (!offer.has("batches") || !offer.get("batches").isJsonArray()) continue;
                        JsonArray offerBatches = offer.getAsJsonArray("batches");
                        for (int j = 0; j < offerBatches.size(); j++) {
                            if (!offerBatches.get(j).isJsonObject()) continue;
                            JsonObject batch = offerBatches.get(j).getAsJsonObject();
                            String batchId = stringValue(batch, "batchId");
                            if (batchId == null) batchId = stringValue(batch, "batchNumber");
                            if (batchId == null) continue;
                            batches.add(new SaleOfferBatch(
                                    batchId,
                                    stringValue(offer, "buyerId"),
                                    firstNonBlank(stringValue(offer, "offerNumber"), stringValue(offer, "offerId"), stringValue(offer, "id")),
                                    stringValue(batch, "productType"),
                                    numberValue(batch, "saleWeightKg"),
                                    buyerName,
                                    status,
                                    price,
                                    nestedString(batch, "saleState", "state"), batch.has("saleState") && batch.get("saleState").isJsonObject(),
                                    nestedBoolean(batch, "saleState", "approved"),
                                    nestedBoolean(batch, "saleState", "upfrontWaived"),
                                    nestedLong(batch, "saleState", "expectedUpfront"),
                                    nestedLong(batch, "saleState", "receivedUpfront"),
                                    nestedLong(batch, "saleState", "dispatchedAt"),
                                    nestedLong(batch, "saleState", "deliveredAt")
                            ));
                        }
                    }
                }
                callback.onSuccess(batches);
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    private static boolean nestedBoolean(JsonObject parent, String object, String field) {
        return parent.has(object) && parent.get(object).isJsonObject()
                && parent.getAsJsonObject(object).has(field)
                && parent.getAsJsonObject(object).get(field).getAsBoolean();
    }

    private static String nestedString(JsonObject parent, String object, String field) {
        if (!parent.has(object) || !parent.get(object).isJsonObject()) return null;
        JsonElement value = parent.getAsJsonObject(object).get(field);
        return value == null || value.isJsonNull() ? null : value.getAsString();
    }

    private static long nestedLong(JsonObject parent, String object, String field) {
        if (!parent.has(object) || !parent.get(object).isJsonObject()) return 0;
        JsonElement value = parent.getAsJsonObject(object).get(field);
        if (value == null || value.isJsonNull()) return 0;
        try { return value.getAsLong(); } catch (RuntimeException ignored) { return 0; }
    }

    /** Read-only warehouse projection. The portal validates role and farm membership. */
    public void listWarehouseDispatches(long farmId, SaleOffersCallback callback) {
        JsonObject body=new JsonObject();body.addProperty("farmId",farmId);
        post("https://www.afrinutsexport.com/.netlify/functions/warehouseDispatch","list",body,new ResponseCallback(){
            @Override public void onSuccess(JsonObject response){
                List<SaleOfferBatch> result=new ArrayList<>();
                if(response.has("dispatches")&&response.get("dispatches").isJsonArray())
                    for(com.google.gson.JsonElement item:response.getAsJsonArray("dispatches")){
                        if(!item.isJsonObject())continue;JsonObject row=item.getAsJsonObject();
                        SaleOfferBatch batch=new SaleOfferBatch(stringValue(row,"batchId"),stringValue(row,"buyerId"),
                            emptyIfNull(stringValue(row,"offerReference")),null,0,
                            emptyIfNull(stringValue(row,"buyerName")),"ACCEPTED",0);
                        batch.saleId=stringValue(row,"saleId");
                        result.add(batch);
                    }
                callback.onSuccess(result);
            }
            @Override public void onError(String message){callback.onError(message);}
        });
    }

    public interface ApprovedAssignmentsCallback {
        void onSuccess(Map<String, java.util.Set<String>> batchesByBuyer);
        void onError(String message);
    }

    /** Only current assignments with an approval audit entry count as Set Export approval. */
    public void listApprovedBatchAssignments(ApprovedAssignmentsCallback callback) {
        post(FUNCTION_URL, "admin_listBuyers", new JsonObject(), new ResponseCallback() {
            @Override public void onSuccess(JsonObject response) {
                Map<String, java.util.Set<String>> approved = new HashMap<>();
                if (response.has("buyers") && response.get("buyers").isJsonArray()) {
                    for (com.google.gson.JsonElement element : response.getAsJsonArray("buyers")) {
                        if (!element.isJsonObject()) continue;
                        JsonObject buyer = element.getAsJsonObject();
                        String id = stringValue(buyer, "id");
                        if (id == null || !buyer.has("allowedBatchIds") || !buyer.get("allowedBatchIds").isJsonArray()
                                || !buyer.has("auditTrail") || !buyer.get("auditTrail").isJsonArray()) continue;
                        java.util.Set<String> allowed = new java.util.HashSet<>(), confirmed = new java.util.HashSet<>();
                        for (com.google.gson.JsonElement item : buyer.getAsJsonArray("allowedBatchIds"))
                            if (item.isJsonPrimitive()) allowed.add(item.getAsString());
                        for (com.google.gson.JsonElement entry : buyer.getAsJsonArray("auditTrail")) {
                            if (!entry.isJsonObject()) continue;
                            JsonObject audit = entry.getAsJsonObject();
                            if (!"pending_assign_approved".equals(stringValue(audit, "action"))
                                    || !audit.has("payload") || !audit.get("payload").isJsonObject()) continue;
                            JsonObject payload = audit.getAsJsonObject("payload");
                            if (!"batch".equals(stringValue(payload, "kind"))
                                    || "remove".equals(stringValue(payload, "mode"))
                                    || !payload.has("items") || !payload.get("items").isJsonArray()) continue;
                            for (com.google.gson.JsonElement item : payload.getAsJsonArray("items"))
                                if (item.isJsonPrimitive() && allowed.contains(item.getAsString())) confirmed.add(item.getAsString());
                        }
                        approved.put(id, confirmed);
                    }
                }
                callback.onSuccess(approved);
            }
            @Override public void onError(String message) { callback.onError(message); }
        });
    }

    public void listBatchReceiptStatus(BatchAvailabilityCallback callback) {
        post(FUNCTION_URL, "admin_listBatches", new JsonObject(), new ResponseCallback() {
            @Override
            public void onSuccess(JsonObject response) {
                Map<String, Boolean> receivedByBatchNumber = new HashMap<>();
                if (response.has("batches") && response.get("batches").isJsonArray()) {
                    JsonArray batches = response.getAsJsonArray("batches");
                    for (int i = 0; i < batches.size(); i++) {
                        if (!batches.get(i).isJsonObject()) continue;
                        JsonObject batch = batches.get(i).getAsJsonObject();
                        String batchNumber = stringValue(batch, "batchId");
                        if (batchNumber != null && !batchNumber.trim().isEmpty()) {
                            receivedByBatchNumber.put(batchNumber.trim(),
                                    batch.has("isReceived") && !batch.get("isReceived").isJsonNull()
                                            && batch.get("isReceived").getAsBoolean());
                        }
                    }
                }
                callback.onSuccess(receivedByBatchNumber);
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    public void addLeaveRequest(String employeeId, String type, String startDate, String endDate,
                                @Nullable String reason, AddLeaveRequestCallback callback) {
        JsonObject body = new JsonObject();
        body.addProperty("employeeId", employeeId);
        body.addProperty("type", type);
        body.addProperty("startDate", startDate);
        body.addProperty("endDate", endDate);
        if (reason != null && !reason.trim().isEmpty()) body.addProperty("reason", reason.trim());
        body.addProperty("action", "addLeaveRequest");

        post(WORKFORCE_FUNCTION_URL, "addLeaveRequest", body, new ResponseCallback() {
            @Override public void onSuccess(JsonObject response) {
                if (response.has("error") && !response.get("error").isJsonNull()) {
                    callback.onError(response.get("error").getAsString());
                    return;
                }
                JsonObject leave = response.has("leaveRequest") && response.get("leaveRequest").isJsonObject()
                        ? response.getAsJsonObject("leaveRequest") : new JsonObject();
                String leaveId = stringValue(leave, "leaveId");
                if (leaveId == null || !leave.has("workingDays") || leave.get("workingDays").isJsonNull()) {
                    callback.onError("The portal did not return the created leave request.");
                    return;
                }
                callback.onSuccess(leaveId, (int) numberValue(leave, "workingDays"));
            }
            @Override public void onError(String message) { callback.onError(message); }
        });
    }

    private void post(String functionUrl, String action, JsonObject body, ResponseCallback callback) {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            callback.onError("Sign in again to create the portal prefill.");
            return;
        }

        FirebaseAuth.getInstance().getCurrentUser().getIdToken(false)
                .addOnCompleteListener(tokenTask -> {
                    if (!tokenTask.isSuccessful() || tokenTask.getResult() == null
                            || tokenTask.getResult().getToken() == null) {
                        callback.onError("Could not get your sign-in token. Sign in again and retry.");
                        return;
                    }

                    String url = functionUrl + "?action=" + action;
                    SERVICE.post(url, "Bearer " + tokenTask.getResult().getToken(), body)
                            .enqueue(new Callback<JsonObject>() {
                                @Override
                                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                                    if (response.isSuccessful() && response.body() != null) {
                                        callback.onSuccess(response.body());
                                        return;
                                    }
                                    callback.onError(readError(response));
                                }

                                @Override
                                public void onFailure(Call<JsonObject> call, Throwable error) {
                                    String message = error.getLocalizedMessage();
                                    callback.onError(message == null || message.trim().isEmpty()
                                            ? "Could not reach the portal. Check your connection and retry."
                                            : message);
                                }
                            });
                });
    }

    private static String readError(Response<JsonObject> response) {
        ResponseBody errorBody = response.errorBody();
        if (errorBody != null) {
            try {
                JsonObject error = JsonParser.parseString(errorBody.string()).getAsJsonObject();
                String hint = stringValue(error, "hint");
                if (hint != null) return hint;
                String message = stringValue(error, "error");
                if (message != null) return message;
            } catch (Exception ignored) {
                // Fall through to the HTTP status when the response is not JSON.
            }
        }
        return "Portal request failed (HTTP " + response.code() + "). Please retry.";
    }

    private static String firstNonBlank(String... values) { for (String value : values) if (value != null && !value.trim().isEmpty()) return value.trim(); return null; }

    private static String emptyIfNull(String value) { return value == null ? "" : value; }

    private static String stringValue(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull()
                ? object.get(key).getAsString()
                : null;
    }

    private static double numberValue(JsonObject object, String key) {
        try {
            return object.has(key) && !object.get(key).isJsonNull()
                    ? object.get(key).getAsDouble() : 0;
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static long longValue(JsonObject object, String key) {
        try {
            return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsLong() : 0L;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static boolean booleanValue(JsonObject object, String key) {
        try {
            return object.has(key) && !object.get(key).isJsonNull() && object.get(key).getAsBoolean();
        } catch (Exception ignored) {
            return false;
        }
    }
}
