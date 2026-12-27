package com.afrinuts.farmos.data.local.database;

import android.database.Cursor;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.Instant;
import java.time.ZoneId;

/** Copies F2 ledger rows into indexed tables without changing F1 event rows. */
public final class Migration78To79 extends Migration {
    public Migration78To79() { super(78,79); }
    @Override public void migrate(SupportSQLiteDatabase db) {
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN purchasePricePerKgFcfa INTEGER NOT NULL DEFAULT 0");
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN purchaseAmountFcfa INTEGER NOT NULL DEFAULT 0");
        db.execSQL("ALTER TABLE quality_batches ADD COLUMN simulation INTEGER NOT NULL DEFAULT 0");
        db.execSQL("CREATE TABLE IF NOT EXISTS account_ledger (id TEXT NOT NULL, farmId INTEGER NOT NULL, code TEXT NOT NULL, name TEXT NOT NULL, label TEXT NOT NULL, className TEXT NOT NULL, type TEXT NOT NULL, parent TEXT NOT NULL, active INTEGER NOT NULL, posted INTEGER NOT NULL, PRIMARY KEY(id))");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_account_ledger_farmId_code ON account_ledger(farmId, code)");
        db.execSQL("CREATE TABLE IF NOT EXISTS journal_entries_local (id TEXT NOT NULL, farmId INTEGER NOT NULL, number TEXT NOT NULL, journal TEXT NOT NULL, fiscalYear INTEGER NOT NULL, date INTEGER NOT NULL, postedAt INTEGER NOT NULL, narration TEXT NOT NULL, sourceId TEXT NOT NULL, sourceKind TEXT NOT NULL, actor TEXT NOT NULL, capacity TEXT NOT NULL, reversesId TEXT NOT NULL, reason TEXT NOT NULL, total INTEGER NOT NULL, simulation INTEGER NOT NULL, manual INTEGER NOT NULL, synced INTEGER NOT NULL, PRIMARY KEY(id))");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_journal_entries_local_farmId_sourceId ON journal_entries_local(farmId, sourceId)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_journal_entries_local_farmId_journal_fiscalYear ON journal_entries_local(farmId, journal, fiscalYear)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_journal_entries_local_farmId_date ON journal_entries_local(farmId, date)");
        db.execSQL("CREATE TABLE IF NOT EXISTS journal_lines_local (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, farmId INTEGER NOT NULL, entryId TEXT NOT NULL, lineNumber INTEGER NOT NULL, code TEXT NOT NULL, name TEXT NOT NULL, label TEXT NOT NULL, debit INTEGER NOT NULL, credit INTEGER NOT NULL, lotRef TEXT NOT NULL, subledgerRef TEXT NOT NULL, programme TEXT NOT NULL)");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_journal_lines_local_farmId_entryId_lineNumber ON journal_lines_local(farmId, entryId, lineNumber)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_journal_lines_local_farmId_code ON journal_lines_local(farmId, code)");
        db.execSQL("CREATE INDEX IF NOT EXISTS index_journal_lines_local_farmId_lotRef ON journal_lines_local(farmId, lotRef)");
        try (Cursor c = db.query("SELECT id,farmId,kind,payloadJson,synced FROM finance_records WHERE kind IN ('ACCOUNT','JOURNAL')")) {
            while (c.moveToNext()) {
                String id=c.getString(0), kind=c.getString(2), raw=c.getString(3);long farm=c.getLong(1);boolean synced=c.getInt(4)!=0;
                try {
                    JSONObject o=new JSONObject(raw == null ? "{}" : raw);
                    if("ACCOUNT".equals(kind)) {
                        db.execSQL("INSERT OR REPLACE INTO account_ledger(id,farmId,code,name,label,className,type,parent,active,posted) VALUES(?,?,?,?,?,?,?,?,?,?)",
                            new Object[]{id,farm,str(o,"code"),str(o,"name"),str(o,"label"),str(o,"className"),str(o,"type"),str(o,"parent"),bool(o,"active",true)?1:0,bool(o,"posted",false)?1:0});
                        db.execSQL("UPDATE sync_queue SET entityType='accounting_account' WHERE entityType='finance_record' AND entityStringId=?",new Object[]{id});
                    } else {
                        long date=num(o,"date"),postedAt=num(o,"postedAt");String journal=str(o,"journal"),source=str(o,"sourceId");
                        if(source.isEmpty())source="legacy:"+id;
                        int year=date>0?Instant.ofEpochMilli(date).atZone(ZoneId.systemDefault()).getYear():0;
                        db.execSQL("INSERT OR REPLACE INTO journal_entries_local(id,farmId,number,journal,fiscalYear,date,postedAt,narration,sourceId,sourceKind,actor,capacity,reversesId,reason,total,simulation,manual,synced) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                            new Object[]{id,farm,str(o,"number"),journal,year,date,postedAt,str(o,"narration"),source,str(o,"sourceKind"),str(o,"actor"),str(o,"capacity"),str(o,"reversesId"),str(o,"reason"),num(o,"total"),bool(o,"simulation",false)?1:0,bool(o,"manual",false)?1:0,synced?1:0});
                        JSONArray lines=o.optJSONArray("lines");
                        if(lines!=null)for(int i=0;i<lines.length();i++){
                            JSONObject l=lines.optJSONObject(i);if(l==null)continue;
                            db.execSQL("INSERT OR REPLACE INTO journal_lines_local(farmId,entryId,lineNumber,code,name,label,debit,credit,lotRef,subledgerRef,programme) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                                new Object[]{farm,id,i,str(l,"code"),str(l,"name"),str(l,"label"),num(l,"debit"),num(l,"credit"),str(l,"lotRef"),str(l,"subledgerRef"),str(l,"programme")});
                        }
                        db.execSQL("UPDATE sync_queue SET entityType='accounting_journal' WHERE entityType='finance_record' AND entityStringId=?",new Object[]{id});
                    }
                } catch (Exception ignored) { /* Keep malformed legacy rows available for manual recovery. */ }
            }
        }
    }
    private static String str(JSONObject o,String k){return o.isNull(k)?"":o.optString(k,"");}
    private static long num(JSONObject o,String k){return o.optLong(k,0);}
    private static boolean bool(JSONObject o,String k,boolean fallback){return o.has(k)?o.optBoolean(k,fallback):fallback;}
}
