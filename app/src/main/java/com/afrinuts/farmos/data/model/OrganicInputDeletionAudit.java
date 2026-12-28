package com.afrinuts.farmos.data.model;

/** Immutable audit payload retained locally until its Firestore create is synced. */
public class OrganicInputDeletionAudit {
    public String inputId;
    public String certificationId;
    public long farmId;
    public String inputName;
    public String inputType;
    public long applicationDate;
    public Double quantity;
    public String unit;
    public String blockId;
    public String operator;
    public boolean certificationCompliance;
    public String reason;
    public String deletedByName;
    public String deletedByUid;
    public String deletedByRole;
    public long deletedAt;
}
