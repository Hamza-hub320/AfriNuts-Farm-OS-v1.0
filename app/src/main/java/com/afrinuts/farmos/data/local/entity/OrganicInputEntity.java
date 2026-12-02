package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.afrinuts.farmos.utils.DateFormatter;

@Entity(tableName = "organic_inputs",
        foreignKeys = {
                @ForeignKey(entity = CertificationEntity.class, parentColumns = "certificationId",
                        childColumns = "certificationId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = FarmEntity.class, parentColumns = "id",
                        childColumns = "farmId", onDelete = ForeignKey.CASCADE)
        },
        indices = {@Index(value = {"certificationId"})})
public class OrganicInputEntity {
    @NonNull @PrimaryKey private String inputId = "";
    @NonNull private String certificationId = "";
    private String certificationName;
    private InputType inputType = InputType.FERTILIZER;
    @NonNull private String inputName = "";
    private String inputSource;
    private long applicationDate;
    private String blockId;
    private Double quantity;
    private String unit;
    private String operatorId;
    private boolean certificationCompliance;
    private long approvalDate;
    private String documentUrl;
    private long farmId;
    private long createdAt;
    private long updatedAt;
    private boolean isSynced;

    public enum InputType {
        FERTILIZER("Fertilizer"), PESTICIDE("Pesticide"), SOIL_AMENDMENT("Soil Amendment"),
        SEED("Seed"), WATER_TREATMENT("Water Treatment");
        private final String displayName;
        InputType(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
    }

    public OrganicInputEntity() {
        createdAt = System.currentTimeMillis();
        updatedAt = createdAt;
        isSynced = false;
    }

    @NonNull public String getInputId() { return inputId; }
    public void setInputId(@NonNull String inputId) { this.inputId = inputId; }
    @NonNull public String getCertificationId() { return certificationId; }
    public void setCertificationId(@NonNull String certificationId) { this.certificationId = certificationId; }
    public String getCertificationName() { return certificationName; }
    public void setCertificationName(String certificationName) { this.certificationName = certificationName; }
    public InputType getInputType() { return inputType; }
    public void setInputType(InputType inputType) { this.inputType = inputType; }
    @NonNull public String getInputName() { return inputName; }
    public void setInputName(@NonNull String inputName) { this.inputName = inputName; }
    public String getInputSource() { return inputSource; }
    public void setInputSource(String inputSource) { this.inputSource = inputSource; }
    public long getApplicationDate() { return applicationDate; }
    public void setApplicationDate(long applicationDate) { this.applicationDate = applicationDate; }
    public String getFormattedApplicationDate() { return DateFormatter.formatDateOrDash(applicationDate); }
    public String getBlockId() { return blockId; }
    public void setBlockId(String blockId) { this.blockId = blockId; }
    public Double getQuantity() { return quantity; }
    public void setQuantity(Double quantity) { this.quantity = quantity; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public String getOperatorId() { return operatorId; }
    public void setOperatorId(String operatorId) { this.operatorId = operatorId; }
    public boolean isCertificationCompliance() { return certificationCompliance; }
    public void setCertificationCompliance(boolean certificationCompliance) { this.certificationCompliance = certificationCompliance; }
    public long getApprovalDate() { return approvalDate; }
    public void setApprovalDate(long approvalDate) { this.approvalDate = approvalDate; }
    public String getFormattedApprovalDate() { return DateFormatter.formatDateOrDash(approvalDate); }
    public String getDocumentUrl() { return documentUrl; }
    public void setDocumentUrl(String documentUrl) { this.documentUrl = documentUrl; }
    public long getFarmId() { return farmId; }
    public void setFarmId(long farmId) { this.farmId = farmId; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
    public boolean isSynced() { return isSynced; }
    public void setSynced(boolean synced) { isSynced = synced; }
}
