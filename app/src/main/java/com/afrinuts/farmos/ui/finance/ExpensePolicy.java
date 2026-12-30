package com.afrinuts.farmos.ui.finance;

import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Shared expense category and input rules; amounts are whole FCFA. */
public final class ExpensePolicy {
    public static final class Category {
        public final String key, name, account;
        public final boolean evidence, lot;
        public final String[] scopes;
        Category(String key,String name,String account,boolean evidence,boolean lot,String...scopes){
            this.key=key;this.name=name;this.account=account;this.evidence=evidence;this.lot=lot;this.scopes=scopes;
        }
        public String display(){return name+" · "+account;}
        public ExpenseCategoryEntity entity(long farm,int order){ExpenseCategoryEntity e=new ExpenseCategoryEntity();e.key=key;e.farmId=farm;e.name=name;e.accountCode=account;e.evidenceRequired=evidence;e.lotAllocatable=lot;e.sortOrder=order;e.recorderScopesJson=new com.google.gson.Gson().toJson(Arrays.asList(scopes));return e;}
    }
    private static final List<Category> CATEGORIES=Collections.unmodifiableList(Arrays.asList(
        new Category("TRANSPORT_IN","Transport in","611",false,true,"FARM_DIRECTOR","NDC_MANAGER"),
        new Category("TRANSPORT_TO_BUYER","Transport to buyer","612",false,true,"COMMERCIAL_DIRECTOR"),
        new Category("INSPECTION_CERTIFICATION","Inspection & certification fees","632",true,true,"COMMERCIAL_DIRECTOR","COMPLIANCE_HR"),
        new Category("BAGS_PACKAGING","Bags & packaging","604",false,true,"NDC_MANAGER"),
        new Category("FUEL_LUBRICANTS","Fuel & lubricants","605",false,false,"FARM_DIRECTOR","NDC_MANAGER"),
        new Category("UTILITIES","Utilities","605",false,false,"FARM_DIRECTOR","NDC_MANAGER"),
        new Category("RENT","Rent","622",true,false),
        new Category("MAINTENANCE_REPAIRS","Maintenance & repairs","624",true,false,"FARM_DIRECTOR","NDC_MANAGER"),
        new Category("PHONE_INTERNET","Phone & internet","628",true,false),
        new Category("MARKETING","Marketing","627",true,false),
        new Category("FARM_INPUTS","Farm inputs","604",false,true,"FARM_DIRECTOR"),
        new Category("CASUAL_LABOUR","Casual labour","661",false,false,"FARM_DIRECTOR","COMPLIANCE_HR"),
        new Category("SALARIES","Salaries","661",true,false,"COMPLIANCE_HR"),
        new Category("EMPLOYER_SOCIAL_CHARGES","Employer social charges","664",true,false,"COMPLIANCE_HR"),
        new Category("TAXES_LEVIES","Taxes & levies","641",true,false),
        new Category("PROFESSIONAL_FEES","Professional fees","632",true,false,"COMPLIANCE_HR"),
        new Category("TRAVEL","Travel","628/632",true,false,"COMPLIANCE_HR","COMMERCIAL_DIRECTOR"),
        // Bank/mobile-money and security account choices remain flagged for accountant validation.
        new Category("BANK_MOBILE_CHARGES","Bank & mobile-money charges","631/605",true,false),
        new Category("SECURITY","Security","624/632",true,false,"NDC_MANAGER"),
        new Category("STORAGE","Storage","622",true,false,"NDC_MANAGER"),
        new Category("OTHER","Other","605",true,false)
    ));
    private ExpensePolicy(){}
    public static List<Category> categories(){return CATEGORIES;}
    public static List<Category> forCapacity(String capacity){List<Category> out=new ArrayList<>();for(Category c:CATEGORIES)if(capacity.equals("CEO")||capacity.equals("CFO")||Arrays.asList(c.scopes).contains(capacity))out.add(c);return out;}
    public static void seed(com.afrinuts.farmos.data.local.database.AppDatabase db,long farm){if(!db.expenseCategoryDao().forFarm(farm).isEmpty())return;List<ExpenseCategoryEntity> rows=new ArrayList<>();int i=0;for(Category c:CATEGORIES)rows.add(c.entity(farm,i++));db.expenseCategoryDao().saveAll(rows);}
    public static String amountError(long ht,long vat,long ttc){return ht>=0&&vat>=0&&ttc>0&&ht+vat==ttc?"":"HT + VAT must equal the total.";}
    public static String splitError(long total,long split){return total==split?"":"Split parts must add up to the expense total.";}
    public static String submitError(long ttc,boolean hasAttachment,boolean noReceipt,String category,String payeeIsSupplier,String description){
        if(ttc<=0)return "Enter an amount greater than zero.";
        if(ttc>25000&&!hasAttachment)return "Attach the receipt — required above 25,000 FCFA.";
        if(ttc<=25000&&!hasAttachment&&!noReceipt)return "Tick No receipt or attach a receipt.";
        if(ttc>100000&&"false".equals(payeeIsSupplier))return "Above 100,000 FCFA the payee must be a supplier record. Ask a chief to create it.";
        if(("OTHER".equals(category)||ttc>100000)&&(description==null||description.trim().isEmpty()))return "Add a plain-words description.";
        return "";
    }
}
