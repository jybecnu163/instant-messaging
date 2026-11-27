package com.example.im.auth;

import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthService {

    private final JdbcTemplate jdbcTemplate;
    private final Map<String, Long> tokens = new ConcurrentHashMap<>();

    public AuthService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public String login(String username) {
        Long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM im_user WHERE username = ?", Long.class, username);
        if (userId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户不存在");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        tokens.put(token, userId);
        return token;
    }

    public Long resolve(String token) {
        return token == null ? null : tokens.get(token);
    }

    public void logout(String token) {
        if (token != null) {
            tokens.remove(token);
        }
    }
}
