package com.example.im.auth;

import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 认证服务：当前使用内存 Map 保存 token 到 {@link AuthSession} 的映射。
 */
@Service
public class AuthService {

    private final JdbcTemplate jdbcTemplate;
    private final Map<String, AuthSession> tokens = new ConcurrentHashMap<>();

    public AuthService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 校验用户名并签发 token；token 保存在内存 map 中。
     */
    public String login(String username) {
        Long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM im_user WHERE username = ?", Long.class, username);
        if (userId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户不存在");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        tokens.put(token, new AuthSession(userId, username, AuthSession.ROLE_AGENT, null, null));
        return token;
    }

    /**
     * 为客服接入场景签发带角色与外部身份的 token。
     */
    public String issueToken(long userId, String username, String role,
                             String tenantId, String externalUserId) {
        String token = UUID.randomUUID().toString().replace("-", "");
        tokens.put(token, new AuthSession(userId, username, role, tenantId, externalUserId));
        return token;
    }

    /**
     * 解析 token 对应的完整认证会话。
     */
    public AuthSession resolveSession(String token) {
        return token == null ? null : tokens.get(token);
    }

    /**
     * 兼容原有网关调用：只返回 userId。
     */
    public Long resolve(String token) {
        AuthSession session = resolveSession(token);
        return session == null ? null : session.getUserId();
    }

    /**
     * 移除 token，使其无法再通过 WebSocket 登录解析。
     */
    public void logout(String token) {
        if (token != null) {
            tokens.remove(token);
        }
    }
}
