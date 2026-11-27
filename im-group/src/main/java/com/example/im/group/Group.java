package com.example.im.group;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

public class Group {

    private long id;
    private String name;
    private String description;
    private long ownerId;
    private int memberCount;
    private int fanoutMode;
    private int fanoutThreshold;

    public Group() {
    }

    public Group(long id, String name, String description, long ownerId,
                 int memberCount, int fanoutMode, int fanoutThreshold) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.ownerId = ownerId;
        this.memberCount = memberCount;
        this.fanoutMode = fanoutMode;
        this.fanoutThreshold = fanoutThreshold;
    }

    @JsonSerialize(using = ToStringSerializer.class)
    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @JsonSerialize(using = ToStringSerializer.class)
    public long getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(long ownerId) {
        this.ownerId = ownerId;
    }

    public int getMemberCount() {
        return memberCount;
    }

    public void setMemberCount(int memberCount) {
        this.memberCount = memberCount;
    }

    public int getFanoutMode() {
        return fanoutMode;
    }

    public void setFanoutMode(int fanoutMode) {
        this.fanoutMode = fanoutMode;
    }

    public int getFanoutThreshold() {
        return fanoutThreshold;
    }

    public void setFanoutThreshold(int fanoutThreshold) {
        this.fanoutThreshold = fanoutThreshold;
    }
}
