package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Farm-configurable expense category. The scope JSON contains finance capacities, never user ids. */
@Entity(tableName = "expense_categories", primaryKeys = {"farmId", "key"})
public class ExpenseCategoryEntity {
    @NonNull public String key = "";
    public long farmId;
    @NonNull public String name = "";
    @NonNull public String accountCode = "";
    public boolean evidenceRequired;
    public boolean lotAllocatable;
    public boolean autoApprovalEnabled = true;
    public boolean active = true;
    public int sortOrder;
    @NonNull public String recorderScopesJson = "[]";
    @NonNull public String travelRatesJson = "{}";
    public boolean hasPostedExpenses;
}
