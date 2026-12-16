package com.afrinuts.farmos.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** A measured processing stage recorded against an existing RCN batch. */
@Entity(tableName = "processing_stage_records")
public class StageRecordEntity {
    @PrimaryKey @NonNull private String id = "";
    private String batchId = "";
    private String processingPickId;
    private int stage;
    private double inputWeightKg;
    private double outputWeightKg;
    private double lossKg;
    private Double moisturePct;
    private String operatorId = "";
    private String operatorName = "";
    private String shift = "";
    private String machine = "";
    private long date;
    private int lotAgeDays;
    private long createdAt;
    private long updatedAt;
    private String stageDataJson = "{}";
    private String correctionsJson = "[]";
    private String fifoOverrideJson = "{}";
    public String getProcessingPickId() { return processingPickId; }
    public void setProcessingPickId(String value) { processingPickId = value; }
    public StageRecordEntity() {}
    @NonNull public String getId() { return id; }
    public void setId(@NonNull String v) { id = v; }
    public String getBatchId() { return batchId; }
    public void setBatchId(String v) { batchId = v; }
    public int getStage() { return stage; }
    public void setStage(int v) { stage = v; }
    public double getInputWeightKg() { return inputWeightKg; }
    public void setInputWeightKg(double v) { inputWeightKg = v; }
    public double getOutputWeightKg() { return outputWeightKg; }
    public void setOutputWeightKg(double v) { outputWeightKg = v; }
    public double getLossKg() { return lossKg; }
    public void setLossKg(double v) { lossKg = v; }
    public Double getMoisturePct() { return moisturePct; }
    public void setMoisturePct(Double v) { moisturePct = v; }
    public String getOperatorId() { return operatorId; }
    public void setOperatorId(String v) { operatorId = v; }
    public String getOperatorName() { return operatorName; }
    public void setOperatorName(String v) { operatorName = v; }
    public String getShift() { return shift; }
    public void setShift(String v) { shift = v; }
    public String getMachine() { return machine; }
    public void setMachine(String v) { machine = v; }
    public long getDate() { return date; }
    public void setDate(long v) { date = v; }
    public int getLotAgeDays() { return lotAgeDays; }
    public void setLotAgeDays(int v) { lotAgeDays = v; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long v) { createdAt = v; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long v) { updatedAt = v; }
    public String getStageDataJson() { return stageDataJson; }
    public void setStageDataJson(String v) { stageDataJson = v; }
    public String getCorrectionsJson() { return correctionsJson; }
    public void setCorrectionsJson(String v) { correctionsJson = v; }
    public String getFifoOverrideJson() { return fifoOverrideJson; }
    public void setFifoOverrideJson(String v) { fifoOverrideJson = v; }
}
