package com.example.im.auth;

/**
 * 认证会话：token 对应的用户身份与客服接入上下文。
 */
public class AuthSession {

    public static final String ROLE_AGENT = "AGENT";
    public static final String ROLE_CUSTOMER = "CUSTOMER";
    public static final String ROLE_ADMIN = "ADMIN";

    private final long userId;
    private final String username;
    private final String role;
    private final String tenantId;
    private final String externalUserId;
    private final long issuedAt;
    private final long expiresAt;

    public AuthSession(long userId, String username, String role,
                       String tenantId, String externalUserId) {
        this(userId, username, role, tenantId, externalUserId,
                System.currentTimeMillis(), Long.MAX_VALUE);
    }

    public AuthSession(long userId, String username, String role,
                       String tenantId, String externalUserId,
                       long issuedAt, long expiresAt) {
        this.userId = userId;
        this.username = username;
        this.role = role;
        this.tenantId = tenantId;
        this.externalUserId = externalUserId;
        this.issuedAt = issuedAt;
        this.expiresAt = expiresAt;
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

    public boolean isAdmin() {
        return ROLE_ADMIN.equalsIgnoreCase(role);
    }

    public long getIssuedAt() {
        return issuedAt;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public boolean isExpired() {
        return System.currentTimeMillis() >= expiresAt;
    }
}
