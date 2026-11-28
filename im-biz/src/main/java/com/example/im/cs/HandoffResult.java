package com.example.im.cs;

/**
 * 转人工处理结果。
 */
public class HandoffResult {

    private final boolean agentJoined;
    private final Long agentUserId;
    private final String agentName;

    private HandoffResult(boolean agentJoined, Long agentUserId, String agentName) {
        this.agentJoined = agentJoined;
        this.agentUserId = agentUserId;
        this.agentName = agentName;
    }

    public static HandoffResult joined(long agentUserId, String agentName) {
        return new HandoffResult(true, agentUserId, agentName);
    }

    public static HandoffResult noAgent() {
        return new HandoffResult(false, null, null);
    }

    public boolean isAgentJoined() {
        return agentJoined;
    }

    public Long getAgentUserId() {
        return agentUserId;
    }

    public String getAgentName() {
        return agentName;
    }
}
