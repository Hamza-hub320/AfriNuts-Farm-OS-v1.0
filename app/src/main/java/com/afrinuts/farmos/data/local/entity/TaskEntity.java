package com.afrinuts.farmos.data.local.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.PrimaryKey;

@Entity(tableName = "tasks",
        foreignKeys = {
                @ForeignKey(
                        entity = FarmEntity.class,
                        parentColumns = "id",
                        childColumns = "farmId",
                        onDelete = ForeignKey.CASCADE
                ),
                @ForeignKey(
                        entity = BlockEntity.class,
                        parentColumns = "id",
                        childColumns = "blockId",
                        onDelete = ForeignKey.SET_NULL
                )
        })
public class TaskEntity {

    @PrimaryKey(autoGenerate = true)
    private long id;

    private long farmId;
    private Long blockId;  // null for farm-wide tasks

    private String title;
    private String description;

    private TaskStatus status;
    private TaskType type;

    private long dueDate;
    private Long completedDate;  // null if not completed
    /**
     * 42: work-already-done support. Nullable — null means "no start recorded",
     * which keeps every pre-42 row valid. A task with startDate set and status
     * COMPLETED is a backdated task: the real work window is
     * [startDate, completedDate], both supplied by the user at creation.
     */
    private Long startDate;
    @androidx.annotation.Nullable private String workArea;
    @androidx.annotation.Nullable private String createdByUid;

    // Audit timestamps
    private long createdAt;
    private long updatedAt;

    public enum TaskStatus {
        PENDING("Pending", "Not started"),
        IN_PROGRESS("In Progress", "Currently being worked on"),
        COMPLETED("Completed", "Finished successfully"),
        CANCELLED("Cancelled", "No longer needed");

        private final String displayName;
        private final String description;

        TaskStatus(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String getDisplayName() { return displayName; }
        public String getDescription() { return description; }
    }

    public enum TaskType {
        CLEARING("Land Clearing", "Clear land for planting"),
        PLOWING("Plowing", "Prepare soil"),
        PLANTING("Planting", "Plant cashew trees"),
        REPLACEMENT("Replacement", "Replace dead trees"),
        FERTILIZING("Fertilizing", "Apply fertilizer"),
        PRUNING("Pruning", "Prune trees"),
        WEEDING("Weeding", "Remove weeds"),
        HARVEST("Harvest", "Harvest cashews"),
        IRRIGATION("Irrigation", "Water management"),
        LOADING("Loading", "Load goods at the NDC"),
        UNLOADING("Unloading", "Unload goods at the NDC"),
        CLEANING("Cleaning", "Clean NDC areas and equipment"),
        CONTRACTOR_WORK("Contractor Work", "Temporary or contractor work"),
        MAINTENANCE("Maintenance", "General maintenance"),
        OTHER("Other", "Miscellaneous tasks");

        private final String displayName;
        private final String description;

        TaskType(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String getDisplayName() { return displayName; }
        public String getDescription() { return description; }
        @Override public String toString() { return displayName; }

        public static TaskType[] forArea(String area) {
            if ("NDC".equalsIgnoreCase(area == null ? "" : area.trim())) {
                return new TaskType[]{LOADING, UNLOADING, CLEANING, MAINTENANCE, CONTRACTOR_WORK, OTHER};
            }
            return new TaskType[]{CLEARING, PLOWING, PLANTING, REPLACEMENT, FERTILIZING,
                    PRUNING, WEEDING, HARVEST, IRRIGATION, MAINTENANCE, OTHER};
        }

        public static boolean belongsToArea(TaskType type, String area) {
            if (type == null) return false;
            for (TaskType allowed : forArea(area)) if (allowed == type) return true;
            return false;
        }

        public static TaskType fromStoredName(String value, String source) {
            if (value != null) {
                try { return valueOf(value); }
                catch (IllegalArgumentException ignored) { }
            }
            android.util.Log.w("TaskEntity", "Unknown task type '" + value + "' from " + source + "; displaying as OTHER");
            return OTHER;
        }
    }

    // Constructor
    public TaskEntity(long farmId, Long blockId, String title, String description,
                      TaskType type, TaskStatus status, long dueDate) {
        this.farmId = farmId;
        this.blockId = blockId;
        this.title = title;
        this.description = description;
        this.type = type;
        this.status = status;
        this.dueDate = dueDate;
        this.completedDate = null;

        long now = System.currentTimeMillis();
        this.createdAt = now;
        this.updatedAt = now;
    }

    // Getters and Setters
    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getFarmId() { return farmId; }
    public void setFarmId(long farmId) { this.farmId = farmId; }

    public Long getBlockId() { return blockId; }
    public void setBlockId(Long blockId) {
        this.blockId = blockId;
    }

    public String getTitle() { return title; }
    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() { return description; }
    public void setDescription(String description) {
        this.description = description;
    }

    public TaskStatus getStatus() { return status; }
    public void setStatus(TaskStatus status) {
        this.status = status;
        if (status == TaskStatus.COMPLETED && completedDate == null) {
            this.completedDate = System.currentTimeMillis();
        }
    }

    public Long getStartDate() { return startDate; }
    public void setStartDate(Long startDate) {
        this.startDate = startDate;
    }
    @androidx.annotation.Nullable public String getWorkArea() { return workArea; }
    public void setWorkArea(@androidx.annotation.Nullable String workArea) { this.workArea = workArea; }
    @androidx.annotation.Nullable public String getCreatedByUid() { return createdByUid; }
    public void setCreatedByUid(@androidx.annotation.Nullable String createdByUid) { this.createdByUid = createdByUid; }

    public TaskType getType() { return type; }
    public void setType(TaskType type) {
        this.type = type;
    }

    public long getDueDate() { return dueDate; }
    public void setDueDate(long dueDate) {
        this.dueDate = dueDate;
    }

    public Long getCompletedDate() { return completedDate; }
    public void setCompletedDate(Long completedDate) {
        this.completedDate = completedDate;
    }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    // Helper methods
    public boolean isCompleted() {
        return status == TaskStatus.COMPLETED;
    }

    public boolean isOverdue() {
        if (isCompleted()) return false;
        return System.currentTimeMillis() > dueDate;
    }

    public String getFormattedDueDate() {
        java.text.SimpleDateFormat sdf =
                new java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.getDefault());
        return sdf.format(new java.util.Date(dueDate));
    }

    public String getBlockDisplay() {
        if (blockId == null) {
            return "NDC".equalsIgnoreCase(workArea == null ? "" : workArea.trim()) ? "NDC-Wide" : "Farm-Wide";
        } else {
            return "Block #" + blockId;
        }
    }
}
