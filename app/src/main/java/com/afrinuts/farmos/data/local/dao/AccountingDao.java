package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;
import com.afrinuts.farmos.data.local.entity.AccountEntity;
import com.afrinuts.farmos.data.local.entity.JournalEntryEntity;
import com.afrinuts.farmos.data.local.entity.JournalLineEntity;
import java.util.List;

@Dao
public abstract class AccountingDao {
    @Query("SELECT * FROM account_ledger WHERE farmId=:farm ORDER BY code") public abstract List<AccountEntity> accounts(long farm);
    @Query("SELECT * FROM account_ledger WHERE farmId=:farm AND id=:id LIMIT 1") public abstract AccountEntity account(long farm,String id);
    @Query("SELECT * FROM account_ledger WHERE farmId=:farm AND code=:code LIMIT 1") public abstract AccountEntity accountByCode(long farm,String code);
    @Insert(onConflict=OnConflictStrategy.IGNORE) public abstract long insertAccount(AccountEntity a);
    @Insert(onConflict=OnConflictStrategy.REPLACE) public abstract void replaceAccount(AccountEntity a);
    @Query("UPDATE account_ledger SET active=0 WHERE farmId=:farm AND code=:code") public abstract int deactivate(long farm,String code);
    @Query("UPDATE account_ledger SET active=1 WHERE farmId=:farm AND code=:code") public abstract int reactivate(long farm,String code);
    @Query("UPDATE account_ledger SET posted=1 WHERE farmId=:farm AND code=:code") public abstract int markPosted(long farm,String code);
    @Query("SELECT * FROM journal_entries_local WHERE farmId=:farm ORDER BY date DESC, postedAt DESC") public abstract List<JournalEntryEntity> entries(long farm);
    @Query("SELECT * FROM journal_entries_local WHERE farmId=:farm AND id=:id LIMIT 1") public abstract JournalEntryEntity entry(long farm,String id);
    @Query("SELECT * FROM journal_entries_local WHERE farmId=:farm AND sourceId=:source LIMIT 1") public abstract JournalEntryEntity bySource(long farm,String source);
    @Query("SELECT * FROM journal_entries_local WHERE farmId=:farm AND journal=:journal AND fiscalYear=:year") public abstract List<JournalEntryEntity> entriesForSequence(long farm,String journal,int year);
    @Query("SELECT * FROM journal_lines_local WHERE farmId=:farm AND entryId=:entry ORDER BY lineNumber") public abstract List<JournalLineEntity> lines(long farm,String entry);
    @Query("SELECT * FROM journal_lines_local WHERE farmId=:farm AND code=:code ORDER BY entryId,lineNumber") public abstract List<JournalLineEntity> linesForAccount(long farm,String code);
    @Query("SELECT COALESCE(SUM(debit-credit),0) FROM journal_lines_local WHERE farmId=:farm AND code=:code AND lotRef=:lot") public abstract long lotBalance(long farm,String code,String lot);
    @Insert(onConflict=OnConflictStrategy.IGNORE) public abstract long insertEntry(JournalEntryEntity e);
    @Insert(onConflict=OnConflictStrategy.IGNORE) public abstract long insertLine(JournalLineEntity l);
    @Query("UPDATE journal_entries_local SET number=:number,synced=1 WHERE farmId=:farm AND id=:id") public abstract void markSynced(long farm,String id,String number);
    @Transaction public void saveEntry(JournalEntryEntity entry,List<JournalLineEntity> lines) {
        long inserted=insertEntry(entry);
        if(inserted<0) return;
        for(JournalLineEntity line:lines) insertLine(line);
    }
}
