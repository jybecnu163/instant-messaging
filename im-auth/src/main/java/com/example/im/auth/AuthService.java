package com.example.im.auth;

import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 认证服务：token 持久化到 im_auth_token，重启后仍有效并支持过期。
 */
@Service
public class AuthService {

    private final JdbcTemplate jdbcTemplate;
    private final AuthProperties properties;

    public AuthService(JdbcTemplate jdbcTemplate, AuthProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
    }

    public String login(String username) {
        Long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM im_user WHERE username = ?", Long.class, username);
        if (userId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户不存在");
        }
        Integer status = jdbcTemplate.queryForObject(
                "SELECT status FROM im_user WHERE id = ?", Integer.class, userId);
        if (status != null && status == 0) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户已被禁用");
        }
        String role = properties.isAdmin(username) ? AuthSession.ROLE_ADMIN : AuthSession.ROLE_AGENT;
        return createToken(userId, username, role, null, null);
    }

    public String issueToken(long userId, String username, String role,
                             String tenantId, String externalUserId) {
        return createToken(userId, username, role, tenantId, externalUserId);
    }

    private String createToken(long userId, String username, String role,
                               String tenantId, String externalUserId) {
        String token = UUID.randomUUID().toString().replace("-", "");
        long now = System.currentTimeMillis();
        long expiresAt = now + properties.getTokenTtlSeconds() * 1000L;
        jdbcTemplate.update(
                "INSERT INTO im_auth_token " +
                        "(token, user_id, username, role, tenant_id, external_user_id, issued_at, expires_at, created_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                token, userId, username, role, tenantId, externalUserId,
                now, expiresAt, Timestamp.from(Instant.now()));
        return token;
    }

    public AuthSession resolveSession(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        List<AuthSession> sessions = jdbcTemplate.query(
                "SELECT user_id, username, role, tenant_id, external_user_id, issued_at, expires_at " +
                        "FROM im_auth_token WHERE token = ?",
                (rs, rowNum) -> new AuthSession(
                        rs.getLong("user_id"), rs.getString("username"), rs.getString("role"),
                        rs.getString("tenant_id"), rs.getString("external_user_id"),
                        rs.getLong("issued_at"), rs.getLong("expires_at")),
                token);
        if (sessions.isEmpty()) {
            return null;
        }
        AuthSession session = sessions.get(0);
        if (session.isExpired()) {
            logout(token);
            return null;
        }
        return session;
    }

    public Long resolve(String token) {
        AuthSession session = resolveSession(token);
        return session == null ? null : session.getUserId();
    }

    public void logout(String token) {
        if (token != null) {
            jdbcTemplate.update("DELETE FROM im_auth_token WHERE token = ?", token);
        }
    }
}
