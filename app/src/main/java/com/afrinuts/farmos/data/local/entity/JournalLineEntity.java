package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "journal_lines_local", indices = {
        @Index(value = {"farmId", "entryId", "lineNumber"}, unique = true),
        @Index(value = {"farmId", "code"}),
        @Index(value = {"farmId", "lotRef"})
})
public class JournalLineEntity {
    @PrimaryKey(autoGenerate = true) public long id;
    public long farmId;
    @NonNull public String entryId = "";
    public int lineNumber;
    @NonNull public String code = "";
    @NonNull public String name = "";
    @NonNull public String label = "";
    public long debit;
    public long credit;
    @NonNull public String lotRef = "";
    @NonNull public String subledgerRef = "";
    @NonNull public String programme = "";
}
