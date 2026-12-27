package com.afrinuts.farmos.data.entity;

import android.database.Cursor;
import androidx.sqlite.db.SupportSQLiteDatabase;
import com.afrinuts.farmos.data.local.database.Migration78To79;
import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class Migration78To79Test {
    @Test public void copiesAccountAndJournalLinesAndKeepsSourceRows() {
        SupportSQLiteDatabase db=mock(SupportSQLiteDatabase.class);Cursor c=mock(Cursor.class);
        List<String> sql=new ArrayList<>();final int[] row={-1};
        when(db.query(contains("FROM finance_records"))).thenReturn(c);
        when(c.moveToNext()).thenAnswer(inv->{row[0]++;return row[0]<2;});
        when(c.getString(0)).thenAnswer(inv->row[0]==0?"account:1:411":"entry-1");
        when(c.getLong(1)).thenReturn(1L);
        when(c.getString(2)).thenAnswer(inv->row[0]==0?"ACCOUNT":"JOURNAL");
        when(c.getString(3)).thenAnswer(inv->row[0]==0
                ?"{\"code\":\"411\",\"name\":\"Buyers\",\"label\":\"Clients\",\"className\":\"4\",\"type\":\"4\",\"active\":true}"
                :"{\"number\":\"VEN-2027-001\",\"journal\":\"VEN\",\"date\":1798761600000,\"sourceId\":\"SALE_INVOICE:s1\",\"lines\":[{\"code\":\"411\",\"debit\":100,\"lotRef\":\"LOT-1\"},{\"code\":\"701\",\"credit\":100}]}" );
        when(c.getInt(4)).thenReturn(1);
        doAnswer(inv->{sql.add(inv.getArgument(0));return null;}).when(db).execSQL(anyString());
        doAnswer(inv->{sql.add(inv.getArgument(0));return null;}).when(db).execSQL(anyString(),any(Object[].class));
        new Migration78To79().migrate(db);
        assertTrue(sql.stream().anyMatch(s->s.startsWith("INSERT OR REPLACE INTO account_ledger")));
        assertTrue(sql.stream().anyMatch(s->s.startsWith("INSERT OR REPLACE INTO journal_entries_local")));
        assertTrue(sql.stream().anyMatch(s->s.startsWith("INSERT OR REPLACE INTO journal_lines_local")));
        assertFalse("source finance record is retained after the reviewer rejected deletion",sql.stream().anyMatch(s->s.startsWith("DELETE FROM finance_records")));
    }
}
