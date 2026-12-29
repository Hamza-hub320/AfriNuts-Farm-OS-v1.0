package com.afrinuts.farmos.data.local.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Entity(tableName = "batch_traceability",
        foreignKeys = {
                @ForeignKey(
                        entity = FarmEntity.class,
                        parentColumns = "id",
                        childColumns = "farmId",
                        onDelete = ForeignKey.CASCADE
                ),
                @ForeignKey(
                        entity = QualityBatchEntity.class,
                        parentColumns = "id",
                        childColumns = "qualityBatchId",
                        onDelete = ForeignKey.CASCADE
                ),
                @ForeignKey(
                        entity = SupplierEntity.class,
                        parentColumns = "id",
                        childColumns = "supplierId",
                        onDelete = ForeignKey.SET_NULL
                ),
                @ForeignKey(
                        entity = RevenueEntity.class,
                        parentColumns = "id",
                        childColumns = "revenueId",
                        onDelete = ForeignKey.SET_NULL
                )
        },
        indices = {
                @Index(value = {"masterBatchId"}),
                @Index(value = {"qualityBatchId"}, unique = true)
        })
public class BatchTraceabilityEntity {

    @PrimaryKey(autoGenerate = true)
    private long id;

    // Core identifiers
    private String batchNumber;
    private long farmId;

    private Long revenueId;
    private Long qualityBatchId;
    private Long supplierId;

    // Denormalized fields for quick display
    private String supplierName;
    private String qualityGrade;

    // Sustainability & Certification
    private String certificationIds;
    private String sustainabilityMetrics;

    // Date tracking
    private long processingDate;
    private Long exportDate;

    private String digitalSignature;       // Full signature (FOS-SIG-{hash}-{timestamp})
    private String verificationHash;        // SHA-256 hash of the data
    private String verificationCode;        // Human-readable verification code
    private String verificationUrl;         // URL for verification
    private long signedAt;
    private int harvestYear;               // Harvest year (e.g., 2026)

    // Shipment details (from Revenue)
    private String buyer;
    private String destination;
    private double weightKg;
    private String grade;
    private double pricePerKg;
    private double totalAmount;

    private double rawWeightKg;           // Original raw cashew weight
    private double kernelWeightKg;        // Processed kernel weight (25% of raw)
    private double yieldPercentage;       // Yield percentage (e.g., 25%)

    private String processingLocation;      // Where processing occurred
    private String processingMethod;        // How it was processed
    private String processingFacility;      // Which facility
    private String shellingMethod;          // How shells were removed
    private String gradingMethod;           // How grading was performed

    // Documents
    private String documents;

    // Traceability
    private String traceabilityUrl;

    // Audit timestamps
    private long createdAt;
    private long updatedAt;
    private boolean isSynced;

    /**
     * F2 (migration 40→41): source of truth for bulk membership. Populated when
     * this row is included in a master batch. Nullable — a standalone traceability
     * record has no master. No FK: masters may be reassigned without cascading
     * here; the field is authoritative and the JSON views on the master are
     * derived from getChildrenOfMaster(masterBatchId) at write time.
     */
    private String masterBatchId;
    private Long duplicateOfTraceId;
    private String status;

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getDuplicateOfTraceId() { return duplicateOfTraceId; }
    public void setDuplicateOfTraceId(Long id) { duplicateOfTraceId = id; }

    // ========================================
    // Sustainability Metrics Inner Class
    // ========================================

    public static class SustainabilityMetrics {
        private boolean noChildLabor;
        private boolean farmOsMonitored;
        private boolean firebreakProtection;
        private boolean sustainableHarvesting;
        private long verifiedAt;
        private double qualityScore;

        public boolean isNoChildLabor() { return noChildLabor; }
        public void setNoChildLabor(boolean noChildLabor) { this.noChildLabor = noChildLabor; }

        public boolean isFarmOsMonitored() { return farmOsMonitored; }
        public void setFarmOsMonitored(boolean farmOsMonitored) { this.farmOsMonitored = farmOsMonitored; }

        public boolean isFirebreakProtection() { return firebreakProtection; }
        public void setFirebreakProtection(boolean firebreakProtection) { this.firebreakProtection = firebreakProtection; }

        public boolean isSustainableHarvesting() { return sustainableHarvesting; }
        public void setSustainableHarvesting(boolean sustainableHarvesting) { this.sustainableHarvesting = sustainableHarvesting; }

        public long getVerifiedAt() { return verifiedAt; }
        public void setVerifiedAt(long verifiedAt) { this.verifiedAt = verifiedAt; }

        public double getQualityScore() { return qualityScore; }
        public void setQualityScore(double qualityScore) { this.qualityScore = qualityScore; }

        public String toJson() {
            return new Gson().toJson(this);
        }

        public static SustainabilityMetrics fromJson(String json) {
            if (json == null || json.isEmpty()) return new SustainabilityMetrics();
            try {
                return new Gson().fromJson(json, SustainabilityMetrics.class);
            } catch (Exception e) {
                return new SustainabilityMetrics();
            }
        }

        public int getScore() {
            int score = 0;
            if (noChildLabor) score += 25;
            if (farmOsMonitored) score += 25;
            if (firebreakProtection) score += 25;
            if (sustainableHarvesting) score += 25;
            return score;
        }

        public String getFormattedVerifiedDate() {
            if (verifiedAt <= 0) return "Not verified";
            SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
            return sdf.format(new java.util.Date(verifiedAt));
        }
    }

    // ========================================
    // Documents Inner Class
    // ========================================

    public static class Documents {
        @SerializedName("qualityCertificate")
        private String qualityCertificate;      // Lab-issued quality certificate (upload only)

        @SerializedName("packingList")          // ✅ New dedicated field
        private String packingList;             // Packing List (Farm OS generated)

        @SerializedName("commercialInvoice")
        private String commercialInvoice;       // Commercial Invoice

        @SerializedName("phytoSanitary")
        private String phytoSanitary;           // Government issued

        @SerializedName("billOfLading")
        private String billOfLading;            // Shipping company issued

        @SerializedName("insuranceCertificate")
        private String insuranceCertificate;    // Insurance provider issued

        @SerializedName("additionalDocs")
        private List<String> additionalDocs;    // Any other documents

        // Getters and Setters
        public String getQualityCertificate() { return qualityCertificate; }
        public void setQualityCertificate(String qualityCertificate) {
            this.qualityCertificate = qualityCertificate;
        }

        public String getPackingList() { return packingList; }
        public void setPackingList(String packingList) {
            this.packingList = packingList;
        }

        public String getCommercialInvoice() { return commercialInvoice; }
        public void setCommercialInvoice(String commercialInvoice) {
            this.commercialInvoice = commercialInvoice;
        }

        public String getPhytoSanitary() { return phytoSanitary; }
        public void setPhytoSanitary(String phytoSanitary) {
            this.phytoSanitary = phytoSanitary;
        }

        public String getBillOfLading() { return billOfLading; }
        public void setBillOfLading(String billOfLading) {
            this.billOfLading = billOfLading;
        }

        public String getInsuranceCertificate() { return insuranceCertificate; }
        public void setInsuranceCertificate(String insuranceCertificate) {
            this.insuranceCertificate = insuranceCertificate;
        }

        public List<String> getAdditionalDocs() { return additionalDocs; }
        public void setAdditionalDocs(List<String> additionalDocs) {
            this.additionalDocs = additionalDocs;
        }

        public boolean hasDocuments() {
            return qualityCertificate != null ||
                    packingList != null ||
                    commercialInvoice != null ||
                    phytoSanitary != null ||
                    billOfLading != null ||
                    insuranceCertificate != null ||
                    (additionalDocs != null && !additionalDocs.isEmpty());
        }

        public String toJson() {
            return new Gson().toJson(this);
        }

        public static Documents fromJson(String json) {
            if (json == null || json.isEmpty()) return new Documents();
            try {
                return new Gson().fromJson(json, Documents.class);
            } catch (Exception e) {
                return new Documents();
            }
        }
    }

    // ========================================
    // Constructor
    // ========================================

    public BatchTraceabilityEntity(long farmId, String batchNumber, long processingDate,
                                   double weightKg, String grade, double pricePerKg) {
        this.farmId = farmId;
        this.batchNumber = batchNumber;
        this.processingDate = processingDate;
        this.weightKg = weightKg;
        this.grade = grade;
        this.pricePerKg = pricePerKg;
        this.totalAmount = weightKg * pricePerKg;

        long now = System.currentTimeMillis();
        this.createdAt = now;
        this.updatedAt = now;
        this.isSynced = false;

        // Build the public trace URL
        this.traceabilityUrl = generateTraceabilityUrl(batchNumber);
    }

    // ========================================
    // Getters and Setters
    // ========================================

    public String getDigitalSignature() { return digitalSignature; }
    public void setDigitalSignature(String digitalSignature) {
        this.digitalSignature = digitalSignature;
    }

    public String getVerificationHash() { return verificationHash; }
    public void setVerificationHash(String verificationHash) {
        this.verificationHash = verificationHash;
    }

    public String getVerificationCode() { return verificationCode; }
    public void setVerificationCode(String verificationCode) {
        this.verificationCode = verificationCode;
    }

    public String getVerificationUrl() { return verificationUrl; }
    public void setVerificationUrl(String verificationUrl) {
        this.verificationUrl = verificationUrl;
    }

    public long getSignedAt() { return signedAt; }
    public void setSignedAt(long signedAt) { this.signedAt = signedAt; }

    public boolean isVerified() {
        return digitalSignature != null && !digitalSignature.isEmpty();
    }

    public String getFormattedSignedDate() {
        if (signedAt <= 0) return "Not signed";
        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy HH:mm:ss", Locale.getDefault());
        return sdf.format(new java.util.Date(signedAt));
    }

    public double getRawWeightKg() { return rawWeightKg; }
    public void setRawWeightKg(double rawWeightKg) {
        this.rawWeightKg = rawWeightKg;
        calculateYieldPercentage();
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getBatchNumber() { return batchNumber; }
    public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }

    public long getFarmId() { return farmId; }
    public void setFarmId(long farmId) { this.farmId = farmId; }

    public Long getRevenueId() { return revenueId; }
    public void setRevenueId(Long revenueId) { this.revenueId = revenueId; }

    public Long getQualityBatchId() { return qualityBatchId; }
    public void setQualityBatchId(Long qualityBatchId) { this.qualityBatchId = qualityBatchId; }

    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }

    public String getSupplierName() { return supplierName; }
    public void setSupplierName(String supplierName) { this.supplierName = supplierName; }

    public String getQualityGrade() { return qualityGrade; }
    public void setQualityGrade(String qualityGrade) { this.qualityGrade = qualityGrade; }

    public String getCertificationIds() { return certificationIds; }
    public void setCertificationIds(String certificationIds) { this.certificationIds = certificationIds; }

    public String getSustainabilityMetrics() { return sustainabilityMetrics; }
    public void setSustainabilityMetrics(String sustainabilityMetrics) {
        this.sustainabilityMetrics = sustainabilityMetrics;
    }

    public SustainabilityMetrics getSustainabilityMetricsObject() {
        return SustainabilityMetrics.fromJson(sustainabilityMetrics);
    }

    public void setSustainabilityMetricsObject(SustainabilityMetrics metrics) {
        this.sustainabilityMetrics = metrics.toJson();
    }

    public String getMasterBatchId() { return masterBatchId; }
    public void setMasterBatchId(String masterBatchId) { this.masterBatchId = masterBatchId; }

    public long getProcessingDate() { return processingDate; }
    public void setProcessingDate(long processingDate) { this.processingDate = processingDate; }

    public Long getExportDate() { return exportDate; }
    public void setExportDate(Long exportDate) { this.exportDate = exportDate; }

    // ✅ GETTER AND SETTER FOR HARVEST YEAR
    public int getHarvestYear() { return harvestYear; }
    public void setHarvestYear(int harvestYear) { this.harvestYear = harvestYear; }

    public String getBuyer() { return buyer; }
    public void setBuyer(String buyer) { this.buyer = buyer; }

    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }

    public double getWeightKg() { return weightKg; }
    public void setWeightKg(double weightKg) {
        this.weightKg = weightKg;
        this.totalAmount = weightKg * this.pricePerKg;
    }

    public String getGrade() { return grade; }
    public void setGrade(String grade) { this.grade = grade; }

    public double getPricePerKg() { return pricePerKg; }
    public void setPricePerKg(double pricePerKg) {
        this.pricePerKg = pricePerKg;
        this.totalAmount = this.weightKg * pricePerKg;
    }

    public double getTotalAmount() { return totalAmount; }
    public void setTotalAmount(double totalAmount) { this.totalAmount = totalAmount; }

    public String getDocuments() { return documents; }
    public void setDocuments(String documents) { this.documents = documents; }

    public String getTraceabilityUrl() { return traceabilityUrl; }
    public void setTraceabilityUrl(String traceabilityUrl) { this.traceabilityUrl = traceabilityUrl; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public boolean isSynced() { return isSynced; }
    public void setSynced(boolean synced) { isSynced = synced; }

    public String getProcessingLocation() { return processingLocation; }
    public void setProcessingLocation(String processingLocation) {
        this.processingLocation = processingLocation;
    }

    public String getProcessingMethod() { return processingMethod; }
    public void setProcessingMethod(String processingMethod) {
        this.processingMethod = processingMethod;
    }

    public String getProcessingFacility() { return processingFacility; }
    public void setProcessingFacility(String processingFacility) {
        this.processingFacility = processingFacility;
    }

    public double get() { return kernelWeightKg; }
    public double getKernelWeightKg() { return kernelWeightKg; }
    public void setKernelWeightKg(double kernelWeightKg) {
        this.kernelWeightKg = kernelWeightKg;
        calculateYieldPercentage();
    }


    public double getYieldPercentage() { return yieldPercentage; }
    public void setYieldPercentage(double yieldPercentage) {
        this.yieldPercentage = yieldPercentage;
    }

    public String getShellingMethod() { return shellingMethod; }
    public void setShellingMethod(String shellingMethod) {
        this.shellingMethod = shellingMethod;
    }

    public String getGradingMethod() { return gradingMethod; }
    public void setGradingMethod(String gradingMethod) {
        this.gradingMethod = gradingMethod;
    }


    // ========================================
    // Helper Methods
    // ========================================

    private void calculateYieldPercentage() {
        if (rawWeightKg > 0 && kernelWeightKg > 0) {
            this.yieldPercentage = (kernelWeightKg / rawWeightKg) * 100;
        }
    }

    public boolean hasProcessingDetails() {
        return rawWeightKg > 0 || kernelWeightKg > 0 ||
                processingMethod != null || processingFacility != null;
    }

    public String getFormattedProcessingDate() {
        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
        return sdf.format(new java.util.Date(processingDate));
    }

    public String getFormattedExportDate() {
        if (exportDate == null || exportDate <= 0) return "Not exported";
        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
        return sdf.format(new java.util.Date(exportDate));
    }

    public String getFormattedTotal() {
        return String.format(Locale.getDefault(), "%,.0f XOF", totalAmount);
    }

    public String getFormattedWeight() {
        return String.format(Locale.getDefault(), "%,.0f kg", weightKg);
    }

    public String getFormattedPrice() {
        return String.format(Locale.getDefault(), "%,.0f XOF/kg", pricePerKg);
    }

    public String getFormattedYield() {
        if (yieldPercentage > 0) {
            return String.format(Locale.getDefault(), "%.1f%%", yieldPercentage);
        } else if (weightKg > 0 && kernelWeightKg > 0) {
            // Calculate on the fly if not stored
            double yield = (kernelWeightKg / weightKg) * 100;
            return String.format(Locale.getDefault(), "%.1f%%", yield);
        }
        return "0%";
    }

    public Documents getDocumentsObject() {
        return Documents.fromJson(documents);
    }

    public void setDocumentsObject(Documents docs) {
        this.documents = docs.toJson();
    }

    public boolean hasDocuments() {
        return getDocumentsObject().hasDocuments();
    }



    public String generateTraceabilityUrl(String batchNumber) {
        return "https://www.afrinutsexport.com/trace?batchId=" + batchNumber;
    }

    public String getQrCodeUrl() {
        if (traceabilityUrl != null && !traceabilityUrl.isEmpty()) {
            return traceabilityUrl;
        }
        return "https://www.afrinutsexport.com/trace?batchId=" + batchNumber;
    }

    /** Planned export date only. Do not use this value as dispatch/export status. */
    @Deprecated
    public boolean isExported() {
        return exportDate != null && exportDate > 0;
    }

    // ✅ Extract sustainability metrics from QualityBatchEntity
    public static SustainabilityMetrics extractSustainabilityMetrics(QualityBatchEntity batch) {
        SustainabilityMetrics metrics = new SustainabilityMetrics();
        if (batch != null) {
            metrics.setNoChildLabor(batch.isNoChildLabor());
            metrics.setFarmOsMonitored(batch.isFarmOsMonitored());
            metrics.setFirebreakProtection(batch.isFirebreakProtection());
            metrics.setSustainableHarvesting(batch.isSustainableHarvesting());
            metrics.setVerifiedAt(batch.getVerifiedAt());
            metrics.setQualityScore(batch.getQualityScore());
        }
        return metrics;
    }
}
