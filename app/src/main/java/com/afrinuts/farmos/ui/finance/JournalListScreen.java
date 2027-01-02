package com.afrinuts.farmos.ui.finance;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.BaseHubActivity;
import com.afrinuts.farmos.ui.auth.LoginActivity;
import com.afrinuts.farmos.ui.settings.SettingsActivity;
import com.afrinuts.farmos.ui.users.UsersListActivity;
import com.afrinuts.farmos.ui.farm.FarmDialogStyle;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.utils.*;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.*;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;

public abstract class JournalListScreen extends AccountDetailScreen {
    protected void journalsScreen(){
        String[][] filterRows={{"All journals","All","Purchases ACH","ACH","Sales VEN","VEN"},{"Bank BAN","BAN","Manual OD","OD","Cash CAI","CAI"},{"Opening OUV","OUV","Closing CLO","CLO"}};
        LinearLayout filters=column();LinearLayout.LayoutParams filtersLp=new LinearLayout.LayoutParams(-1,-2);filtersLp.topMargin=dp(8);filtersLp.bottomMargin=dp(12);content.addView(filters,filtersLp);
        for(String[] definitions:filterRows){LinearLayout filterRow=row();filterRow.setGravity(Gravity.CENTER_VERTICAL);for(int i=0;i<definitions.length;i+=2){String title=definitions[i],code=definitions[i+1];TextView pill=journalFilterPill(title,accountingFilter.equals(code),()->{accountingFilter=code;render();});LinearLayout.LayoutParams pillLp=new LinearLayout.LayoutParams(-2,-2);pillLp.rightMargin=dp(6);filterRow.addView(pill,pillLp);}LinearLayout.LayoutParams rowLp=new LinearLayout.LayoutParams(-1,-2);rowLp.bottomMargin=dp(7);filters.addView(filterRow,rowLp);}

        List<AccountingCore.Entry> entries=new ArrayList<>();for(AccountingCore.Entry e:accountingEntries){if("OD".equals(accountingFilter)){if(e.manual&&"OD".equals(e.journal))entries.add(e);}else if("All".equals(accountingFilter)||accountingFilter.equals(e.journal))entries.add(e);}if(!accountingQuery.isEmpty())entries.removeIf(e->{if((e.narration==null?"":e.narration).contains(accountingQuery))return false;for(JsonElement line:e.lines)if(accountingQuery.equals(FinanceState.str(line.getAsJsonObject(),"lotRef")))return false;return true;});entries.sort((a,b)->Long.compare(b.date,a.date));
        if(entries.isEmpty()){String period=new SimpleDateFormat("MMMM yyyy",Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH);content.addView(journalPeriodHeading(period+" · OPEN PERIOD"));content.addView(cardText("OD".equals(accountingFilter)?"No manual OD entries in this period.":"No journal entries in this period yet.",WHITE));return;}

        String lastPeriod="";int shown=0;for(AccountingCore.Entry e:entries){String period=new SimpleDateFormat("MMMM yyyy",Locale.ENGLISH).format(new Date(e.date)).toUpperCase(Locale.ENGLISH);if(!period.equals(lastPeriod)){String periodStatus=period.equals(new SimpleDateFormat("MMMM yyyy",Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH))?" · OPEN PERIOD":" · PERIOD";content.addView(journalPeriodHeading(period+periodStatus));lastPeriod=period;}content.addView(journalEntryCard(e));shown++;}
    }
    protected TextView journalFilterPill(String text,boolean selected,Runnable onClick){TextView pill=label(text,13,selected?WHITE:MUTED,true);pill.setGravity(Gravity.CENTER);pill.setPadding(dp(12),dp(10),dp(12),dp(10));GradientDrawable surface=bg(selected?INK:getColor(R.color.background),28);if(!selected)surface.setStroke(dp(1),0xffd8ccb4);pill.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(selected?0x22ffffff:0x180e6b3c),surface,null));pill.setOnClickListener(v->onClick.run());return pill;}
    protected TextView journalPeriodHeading(String text){TextView heading=label(text,14,MUTED,true);heading.setLetterSpacing(.06f);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);lp.bottomMargin=dp(4);heading.setLayoutParams(lp);return heading;}
    protected String journalName(AccountingCore.Entry e){switch(e.journal==null?"":e.journal){case "ACH":return "Purchases";case "VEN":return "Sales";case "BAN":return "Bank";case "CAI":return "Cash";case "OD":return e.manual?"Manual OD":"Miscellaneous";case "OUV":return "Opening";case "CLO":return "Closing";case "SAL":return "Payroll";default:return e.journal==null?"Journal":e.journal;}}
    protected String journalNarration(AccountingCore.Entry e){String raw=e.narration==null?"":e.narration.trim();String[] parts=raw.split(" — ");String subject=parts.length>1?parts[1].split(" · ",2)[0].trim():"";String kind=e.sourceKind==null?"":e.sourceKind;switch(kind){case "INTAKE":case "INTAKE_CORRECTION":java.util.regex.Matcher grade=java.util.regex.Pattern.compile("\\b(PREMIUM|STANDARD|REJECT)\\b",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw);return "Cashew accepted"+(grade.find()?" — "+grade.group(1).substring(0,1)+grade.group(1).substring(1).toLowerCase(Locale.ENGLISH):"");case "SALE_INVOICE":return "Sale invoiced"+(subject.isEmpty()?"":" — "+subject);case "RECEIPT":return "Upfront received"+(subject.isEmpty()?"":" — "+subject);case "RECEIPT_REVERSAL":return "Receipt reversal"+(subject.isEmpty()?"":" — "+subject);case "DISPATCH":return "Lot dispatched";case "INTAKE_CORRECTION_REVERSAL":return "Intake cost reversed";case "EXPENSE_APPROVAL":{String[] fields=raw.split(" · ");String category=fields.length>0?plainCategory(fields[0]):"Expense";String payee=fields.length>1?fields[1].trim():"";return category+(payee.isEmpty()?"":" — "+payee);}case "EXPENSE_PAYMENT":case "EXPENSE_PAYMENT_REVERSAL":{String payee=raw.contains(" · ")?raw.substring(raw.lastIndexOf(" · ")+3).trim():"";return (kind.contains("REVERSAL")?"Payment reversed":"Payment recorded")+(payee.isEmpty()?"":" — "+payee);}case "EXPENSE_REVERSAL":return "Expense reversed";default:java.util.regex.Matcher id=java.util.regex.Pattern.compile("AFN-[A-Za-z0-9-]+(?:-[A-Za-z0-9-]+)*").matcher(raw);String cleaned=id.replaceAll("");cleaned=cleaned.replaceAll("(?i)\\s*·\\s*(?:KOR\\s+[^·]+|ledger carrying cost|supplier\\s+[^·]+)","").trim();return cleaned.isEmpty()?"Journal entry":cleaned;}}
    protected String plainCategory(String value){String text=value==null?"":value.trim();if(text.isEmpty())return "Expense";if(text.matches("[A-Z0-9_]+"))return ExpensePolicy.label(text);return text;}
    protected String journalLineLabel(AccountingCore.Entry entry,JsonObject line){String value=FinanceState.str(line,"label");if("EXPENSE_APPROVAL".equals(entry.sourceKind)&&value.startsWith("Expense · "))return "Expense · "+plainCategory(value.substring("Expense · ".length()));return value;}
    protected String journalShortLot(AccountingCore.Entry e){for(JsonElement item:e.lines){String ref=FinanceState.str(item.getAsJsonObject(),"lotRef");if(!ref.isEmpty())return shortAccountRef(ref);}return "";}
    protected String journalAccountPair(AccountingCore.Entry e){List<String> debits=new ArrayList<>(),credits=new ArrayList<>();for(JsonElement item:e.lines){JsonObject line=item.getAsJsonObject();String code=FinanceState.str(line,"code");if(num(line,"debit")>0&&!debits.contains(code))debits.add(code);if(num(line,"credit")>0&&!credits.contains(code))credits.add(code);}String dr=debits.isEmpty()?"—":android.text.TextUtils.join(", ",debits);String cr=credits.isEmpty()?"—":android.text.TextUtils.join(", ",credits);return "Dr "+dr+" / Cr "+cr;}
    protected View journalEntryCard(AccountingCore.Entry e){LinearLayout c=card(WHITE);c.setPadding(dp(18),dp(14),dp(18),dp(14));c.setMinimumHeight(dp(112));LinearLayout row=row();row.setGravity(Gravity.TOP);LinearLayout details=column();LinearLayout titleRow=row();titleRow.setGravity(Gravity.TOP);TextView narration=label(journalNarration(e),16,INK,true);titleRow.addView(narration,new LinearLayout.LayoutParams(0,-2,1));if(e.simulation){TextView sim=label("SIM",12,0xff735300,true);sim.setGravity(Gravity.CENTER);sim.setPadding(dp(9),dp(4),dp(9),dp(4));sim.setBackground(bg(AMBER,20));LinearLayout.LayoutParams simLp=new LinearLayout.LayoutParams(-2,-2);simLp.leftMargin=dp(6);titleRow.addView(sim,simLp);}details.addView(titleRow);LinearLayout meta=row();meta.setGravity(Gravity.CENTER_VERTICAL);String number=e.number==null||e.number.isEmpty()?"Number pending":e.number;TextView numberPill=label(number,12,0xff80601d,true);numberPill.setGravity(Gravity.CENTER);numberPill.setPadding(dp(10),dp(4),dp(10),dp(4));numberPill.setBackground(bg(AMBER,20));meta.addView(numberPill);TextView journal=label(journalName(e),13,MUTED,true);LinearLayout.LayoutParams journalLp=new LinearLayout.LayoutParams(-2,-2);journalLp.leftMargin=dp(5);meta.addView(journal,journalLp);details.addView(meta);String lot=journalShortLot(e);String pair=journalAccountPair(e);details.addView(label((lot.isEmpty()?"":lot+" · ")+pair,12,MUTED,false));row.addView(details,new LinearLayout.LayoutParams(0,-2,1));LinearLayout amount=column();amount.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);boolean balanced=entryIsBalanced(e);amount.addView(label(e.simulation?"—":FinanceDisplay.money(e.total),18,INK,true));amount.addView(label(e.simulation?"not counted":(e.total==0?"FCFA · balanced ✓":"FCFA · "+(balanced?"balanced ✓":"imbalance")),11,MUTED,true));row.addView(amount);c.addView(row);c.setOnClickListener(v->{selectedEntryId=e.id;accountingRoute="ENTRY";render();});return c;}
    protected boolean entryIsBalanced(AccountingCore.Entry e){long debit=0,credit=0;for(JsonElement item:e.lines){debit+=num(item.getAsJsonObject(),"debit");credit+=num(item.getAsJsonObject(),"credit");}return debit==credit;}
    protected AccountingCore.Entry findEntry(String id){for(AccountingCore.Entry e:accountingEntries)if(e.id.equals(id))return e;return null;}
}
