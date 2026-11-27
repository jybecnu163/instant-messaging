package com.example.im.common;

/**
 * 当前 REST 请求的认证上下文，由认证过滤器写入，供控制器与领域服务做权限兜底。
 */
public final class AuthContext {

    private static final ThreadLocal<Session> CURRENT = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(Long userId, String role, String tenantId, String externalUserId) {
        CURRENT.set(new Session(userId, role, tenantId, externalUserId));
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static Session current() {
        return CURRENT.get();
    }

    public static boolean isCustomer() {
        Session session = current();
        return session != null && "CUSTOMER".equalsIgnoreCase(session.role);
    }

    public static Long currentUserId() {
        Session session = current();
        return session == null ? null : session.userId;
    }

    /**
     * 客户角色禁止执行群管理操作；内部客服与无上下文请求保持原有行为。
     */
    public static void assertNotCustomer() {
        if (isCustomer()) {
            throw new BizException(ErrorCode.FORBIDDEN, "客户无权执行群管理操作");
        }
    }

    /**
     * 客户只能使用自己 token 中的 userId 访问会话与消息。
     */
    public static void assertSameUser(long userId) {
        Session session = current();
        if (session != null && "CUSTOMER".equalsIgnoreCase(session.role)
                && (session.userId == null || session.userId.longValue() != userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问其他客户的会话");
        }
    }

    public static final class Session {
        private final Long userId;
        private final String role;
        private final String tenantId;
        private final String externalUserId;

        public Session(Long userId, String role, String tenantId, String externalUserId) {
            this.userId = userId;
            this.role = role;
            this.tenantId = tenantId;
            this.externalUserId = externalUserId;
        }

        public Long getUserId() {
            return userId;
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
    }
}
