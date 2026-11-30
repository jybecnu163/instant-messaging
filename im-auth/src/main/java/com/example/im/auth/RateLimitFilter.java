package com.example.im.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 简单令牌桶限流：按 IP + 接口路径限制登录/发消息/上传频率。
 */
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final List<String> LIMITED_PATHS = List.of(
            "/api/auth/login", "/api/messages/send", "/api/files/upload");

    @Value("${im.rate-limit.capacity:30}")
    private int capacity;

    @Value("${im.rate-limit.window-seconds:60}")
    private long windowSeconds;

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (LIMITED_PATHS.contains(path) && !allow(request.getRemoteAddr() + "|" + path)) {
            response.setStatus(429);
            response.setContentType("application/json;charset=UTF-8");
            response.getOutputStream().write(
                    "{\"code\":429,\"message\":\"请求过于频繁，请稍后再试\",\"data\":null}"
                            .getBytes(StandardCharsets.UTF_8));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean allow(String key) {
        long now = System.currentTimeMillis();
        Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(now, capacity));
        synchronized (bucket) {
            long elapsed = now - bucket.windowStart;
            if (elapsed >= windowSeconds * 1000L) {
                bucket.windowStart = now;
                bucket.remaining = capacity;
            }
            if (bucket.remaining <= 0) {
                return false;
            }
            bucket.remaining--;
            return true;
        }
    }

    private static class Bucket {
        private long windowStart;
        private int remaining;

        private Bucket(long windowStart, int remaining) {
            this.windowStart = windowStart;
            this.remaining = remaining;
        }
    }
}
