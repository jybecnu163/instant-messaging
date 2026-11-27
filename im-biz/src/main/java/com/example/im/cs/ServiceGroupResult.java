package com.example.im.cs;

/**
 * 客服群 find-or-create 结果。
 */
public class ServiceGroupResult {

    private final long groupId;
    private final String conversationId;
    private final String groupName;
    private final String serviceStatus;
    private final String botMode;
    private final long customerUserId;

    public ServiceGroupResult(long groupId, String conversationId, String groupName,
                              String serviceStatus, String botMode, long customerUserId) {
        this.groupId = groupId;
        this.conversationId = conversationId;
        this.groupName = groupName;
        this.serviceStatus = serviceStatus;
        this.botMode = botMode;
        this.customerUserId = customerUserId;
    }

    public long getGroupId() {
        return groupId;
    }

    public String getConversationId() {
        return conversationId;
    }

    public String getGroupName() {
        return groupName;
    }

    public String getServiceStatus() {
        return serviceStatus;
    }

    public String getBotMode() {
        return botMode;
    }

    public long getCustomerUserId() {
        return customerUserId;
    }
}
