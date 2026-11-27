package com.example.im.auth;

/**
 * 认证会话：token 对应的用户身份与客服接入上下文。
 */
public class AuthSession {

    public static final String ROLE_AGENT = "AGENT";
    public static final String ROLE_CUSTOMER = "CUSTOMER";

    private final long userId;
    private final String username;
    private final String role;
    private final String tenantId;
    private final String externalUserId;

    public AuthSession(long userId, String username, String role,
                       String tenantId, String externalUserId) {
        this.userId = userId;
        this.username = username;
        this.role = role;
        this.tenantId = tenantId;
        this.externalUserId = externalUserId;
    }

    public long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getRole() {
        return role;
    }

    public String getTenantId() {
        return tenantId;
    }

    public String getExternalUserId() {
        return externalUserId;
    }

    public boolean isCustomer() {
        return ROLE_CUSTOMER.equalsIgnoreCase(role);
    }
}
