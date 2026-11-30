package com.example.im.auth;

import com.example.im.common.AuthContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * REST 认证上下文过滤器：从请求头或参数解析 token，写入 ThreadLocal 并在结束后清理。
 * 默认对 /api/** 全局拦截（白名单除外）；测试环境可通过 im.auth.require-token=false 关闭。
 */
@Component
public class AuthContextFilter extends OncePerRequestFilter {

    private static final String[] PUBLIC_API = {
            "/api/auth/login", "/api/cs/embed/bootstrap", "/actuator/", "/error"
    };

    private final AuthService authService;
    private final AuthProperties properties;

    public AuthContextFilter(AuthService authService, AuthProperties properties) {
        this.authService = authService;
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = request.getHeader("X-IM-Token");
        if (token == null || token.isBlank()) {
            token = request.getParameter("token");
        }
        AuthSession session = authService.resolveSession(token);
        if (session != null) {
            AuthContext.set(session.getUserId(), session.getRole(),
                    session.getTenantId(), session.getExternalUserId());
        }
        try {
            if (properties.isRequireToken() && requiresAuth(request) && session == null) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getOutputStream().write(
                        "{\"code\":401,\"message\":\"未登录或 token 无效\",\"data\":null}"
                                .getBytes(StandardCharsets.UTF_8));
                return;
            }
            filterChain.doFilter(request, response);
        } finally {
            AuthContext.clear();
        }
    }

    private boolean requiresAuth(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/") && !path.startsWith("/files/")) {
            return false;
        }
        if (path.startsWith("/files/")) {
            return true;
        }
        for (String prefix : PUBLIC_API) {
            if (path.equals(prefix) || path.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }
}
