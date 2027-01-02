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
        public final boolean evidence, lot, autoApproval;
        public final String[] scopes;
        public final boolean active;
        Category(String key,String name,String account,boolean evidence,boolean lot,String...scopes){
            this(key,name,account,evidence,lot,true,scopes);
        }
        Category(String key,String name,String account,boolean evidence,boolean lot,boolean active,String...scopes){
            this(key,name,account,evidence,lot,active,!"OTHER".equals(key),scopes);
        }
        Category(String key,String name,String account,boolean evidence,boolean lot,boolean active,boolean autoApproval,String...scopes){this.key=key;this.name=name;this.account=account;this.evidence=evidence;this.lot=lot;this.active=active;this.autoApproval=autoApproval;this.scopes=scopes;}
        public String display(){return name+" · "+account;}
        public ExpenseCategoryEntity entity(long farm,int order){ExpenseCategoryEntity e=new ExpenseCategoryEntity();e.key=key;e.farmId=farm;e.name=name;e.accountCode=account;e.evidenceRequired=evidence;e.lotAllocatable=lot;e.autoApprovalEnabled=autoApproval;e.sortOrder=order;e.recorderScopesJson=new com.google.gson.Gson().toJson(Arrays.asList(scopes));return e;}
    }
    public static final class Settings {
        public long receipt=25_000, supplier=100_000, auto=50_000, single=500_000, capital=500_000;
        public long value(String key,long fallback){if("receipt".equals(key))return receipt;if("supplier".equals(key))return supplier;if("auto".equals(key))return auto;if("single".equals(key))return single;if("dual".equals(key))return single;if("capital".equals(key))return capital;return fallback;}
        public String snapshot(){return receipt==25_000&&supplier==100_000&&auto==50_000&&single==500_000&&capital==500_000?"E2":"E2|r="+receipt+"|p="+supplier+"|a="+auto+"|s="+single+"|c="+capital;}
        public static Settings parse(String snapshot){Settings s=new Settings();if(snapshot==null||snapshot.isEmpty()||"E2".equals(snapshot))return s;for(String part:snapshot.split("\\|")){String[] pair=part.split("=",2);if(pair.length!=2)continue;try{long value=Long.parseLong(pair[1]);if("r".equals(pair[0]))s.receipt=value;else if("p".equals(pair[0]))s.supplier=value;else if("a".equals(pair[0]))s.auto=value;else if("s".equals(pair[0]))s.single=value;else if("c".equals(pair[0]))s.capital=value;}catch(Exception ignored){}}return s;}
    }
    private static final List<Category> CATEGORIES=Collections.unmodifiableList(Arrays.asList(
        new Category("TRANSPORT_IN","Transport in","611",false,true,"FARM_DIRECTOR","NDC_MANAGER"),
        new Category("TRANSPORT_TO_BUYER","Transport to buyer","612",false,true,"COMMERCIAL_DIRECTOR"),
        new Category("LAND_CLEARING","Land clearing","621",false,true,"FARM_DIRECTOR"),
        new Category("INSPECTION_CERTIFICATION","Inspection fees","632",true,false,"COMMERCIAL_DIRECTOR","COMPLIANCE_HR"),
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
    /** One display source for expense category names; keys remain keys in storage and policy. */
    public static String label(String key){return label(key,null);}
    public static String label(String key,ExpenseCategoryEntity stored){
        if(stored!=null&&stored.name!=null&&!stored.name.trim().isEmpty())return stored.name.trim();
        String wanted=key==null?"":key.trim();
        if(!wanted.isEmpty())for(Category category:CATEGORIES)if(category.key.equalsIgnoreCase(wanted))return category.name;
        if(wanted.isEmpty())return "Expense";
        String words=wanted.replace('_',' ').replace('-',' ').toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+"," ").trim();
        StringBuilder readable=new StringBuilder();boolean start=true;
        for(int i=0;i<words.length();i++){char c=words.charAt(i);if(Character.isWhitespace(c)){start=true;readable.append(c);}else{readable.append(start?Character.toUpperCase(c):c);start=false;}}
        return readable.toString();
    }
    public static List<Category> forCapacity(String capacity){List<Category> out=new ArrayList<>();for(Category c:CATEGORIES)if(c.active&&(capacity.equals("CEO")||capacity.equals("CFO")||Arrays.asList(c.scopes).contains(capacity)))out.add(c);return out;}
    public static List<Category> forCapacity(com.afrinuts.farmos.data.local.database.AppDatabase db,long farm,String capacity){List<ExpenseCategoryEntity> stored=db.expenseCategoryDao().forFarm(farm);if(stored.isEmpty())return forCapacity(capacity);List<Category> out=new ArrayList<>();for(ExpenseCategoryEntity e:stored){if(!e.active)continue;List<String> scopes;try{scopes=new com.google.gson.Gson().fromJson(e.recorderScopesJson,new com.google.gson.reflect.TypeToken<List<String>>(){}.getType());}catch(Exception error){scopes=Collections.emptyList();}if("CEO".equals(capacity)||"CFO".equals(capacity)||scopes!=null&&scopes.contains(capacity)){Category c=new Category(e.key,e.name,e.accountCode,e.evidenceRequired,e.lotAllocatable,e.active,scopes==null?new String[0]:scopes.toArray(new String[0]));out.add(new Category(c.key,c.name,c.account,c.evidence,c.lot,c.active,e.autoApprovalEnabled,c.scopes));}}return out;}
    public static Settings settings(android.content.Context context,long farm){android.content.SharedPreferences p=context.getSharedPreferences("expense_policy_"+farm,android.content.Context.MODE_PRIVATE);Settings s=new Settings();s.receipt=p.getLong("receipt",s.receipt);s.supplier=p.getLong("supplier",s.supplier);s.auto=p.getLong("auto",s.auto);s.single=p.getLong("single",s.single);s.capital=p.getLong("capital",s.capital);return s;}
    public static void updateCachedSetting(android.content.Context context,long farm,String key,long value){context.getSharedPreferences("expense_policy_"+farm,android.content.Context.MODE_PRIVATE).edit().putLong(key,value).apply();}
    public static void refreshSettingsFromServer(android.content.Context context,long farm){try{com.google.firebase.firestore.DocumentSnapshot doc=com.google.android.gms.tasks.Tasks.await(com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("expense_settings").document("policy").get(),12,java.util.concurrent.TimeUnit.SECONDS);if(!doc.exists())return;String[] keys={"receipt","supplier","auto","single","capital"};for(String key:keys){Long value=doc.getLong(key);if(value!=null)updateCachedSetting(context,farm,key,value);}}catch(Exception ignored){}}
    public static void seed(com.afrinuts.farmos.data.local.database.AppDatabase db,long farm){List<ExpenseCategoryEntity> existing=db.expenseCategoryDao().forFarm(farm);java.util.Set<String> keys=new java.util.HashSet<>();for(ExpenseCategoryEntity e:existing)keys.add(e.key);if(keys.isEmpty()){List<ExpenseCategoryEntity> rows=new ArrayList<>();int i=0;for(Category c:CATEGORIES)rows.add(c.entity(farm,i++));db.expenseCategoryDao().saveAll(rows);return;}List<ExpenseCategoryEntity> missing=new ArrayList<>();int order=existing.size();for(Category c:CATEGORIES)if(!keys.contains(c.key))missing.add(c.entity(farm,order++));if(!missing.isEmpty())db.expenseCategoryDao().saveAll(missing);}
    public static String amountError(long ht,long vat,long ttc){return ht>=0&&vat>=0&&ttc>0&&ht+vat==ttc?"":"HT + VAT must equal the total.";}
    public static String splitError(long total,long split){return total==split?"":"Split parts must add up to the expense total.";}
    public static String submitError(long ttc,boolean hasAttachment,boolean noReceipt,String category,String payeeIsSupplier,String description){
        return submitError(ttc,hasAttachment,noReceipt,category,payeeIsSupplier,description,new Settings());
    }
    public static String submitError(long ttc,boolean hasAttachment,boolean noReceipt,String category,String payeeIsSupplier,String description,Settings settings){
        if(ttc<=0)return "Enter an amount greater than zero.";
        if(ttc>settings.receipt&&!hasAttachment)return "Attach the receipt — required above "+com.afrinuts.farmos.utils.FinanceDisplay.money(settings.receipt)+" FCFA.";
        if(ttc<=settings.receipt&&!hasAttachment&&!noReceipt)return "Tick No receipt or attach a receipt.";
        if(ttc>settings.supplier&&"false".equals(payeeIsSupplier))return "Above "+com.afrinuts.farmos.utils.FinanceDisplay.money(settings.supplier)+" FCFA the payee must be a supplier record. Ask a chief to create it.";
        if(("OTHER".equals(category)||ttc>settings.supplier)&&(description==null||description.trim().isEmpty()))return "Add a plain-words description.";
        return "";
    }
}
