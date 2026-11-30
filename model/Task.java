package com.studysync.model;

public class Task {
    // Fields
    private int taskId;
    private int userId;
    private String title;
    private String description;
    private String dueDate;
    private String status;
    private String priority;
    private boolean isImmediate;
    private Integer durationEstimate;
    private Integer parentTaskId;

    // Constructor
    public Task(int taskId, int userId, String title, String description,
                String dueDate, String status, boolean isImmediate,
                Integer durationEstimate, Integer parentTaskId) {

        this.taskId = taskId;
        this.userId = userId;
        this.title = title;
        this.description = description;
        this.dueDate = dueDate;
        this.status = status;
        this.isImmediate = isImmediate;
        this.durationEstimate = durationEstimate;
        this.parentTaskId = parentTaskId;
    }
    
public Task(int taskId, String title, String description,
            String dueDate, String status, boolean isImmediate) {

    this.taskId = taskId;
    this.title = title;
    this.description = description;
    this.dueDate = dueDate;
    this.status = status;
    this.isImmediate = isImmediate;
}

    // Getters
    public int getTaskId() {
        return taskId;
    }

    public int getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getDueDate() {
        return dueDate;
    }

    public String getStatus() {
        return status;
    }

    public boolean isImmediate() {
        return isImmediate;
    }

    public Integer getDurationEstimate() {
        return durationEstimate;
    }

    public Integer getParentTaskId() {
        return parentTaskId;
    }
    
    public String getPriority() {
        return priority;
    }

    // Setters
    public void setStatus(String status) {
        this.status = status;
    }
    
    public void setTitle(String title) {
        this.title = title;
    }
    
    public void setPriority(String priority) {
        this.priority = priority;
    }
}
