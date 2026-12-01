package com.studysync.model;

import java.sql.Timestamp;

public class BrainDump {

    private int dumpId;
    private String title;
    private String content;
    private String category;
    private String tags;
    private boolean favorite;
    private Timestamp createdAt;
    private Timestamp updatedAt;

    public BrainDump() {
    }

    public BrainDump(int dumpId, String title, String content,
            Timestamp createdAt, Timestamp updatedAt) {
        this.dumpId = dumpId;
        this.title = title;
        this.content = content;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public int getDumpId() {
        return dumpId;
    }

    public void setDumpId(int dumpId) {
        this.dumpId = dumpId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    public Timestamp getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Timestamp updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public boolean isFavorite() {
        return favorite;
    }

    public void setFavorite(boolean favorite) {
        this.favorite = favorite;
    }
}
