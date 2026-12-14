package com.afrinuts.farmos.ui.plant;

import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.List;

/** Consistent grade labels for batches that have an audited re-grade. */
final class BatchGradeDisplay {
    private BatchGradeDisplay() { }

    static String intake(QualityBatchEntity batch) {
        if (batch == null) return "—";
        if (batch.getRegradeGrade() != null) {
            return "Intake: " + display(batch.getIntakeGrade())
                    + " · Re-graded: " + display(batch.getRegradeGrade());
        }
        return display(batch.getIntakeGrade() == null ? batch.getQualityGrade() : batch.getIntakeGrade());
    }

    static String quality(QualityBatchEntity batch) {
        if (batch == null) return "—";
        if (batch.getRegradeGrade() != null) {
            return "Intake: " + display(batch.getIntakeGrade())
                    + " · Re-graded: " + display(batch.getRegradeGrade());
        }
        return display(batch.getQualityGrade());
    }

    static String mainKernelGrade(List<StageRecordEntity> records) {
        if (records == null) return "—";
        StageRecordEntity grading = null;
        for (StageRecordEntity record : records) {
            if (record != null && record.getStage() == 8) { grading = record; break; }
        }
        if (grading == null || grading.getStageDataJson() == null || grading.getStageDataJson().trim().isEmpty()) return "—";
        try {
            JsonObject outer = JsonParser.parseString(grading.getStageDataJson()).getAsJsonObject();
            String key = "Grade mix JSON (colour → shape → size)";
            String raw = outer.has(key) ? outer.get(key).getAsString() : grading.getStageDataJson();
            JsonObject mix = JsonParser.parseString(raw).getAsJsonObject();
            String[] grades = {"W180", "W240", "W320", "W450", "Broken", "Splits"};
            double largest = 0;
            String main = "—";
            for (String grade : grades) {
                if (!mix.has(grade) || mix.get(grade).isJsonNull()) continue;
                double amount = mix.get(grade).getAsDouble();
                if (amount > largest) { largest = amount; main = grade; }
            }
            return main;
        } catch (Exception ignored) {
            return "—";
        }
    }

    private static String display(QualityBatchEntity.QualityGrade grade) {
        return grade == null ? "—" : grade.getDisplayName();
    }
}
