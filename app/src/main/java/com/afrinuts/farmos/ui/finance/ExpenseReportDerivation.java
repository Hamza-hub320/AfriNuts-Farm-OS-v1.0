package com.afrinuts.farmos.ui.finance;

import com.afrinuts.farmos.data.local.dao.AccountingDao;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.JournalEntryEntity;
import com.afrinuts.farmos.data.local.entity.JournalLineEntity;
import com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** One record/payment-derived report snapshot shared by Screen 8 and its PDF export. */
final class ExpenseReportDerivation {
    private ExpenseReportDerivation() {}

    static final class Row {
        final ExpenseRecordEntity expense;
        final String category, account;
        final long paid, paidInPeriod, outstanding;
        Row(ExpenseRecordEntity e, String category, String account, long paid,long paidInPeriod) {
            this.expense=e; this.category=category; this.account=account; this.paid=paid;this.paidInPeriod=paidInPeriod;
            this.outstanding="REVERSED".equals(e.state)?0:Math.max(0,e.amountTtc-paid);
        }
    }
    static final class Summary {
        String key, name, detail="";
        long approved, paid, unpaid;
        int count;
        boolean overdue;
        final List<Row> rows=new ArrayList<>();
    }
    static final class Report {
        final YearMonth period;
        final List<Row> periodApproved=new ArrayList<>(), allApproved=new ArrayList<>(), otherRows=new ArrayList<>(), reversed=new ArrayList<>(), noReceipt=new ArrayList<>(), autoReview=new ArrayList<>();
        final List<ExpenseRecordEntity> missingJournal=new ArrayList<>();
        final Map<String,Summary> categories=new LinkedHashMap<>(), suppliers=new LinkedHashMap<>(), allocations=new LinkedHashMap<>(), pairs=new LinkedHashMap<>();
        final List<Summary> categoryRows=new ArrayList<>(), supplierRows=new ArrayList<>(), allocationRows=new ArrayList<>(), pairRows=new ArrayList<>();
        final Map<String,Summary> lots=new LinkedHashMap<>();
        final List<Summary> lotRows=new ArrayList<>();
        final List<List<Row>> ageing=new ArrayList<>();
        final long[] ageingTotals=new long[5];
        long approved, unpaid, capAsset, recoverableVat, ledgerMovement, ledgerExpected, ledger401;
        int simCount, simLotCount, otherWaiting;
        final List<RecurringTemplateEntity> commitment30=new ArrayList<>(), commitment60=new ArrayList<>(), commitment90=new ArrayList<>(), overdueCommitments=new ArrayList<>();
        long guide30, guide60, guide90, overdueGuide;
        boolean ledgerMatches;
        Report(YearMonth period){this.period=period;for(int i=0;i<5;i++)ageing.add(new ArrayList<>());}
    }

    static Report build(YearMonth period, LocalDate today, List<ExpenseRecordEntity> expenses,
                        List<ExpensePaymentEntity> payments, List<ExpenseCategoryEntity> categoryList,
                        List<RecurringTemplateEntity> templates, AccountingDao accounting, long farm) {
        Report out=new Report(period); Map<String,ExpenseCategoryEntity> cats=new LinkedHashMap<>();
        for(ExpenseCategoryEntity c:categoryList)cats.put(c.key,c);
        Map<String,Long> paidByExpense=new LinkedHashMap<>(),paidInPeriodByExpense=new LinkedHashMap<>();
        for(ExpensePaymentEntity p:payments)if(!p.simulation){long sign=p.reversalOfId==null||p.reversalOfId.isEmpty()?1:-1,amount=sign*Math.abs(p.amount);paidByExpense.put(p.expenseId,paidByExpense.getOrDefault(p.expenseId,0L)+amount);if(inPeriod(p.valueDate,period))paidInPeriodByExpense.put(p.expenseId,paidInPeriodByExpense.getOrDefault(p.expenseId,0L)+amount);}
        Map<String,Row> rows=new LinkedHashMap<>();
        for(ExpenseRecordEntity e:expenses){
            if(e.simulation){if(inPeriod(e.incurredDate,period)){out.simCount++;if("LOT".equalsIgnoreCase(e.allocationKind))out.simLotCount++;}continue;}
            ExpenseCategoryEntity cat=cats.get(e.categoryKey);String name=cat==null?fallbackCategory(e):cat.name;
            String code=e.accountCode==null||e.accountCode.trim().isEmpty()?(cat==null?"":cat.accountCode):e.accountCode;
            Row row=new Row(e,name,code,paidByExpense.getOrDefault(e.id,0L),paidInPeriodByExpense.getOrDefault(e.id,0L));rows.put(e.id,row);
            if("APPROVED".equals(e.state)){
                out.allApproved.add(row);out.unpaid+=row.outstanding;
                addSupplier(out,row);
                if(inPeriod(e.incurredDate,period)){
                    out.periodApproved.add(row);out.approved+=e.amountTtc;
                    if("ASSET".equalsIgnoreCase(e.capitalTreatment))out.capAsset+=e.amountHt;else out.ledgerExpected+=e.amountHt;
                    out.recoverableVat+=e.vatAmount;
                    addCategory(out,row);addAllocation(out,row);
                    if("LOT".equalsIgnoreCase(e.allocationKind))addLot(out,row);
                    if(e.noReceiptDeclared)out.noReceipt.add(row);
                    addApprovalPairs(out,row);
                }
                if(row.outstanding>0)addAgeing(out,row,today);
            }
            if(("APPROVED".equals(e.state)||"SUBMITTED".equals(e.state))&&isOther(e,cats)&&inPeriod(e.incurredDate,period)){
                out.otherRows.add(row);if("SUBMITTED".equals(e.state))out.otherWaiting++;
            }
            if(e.autoApproved&&e.autoReviewReviewedAt==0&&"APPROVED".equals(e.state))out.autoReview.add(row);
            if("REVERSED".equals(e.state)&&inEpochPeriod(e.reversedAt,period))out.reversed.add(row);
        }
        // Records can carry a category key absent from the live category table; keep its snapshot row.
        out.categoryRows.addAll(out.categories.values());sortSummaries(out.categoryRows,true);
        out.supplierRows.addAll(out.suppliers.values());sortSummaries(out.supplierRows,false);
        out.allocationRows.addAll(out.allocations.values());sortSummaries(out.allocationRows,true);
        out.pairRows.addAll(out.pairs.values());sortSummaries(out.pairRows,true);
        out.lotRows.addAll(out.lots.values());sortSummaries(out.lotRows,true);
        out.periodApproved.sort(Comparator.comparingLong((Row r)->r.expense.amountTtc).reversed());
        out.noReceipt.sort(Comparator.comparingLong((Row r)->r.expense.amountTtc).reversed());
        out.otherRows.sort(Comparator.comparing((Row r)->r.expense.incurredDate).reversed());
        out.autoReview.sort(Comparator.comparing(r->r.expense.incurredDate));
        out.reversed.sort(Comparator.comparingLong((Row r)->r.expense.reversedAt).reversed());
        deriveJournal(out,period,expenses,accounting,farm);
        deriveCommitment(out,templates,today);
        return out;
    }

    private static void addCategory(Report out,Row row){String key=row.expense.categoryKey;Summary s=out.categories.computeIfAbsent(key,k->summary(k,row.category+(row.account.isEmpty()?"":" · "+row.account)));s.approved+=row.expense.amountTtc;s.count++;s.rows.add(row);}
    private static void addSupplier(Report out,Row row){String key=row.expense.supplierId==null||row.expense.supplierId.trim().isEmpty()?normalise(row.expense.payeeName):"id:"+row.expense.supplierId;Summary s=out.suppliers.computeIfAbsent(key,k->summary(k,empty(row.expense.payeeName,"Payee not recorded")));s.rows.add(row);s.unpaid+=row.outstanding;s.paid+=row.paidInPeriod;s.overdue|=row.outstanding>0&&beforeToday(row.expense.dueDate);if(inPeriod(row.expense.incurredDate,out.period)){s.approved+=row.expense.amountTtc;s.count++;}}
    private static void addAllocation(Report out,Row row){String kind=empty(row.expense.allocationKind,"NONE").toUpperCase(Locale.ROOT);String label=allocationLabel(kind);String detail="BLOCK".equals(kind)?row.expense.allocationBlockId:"SPLIT".equals(kind)?row.expense.allocationSplitsJson:"";String key=kind+"|"+detail;Summary s=out.allocations.computeIfAbsent(key,k->summary(k,detail.isEmpty()?label:label+" · "+detail));s.approved+=row.expense.amountTtc;s.count++;s.rows.add(row);}
    private static void addLot(Report out,Row row){String lot=empty(row.expense.allocationLotRef,"Lot not recorded");Summary s=out.lots.computeIfAbsent(lot,k->summary(k,lot));s.approved+=row.expense.amountTtc;s.count++;s.rows.add(row);}
    private static void addApprovalPairs(Report out,Row row){
        if(row.expense.autoApproved){String review=row.expense.autoReviewReviewedAt>0?"Auto-approved · reviewed":"Auto-approved · unreviewed";pair(out,row,RecurringRecorderRoles.label(empty(row.expense.recorderCapacity,"Recorder"))+" → "+review);return;}
        try{JsonArray approvals=JsonParser.parseString(row.expense.approvalsJson==null?"[]":row.expense.approvalsJson).getAsJsonArray();if(approvals.size()==0){pair(out,row,RecurringRecorderRoles.label(empty(row.expense.recorderCapacity,"Recorder"))+" → Chief");return;}java.util.LinkedHashSet<String> capacities=new java.util.LinkedHashSet<>();for(JsonElement element:approvals)if(element.isJsonObject()){JsonObject approval=element.getAsJsonObject();String capacity=approval.has("capacity")?approval.get("capacity").getAsString():"Chief";capacities.add(RecurringRecorderRoles.label(capacity));}if(capacities.isEmpty())capacities.add("Chief");StringBuilder joined=new StringBuilder();for(String capacity:capacities){if(joined.length()>0)joined.append(" + ");joined.append(capacity);}pair(out,row,RecurringRecorderRoles.label(empty(row.expense.recorderCapacity,"Recorder"))+" → "+joined);}catch(Exception ignored){pair(out,row,RecurringRecorderRoles.label(empty(row.expense.recorderCapacity,"Recorder"))+" → Chief");}
    }
    private static void pair(Report out,Row row,String label){Summary s=out.pairs.computeIfAbsent(label,k->summary(k,label));s.approved+=row.expense.amountTtc;s.count++;s.rows.add(row);}
    private static void addAgeing(Report out,Row row,LocalDate today){LocalDate due=parse(row.expense.dueDate);if(due==null){out.ageing.get(0).add(row);out.ageingTotals[0]+=row.outstanding;return;}long days=ChronoUnit.DAYS.between(due,today);int b=ageBucket(days);out.ageing.get(b).add(row);out.ageingTotals[b]+=row.outstanding;}
    static int ageBucket(long daysOverdue){if(daysOverdue<=0)return 0;if(daysOverdue<=30)return 1;if(daysOverdue<=60)return 2;if(daysOverdue<=90)return 3;return 4;}

    private static void deriveJournal(Report out,YearMonth period,List<ExpenseRecordEntity> expenses,AccountingDao dao,long farm){
        Map<String,ExpenseRecordEntity> eligible=new LinkedHashMap<>();for(ExpenseRecordEntity e:expenses)if(!e.simulation&&"APPROVED".equals(e.state)&&!"ASSET".equalsIgnoreCase(e.capitalTreatment)&&inPeriod(e.incurredDate,period))eligible.put("EXPENSE:"+e.id,e);
        for(JournalEntryEntity entry:dao.entries(farm)){
            if(entry.simulation)continue;
            LocalDate date=LocalDate.ofEpochDay(Math.floorDiv(entry.date,86400000L));
            if(entry.sourceKind!=null&&entry.sourceKind.contains("EXPENSE_APPROVAL")&&YearMonth.from(date).equals(period)){
                for(JournalLineEntity line:dao.lines(farm,entry.id))if(line.code!=null&&line.code.startsWith("6"))out.ledgerMovement+=line.debit-line.credit;
            }
            if("EXPENSE_APPROVAL".equals(entry.sourceKind)&&eligible.containsKey(entry.sourceId))eligible.remove(entry.sourceId);
            for(JournalLineEntity line:dao.lines(farm,entry.id))if("401".equals(line.code))out.ledger401+=line.credit-line.debit;
        }
        out.missingJournal.addAll(eligible.values());out.ledgerMatches=out.ledgerMovement==out.ledgerExpected;
    }

    private static void deriveCommitment(Report out,List<RecurringTemplateEntity> templates,LocalDate today){
        LocalDate d30=today.plusDays(30),d60=today.plusDays(60),d90=today.plusDays(90);
        for(RecurringTemplateEntity t:templates){if(!"ACTIVE".equals(t.status))continue;LocalDate due=RecurringDraftEngine.nextDueDate(t);if(due==null)continue;LocalDate end=parse(t.endDate);if(end!=null&&due.isAfter(end))continue;if(due.isBefore(today)){out.overdueCommitments.add(t);out.overdueGuide+=t.guideAmount;continue;}if(due.isAfter(d90))continue;out.commitment90.add(t);out.guide90+=t.guideAmount;if(!due.isAfter(d60)){out.commitment60.add(t);out.guide60+=t.guideAmount;}if(!due.isAfter(d30)){out.commitment30.add(t);out.guide30+=t.guideAmount;}}
    }

    private static boolean isOther(ExpenseRecordEntity e,Map<String,ExpenseCategoryEntity> cats){ExpenseCategoryEntity c=cats.get(e.categoryKey);return "OTHER".equalsIgnoreCase(e.categoryKey)||c!=null&&"other".equalsIgnoreCase(c.name.trim());}
    private static String fallbackCategory(ExpenseRecordEntity e){String s=empty(e.categoryKey,"Expense").replace('_',' ').toLowerCase(Locale.ROOT);return Character.toUpperCase(s.charAt(0))+s.substring(1);}
    private static String allocationLabel(String kind){switch(kind){case "LOT":return "Lot";case "FARM_WIDE":return "Farm-wide";case "BLOCK":return "One block";case "SPLIT":return "Split";case "NONE":return "None";default:return kind.replace('_',' ');}}
    private static Summary summary(String key,String name){Summary s=new Summary();s.key=key;s.name=name;return s;}
    private static List<Summary> values(Map<String,Summary> map){return new ArrayList<>(map.values());}
    private static void sortSummaries(List<Summary> rows,boolean byAmount){rows.sort(byAmount?Comparator.comparingLong((Summary s)->s.approved).reversed().thenComparing(s->s.name):Comparator.comparing((Summary s)->s.name,String.CASE_INSENSITIVE_ORDER));}
    static String normalise(String value){return empty(value,"Payee not recorded").trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);}
    private static String empty(String v,String fallback){return v==null||v.trim().isEmpty()?fallback:v.trim();}
    private static boolean inPeriod(String date,YearMonth period){return date!=null&&date.length()>=7&&date.substring(0,7).equals(String.format(Locale.ROOT,"%04d-%02d",period.getYear(),period.getMonthValue()));}
    private static boolean inEpochPeriod(long millis,YearMonth period){if(millis<=0)return false;try{return YearMonth.from(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()).equals(period);}catch(Exception ignored){return false;}}
    private static boolean beforeToday(String date){LocalDate parsed=parse(date);return parsed!=null&&parsed.isBefore(LocalDate.now());}
    static LocalDate parse(String value){try{return value==null||value.isEmpty()?null:LocalDate.parse(value);}catch(Exception ignored){return null;}}
}
