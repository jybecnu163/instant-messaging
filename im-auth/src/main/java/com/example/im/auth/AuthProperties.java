package com.example.im.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 认证配置：token 有效期、管理员用户名、是否强制鉴权。
 */
@Component
@ConfigurationProperties(prefix = "im.auth")
public class AuthProperties {

    private long tokenTtlSeconds = 86400L;
    private boolean requireToken = true;
    private List<String> adminUsers = new ArrayList<>();

    public long getTokenTtlSeconds() {
        return tokenTtlSeconds;
    }

    public void setTokenTtlSeconds(long tokenTtlSeconds) {
        this.tokenTtlSeconds = tokenTtlSeconds;
    }

    public boolean isRequireToken() {
        return requireToken;
    }

    public void setRequireToken(boolean requireToken) {
        this.requireToken = requireToken;
    }

    public List<String> adminUsers() {
        return adminUsers;
    }

    public void setAdminUsers(List<String> adminUsers) {
        this.adminUsers = adminUsers;
    }

    public boolean isAdmin(String username) {
        return username != null && adminUsers.stream().anyMatch(name -> name.equalsIgnoreCase(username));
    }
}
