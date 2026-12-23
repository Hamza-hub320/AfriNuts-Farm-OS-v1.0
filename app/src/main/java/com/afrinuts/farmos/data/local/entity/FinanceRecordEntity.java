package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** Immutable financial event payloads and per-user read caches. Only sync status changes. */
@Entity(tableName = "finance_records", indices = {@Index(value={"farmId","saleId"}), @Index(value={"farmId","kind"})})
public class FinanceRecordEntity {
    @PrimaryKey @NonNull public String id = "";
    public long farmId;
    @NonNull public String saleId = "";
    @NonNull public String kind = "";
    @NonNull public String payloadJson = "";
    public boolean synced;
}
