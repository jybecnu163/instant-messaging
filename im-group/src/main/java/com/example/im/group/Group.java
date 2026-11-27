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
    private String groupType = "NORMAL";
    private String tenantId;
    private Long customerUserId;
    private String bizType;
    private String bizKey;
    private String serviceStatus = "ACTIVE";
    private Long botUserId;
    private java.sql.Timestamp closedAt;

    public Group() {
    }

    public Group(long id, String name, String description, long ownerId,
                 int memberCount, int fanoutMode, int fanoutThreshold) {
        this(id, name, description, ownerId, memberCount, fanoutMode, fanoutThreshold,
                "NORMAL", null, null, null, null, "ACTIVE", null, null);
    }

    public Group(long id, String name, String description, long ownerId,
                 int memberCount, int fanoutMode, int fanoutThreshold,
                 String groupType, String tenantId, Long customerUserId,
                 String bizType, String bizKey, String serviceStatus,
                 Long botUserId, java.sql.Timestamp closedAt) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.ownerId = ownerId;
        this.memberCount = memberCount;
        this.fanoutMode = fanoutMode;
        this.fanoutThreshold = fanoutThreshold;
        this.groupType = groupType;
        this.tenantId = tenantId;
        this.customerUserId = customerUserId;
        this.bizType = bizType;
        this.bizKey = bizKey;
        this.serviceStatus = serviceStatus;
        this.botUserId = botUserId;
        this.closedAt = closedAt;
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

    public String getGroupType() {
        return groupType;
    }

    public void setGroupType(String groupType) {
        this.groupType = groupType;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    @JsonSerialize(using = ToStringSerializer.class)
    public Long getCustomerUserId() {
        return customerUserId;
    }

    public void setCustomerUserId(Long customerUserId) {
        this.customerUserId = customerUserId;
    }

    public String getBizType() {
        return bizType;
    }

    public void setBizType(String bizType) {
        this.bizType = bizType;
    }

    public String getBizKey() {
        return bizKey;
    }

    public void setBizKey(String bizKey) {
        this.bizKey = bizKey;
    }

    public String getServiceStatus() {
        return serviceStatus;
    }

    public void setServiceStatus(String serviceStatus) {
        this.serviceStatus = serviceStatus;
    }

    @JsonSerialize(using = ToStringSerializer.class)
    public Long getBotUserId() {
        return botUserId;
    }

    public void setBotUserId(Long botUserId) {
        this.botUserId = botUserId;
    }

    public java.sql.Timestamp getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(java.sql.Timestamp closedAt) {
        this.closedAt = closedAt;
    }
}
