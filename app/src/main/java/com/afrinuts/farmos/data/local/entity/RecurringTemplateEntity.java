package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** Durable recurring instruction. Recorder identity is a finance capacity only, never a user. */
@Entity(tableName = "recurring_templates", indices = {@Index(value = {"farmId", "recorderCapacity"})})
public class RecurringTemplateEntity {
    @PrimaryKey @NonNull public String id = "";
    public long farmId;
    @NonNull public String title = "";
    @NonNull public String categoryKey = "";
    @NonNull public String payeeName = "";
    public long guideAmount;
    @NonNull public String guideNote = "";
    @NonNull public String frequency = "Monthly";
    @NonNull public String firstDueDate = "";
    @NonNull public String nextDueDate = "";
    @NonNull public String endDate = "";
    @NonNull public String recorderCapacity = "";
    @NonNull public String allocation = "None";
    public boolean evidenceRequired;
    @NonNull public String contractAttachment = "";
    @NonNull public String authorisationRef = "";
    @NonNull public String status = "ACTIVE";
    @NonNull public String historyJson = "[]";
    @NonNull public String lastDraftDueDate = "";
    public long createdAt;
    public long updatedAt;
    @NonNull public String createdByUid = "";
    @NonNull public String updatedByUid = "";
    public boolean synced;
}
