package com.example.im.auth;

import com.example.im.common.AuthContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * REST 认证上下文过滤器：从请求头或参数解析 token，写入 ThreadLocal 并在结束后清理。
 *
 * <p>未带 token 或 token 无效时不拦截，由各业务接口自行决定是否拒绝。</p>
 */
@Component
public class AuthContextFilter extends OncePerRequestFilter {

    private final AuthService authService;

    public AuthContextFilter(AuthService authService) {
        this.authService = authService;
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
            filterChain.doFilter(request, response);
        } finally {
            AuthContext.clear();
        }
    }
}
