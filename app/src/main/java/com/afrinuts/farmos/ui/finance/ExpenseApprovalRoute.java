package com.afrinuts.farmos.ui.finance;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;

/** Shared, recorder-independent explanation of the expense approval route. */
public final class ExpenseApprovalRoute {
    public enum Kind { AUTO, RECEIPT_PENDING, NO_RECEIPT, EXCLUDED_CATEGORY, SINGLE, DUAL }
    public static final class Route {
        public final Kind kind;
        public final String copy;
        public final boolean automatic;
        Route(Kind kind,String copy,boolean automatic){this.kind=kind;this.copy=copy;this.automatic=automatic;}
    }
    private ExpenseApprovalRoute() {}

    public static Route classify(long amount,boolean noReceipt,boolean hasReceipt,boolean receiptVerified,String category,boolean founderReimbursement,JsonArray approvals) {
        return classify(amount,noReceipt,hasReceipt,receiptVerified,category,founderReimbursement,approvals,true,new ExpensePolicy.Settings());
    }

    public static Route classify(long amount,boolean noReceipt,boolean hasReceipt,boolean receiptVerified,String category,boolean founderReimbursement,JsonArray approvals,ExpensePolicy.Settings settings){return classify(amount,noReceipt,hasReceipt,receiptVerified,category,founderReimbursement,approvals,true,settings);}

    public static Route classify(long amount,boolean noReceipt,boolean hasReceipt,boolean receiptVerified,String category,boolean founderReimbursement,JsonArray approvals,boolean autoApprovalEnabled,ExpensePolicy.Settings settings) {
        return classify(amount,noReceipt,hasReceipt,receiptVerified,category,founderReimbursement,approvals,autoApprovalEnabled,settings,false);
    }

    public static Route classify(long amount,boolean noReceipt,boolean hasReceipt,boolean receiptVerified,String category,boolean founderReimbursement,JsonArray approvals,boolean autoApprovalEnabled,ExpensePolicy.Settings settings,boolean correctedRejectedExpense) {
        String key=category==null?"":category.toUpperCase(java.util.Locale.ROOT);
        boolean excluded="OTHER".equals(key)||founderReimbursement||key.contains("FOUNDER")||key.contains("REIMBURSE");
        if(amount>settings.single){
            boolean hasApproval=false;if(approvals!=null)for(JsonElement item:approvals)if(item.isJsonObject()){JsonObject event=item.getAsJsonObject();String action=event.has("action")&&!event.get("action").isJsonNull()?event.get("action").getAsString():"";if(action.isEmpty()||"APPROVED".equals(action)){hasApproval=true;break;}}
            String copy=hasApproval?"1 of 2 approvals — waiting for the other chief.":"Above 500,000 FCFA — Hamza and Sekou both approve.";
            return new Route(Kind.DUAL,copy,false);
        }
        if(correctedRejectedExpense)return new Route(Kind.SINGLE,"Corrected copy of a rejected expense — one chief approves, never auto-approved.",false);
        if(excluded)return new Route(Kind.EXCLUDED_CATEGORY,"Waiting for one chief — "+(founderReimbursement||key.contains("FOUNDER")||key.contains("REIMBURSE")?"founder reimbursement":"Other category")+" is never auto-approved.",false);
        if(noReceipt||!hasReceipt)return new Route(Kind.NO_RECEIPT,"Waiting for one chief — no-receipt expenses are never auto-approved, even under 50,000 FCFA.",false);
        if(amount>settings.auto)return new Route(Kind.SINGLE,com.afrinuts.farmos.utils.FinanceDisplay.money(amount)+" is above the "+com.afrinuts.farmos.utils.FinanceDisplay.money(settings.auto)+" auto limit — one chief approves, never the recorder.",false);
        if(!receiptVerified){String copy=autoApprovalEnabled?"Receipt not verified — the recorder must retry or re-attach it; the auto-approval check runs after verification.":"Receipt not verified — the recorder must retry or re-attach it. This predates auto-approval, so a chief decision is needed after verification.";return new Route(Kind.RECEIPT_PENDING,copy,false);}
        if(!autoApprovalEnabled)return new Route(Kind.SINGLE,"Auto-approval was not enabled when this expense was submitted — one chief must decide.",false);
        return new Route(Kind.AUTO,"At or below "+com.afrinuts.farmos.utils.FinanceDisplay.money(settings.auto)+" FCFA with receipt — auto-approval, then daily chief review.",true);
    }

    public static Route forExpense(ExpenseRecordEntity e,boolean verified,JsonArray approvals){
        ExpensePolicy.Settings settings=ExpensePolicy.Settings.parse(e.autoApprovalRuleVersion);
        boolean automatic=e.autoApprovalRuleVersion!=null&&e.autoApprovalRuleVersion.startsWith("E2")&&!e.autoApprovalRuleVersion.contains("|ca=0")&&!e.autoApprovalRuleVersion.contains("|e=1");
        return classify(e.amountTtc,e.noReceiptDeclared,e.attachmentRefsJson!=null&&!e.attachmentRefsJson.trim().isEmpty()&&!"[]".equals(e.attachmentRefsJson),verified,e.categoryKey,"FOUNDER_REIMBURSEMENT".equalsIgnoreCase(e.categoryKey),approvals,automatic,settings,e.correctionOfId!=null&&!e.correctionOfId.isEmpty());
    }

    public static String queueSummary(java.util.List<ExpenseRecordEntity> rows,java.util.Map<String,Boolean> verified){
        int waiting=0,one=0,two=0,receipt=0,automatic=0;
        for(ExpenseRecordEntity e:rows){if(!"SUBMITTED".equals(e.state))continue;waiting++;Route route=forExpense(e,Boolean.TRUE.equals(verified.get(e.id)),new JsonArray());
            if(route.kind==Kind.DUAL)two++;else if(route.kind==Kind.RECEIPT_PENDING)receipt++;else if(route.kind==Kind.AUTO)automatic++;else one++;
        }
        if(waiting==0)return "Nothing waiting for approval.";
        java.util.List<String> parts=new java.util.ArrayList<>();parts.add(waiting+" waiting");if(one>0)parts.add(one+" need one chief");if(two>0)parts.add(two+" need two chiefs");if(receipt>0)parts.add(receipt+" receipt-blocked");if(automatic>0)parts.add(automatic+" automatic check"+(automatic==1?"":"s"));return String.join(" · ",parts);
    }
}
