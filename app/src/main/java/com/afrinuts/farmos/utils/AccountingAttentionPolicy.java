package com.afrinuts.farmos.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** In-memory finding identity, ordering, statement checks and count policy for Accounting home. */
public final class AccountingAttentionPolicy {
    public static final class Finding {
        public final String kind,reference,reason;public final long amount;public final boolean sim;
        public Finding(String kind,String reference,String reason,long amount,boolean sim){this.kind=kind;this.reference=reference==null?"":reference;this.reason=reason;this.amount=amount;this.sim=sim;}
        public String shortId(){if(reference.isEmpty())return reason;String[] parts=reference.split("-");return "LOT-"+parts[parts.length-1];}
    }
    private AccountingAttentionPolicy() {}
    public static void add(List<Finding> findings,String kind,String reference,String reason,long amount,boolean sim){String ref=reference==null?"":reference;for(Finding f:findings)if(f.kind.equals(kind)&&f.reference.equals(ref))return;findings.add(new Finding(kind,ref,reason,amount,sim));}
    public static List<Finding> ordered(List<Finding> findings){List<Finding> result=new ArrayList<>(findings);result.sort(Comparator.comparingInt((Finding f)->group(f.kind)).thenComparing(Finding::shortId));return result;}
    public static int counted(List<Finding> findings){int n=0;for(Finding f:findings)if(!f.sim)n++;return n;}
    public static List<Finding> statementDifferences(long debits,long credits,long assets,long owed,String period){List<Finding> result=new ArrayList<>();if(debits!=credits)add(result,"TRIAL_DIFFERENCE","","Trial balance difference · "+FinanceDisplay.money(Math.abs(debits-credits))+" FCFA · "+period,Math.abs(debits-credits),false);if(assets!=owed)add(result,"BALANCE_DIFFERENCE","","Balance sheet difference · "+FinanceDisplay.money(Math.abs(assets-owed))+" FCFA · 14 Jan 2027",Math.abs(assets-owed),false);return result;}
    private static int group(String kind){if("TRIAL_DIFFERENCE".equals(kind)||"BALANCE_DIFFERENCE".equals(kind))return 0;if(kind.startsWith("DISPATCH"))return 1;return 2;}
}
