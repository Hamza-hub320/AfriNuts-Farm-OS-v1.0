package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "journal_entries_local", indices = {
        @Index(value = {"farmId", "sourceId"}, unique = true),
        @Index(value = {"farmId", "journal", "fiscalYear"}),
        @Index(value = {"farmId", "date"})
})
public class JournalEntryEntity {
    @PrimaryKey @NonNull public String id = "";
    public long farmId;
    @NonNull public String number = "";
    @NonNull public String journal = "";
    public int fiscalYear;
    public long date;
    public long postedAt;
    @NonNull public String narration = "";
    @NonNull public String sourceId = "";
    @NonNull public String sourceKind = "";
    @NonNull public String actor = "";
    @NonNull public String capacity = "";
    @NonNull public String reversesId = "";
    @NonNull public String reason = "";
    public long total;
    public boolean simulation;
    public boolean manual;
    public boolean synced;
}
