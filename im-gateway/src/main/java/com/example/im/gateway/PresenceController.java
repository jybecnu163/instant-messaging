package com.example.im.gateway;

import com.example.im.common.ApiResult;
import com.example.im.gateway.session.SessionManager;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 在线状态查询：返回各用户的在线设备数。
 */
@RestController
@RequestMapping("/api/presence")
public class PresenceController {

    private final SessionManager sessionManager;

    public PresenceController(SessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    @GetMapping("/online")
    public ApiResult<Map<Long, Integer>> online(@RequestParam("userIds") String userIds) {
        Map<Long, Integer> result = new LinkedHashMap<>();
        Arrays.stream(userIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(s -> {
                    try {
                        long userId = Long.parseLong(s);
                        result.put(userId, sessionManager.onlineDevices(userId));
                    } catch (NumberFormatException ignored) {
                        // 忽略非法用户 ID
                    }
                });
        return ApiResult.ok(result);
    }
}
