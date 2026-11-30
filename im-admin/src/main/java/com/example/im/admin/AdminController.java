package com.example.im.admin;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import com.example.im.group.Group;
import com.example.im.group.GroupService;
import com.example.im.user.User;
import com.example.im.user.UserService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.im.protocol.SessionKicker;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UserService userService;
    private final GroupService groupService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectProvider<SessionKicker> sessionKicker;

    @Value("${im.group.write-diffusion-threshold:200}")
    private int threshold;

    public AdminController(UserService userService, GroupService groupService,
                           JdbcTemplate jdbcTemplate,
                           ObjectProvider<SessionKicker> sessionKicker) {
        this.userService = userService;
        this.groupService = groupService;
        this.jdbcTemplate = jdbcTemplate;
        this.sessionKicker = sessionKicker;
    }

    @GetMapping("/users")
    public ApiResult<List<User>> users() {
        AuthContext.assertAdmin();
        return ApiResult.ok(userService.list());
    }

    @GetMapping("/groups")
    public ApiResult<List<Group>> groups() {
        AuthContext.assertAdmin();
        return ApiResult.ok(groupService.allGroups());
    }

    @GetMapping("/config")
    public ApiResult<Map<String, Object>> config() {
        AuthContext.assertAdmin();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("writeDiffusionThreshold", threshold);
        data.put("fileBaseDir", "./data/files");
        data.put("websocketPath", "/ws");
        return ApiResult.ok(data);
    }

    @PostMapping("/users/{id}/status")
    public ApiResult<Void> setUserStatus(@PathVariable long id, @RequestParam int status) {
        AuthContext.assertAdmin();
        userService.setStatus(id, status);
        if (status == 0) {
            SessionKicker kicker = sessionKicker.getIfAvailable();
            if (kicker != null) {
                kicker.kick(id);
            }
        }
        return ApiResult.ok();
    }

    @PostMapping("/users/{id}/kick")
    public ApiResult<Map<String, Object>> kick(@PathVariable long id) {
        AuthContext.assertAdmin();
        SessionKicker kicker = sessionKicker.getIfAvailable();
        return ApiResult.ok(Map.of("kicked", kicker == null ? 0 : kicker.kick(id)));
    }

    @PostMapping("/groups/{id}/dissolve")
    public ApiResult<Void> dissolve(@PathVariable long id) {
        AuthContext.assertAdmin();
        groupService.dissolveGroup(id, 0L);
        return ApiResult.ok();
    }

    @GetMapping("/messages")
    public ApiResult<List<Map<String, Object>>> messages(@RequestParam(defaultValue = "100") int limit) {
        AuthContext.assertAdmin();
        int size = Math.max(1, Math.min(limit, 500));
        return ApiResult.ok(jdbcTemplate.queryForList(
                "SELECT id, conversation_id, sender_id, msg_type, content, created_at " +
                        "FROM im_message ORDER BY id DESC LIMIT ?", size));
    }
}
