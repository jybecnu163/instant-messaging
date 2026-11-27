package com.example.im.auth;

import com.example.im.common.ApiResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 认证接口：提供用户名登录和 token 登出。
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * 用户名登录，返回 token 与用户名。
     */
    @GetMapping("/login")
    public ApiResult<Map<String, Object>> login(@RequestParam("username") String username) {
        String token = authService.login(username);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("username", username);
        return ApiResult.ok(data);
    }

    /**
     * 登出并使服务端 token 失效。
     */
    @PostMapping("/logout")
    public ApiResult<Void> logout(@RequestParam("token") String token) {
        authService.logout(token);
        return ApiResult.ok();
    }
}
