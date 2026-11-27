package com.example.im.cs;

/**
 * 客服分配结果。
 */
public class AgentSelection {

    private final Long userId;
    private final boolean bot;
    private final String department;

    public AgentSelection(Long userId, boolean bot, String department) {
        this.userId = userId;
        this.bot = bot;
        this.department = department;
    }

    public Long getUserId() {
        return userId;
    }

    public boolean isBot() {
        return bot;
    }

    public String getDepartment() {
        return department;
    }
}
