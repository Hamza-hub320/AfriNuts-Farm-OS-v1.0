package com.afrinuts.farmos.ui.plant;

import java.util.List;
import java.util.Locale;

/** Classifies a dispatch using the recorded pick audits, never the current FIFO queue. */
final class WarehouseDispatchPolicy {
    static boolean normalPick(String reason,String offer) {
        if(reason==null||offer==null||offer.isEmpty()||!reason.contains(offer))return false;
        String lower=reason.toLowerCase(Locale.ROOT);
        return lower.startsWith("dispatch pick")&&!lower.contains("fifo override")
                &&!lower.contains("manual")&&!lower.contains("blocked");
    }
    static boolean allNormal(List<String> reasons,int expected,String offer) {
        return expected>0&&reasons.size()==expected&&reasons.stream().allMatch(r->normalPick(r,offer));
    }
    private WarehouseDispatchPolicy() {}
}
