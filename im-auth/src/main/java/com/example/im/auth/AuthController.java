package com.example.im.auth;

import com.example.im.common.ApiResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/login")
    public ApiResult<Map<String, Object>> login(@RequestParam("username") String username) {
        String token = authService.login(username);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("username", username);
        return ApiResult.ok(data);
    }

    @PostMapping("/logout")
    public ApiResult<Void> logout(@RequestParam("token") String token) {
        authService.logout(token);
        return ApiResult.ok();
    }
}
