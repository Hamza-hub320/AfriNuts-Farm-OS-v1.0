package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "account_ledger", indices = {@Index(value = {"farmId", "code"}, unique = true)})
public class AccountEntity {
    @PrimaryKey @NonNull public String id = "";
    public long farmId;
    @NonNull public String code = "";
    @NonNull public String name = "";
    @NonNull public String label = "";
    @NonNull public String className = "";
    @NonNull public String type = "";
    @NonNull public String parent = "";
    public boolean active = true;
    public boolean posted;
}
