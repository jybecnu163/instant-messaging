package com.example.im.admin;

import com.example.im.common.ApiResult;
import com.example.im.group.Group;
import com.example.im.group.GroupService;
import com.example.im.user.User;
import com.example.im.user.UserService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UserService userService;
    private final GroupService groupService;

    @Value("${im.group.write-diffusion-threshold:200}")
    private int threshold;

    public AdminController(UserService userService, GroupService groupService) {
        this.userService = userService;
        this.groupService = groupService;
    }

    @GetMapping("/users")
    public ApiResult<List<User>> users() {
        return ApiResult.ok(userService.list());
    }

    @GetMapping("/groups")
    public ApiResult<List<Group>> groups() {
        return ApiResult.ok(groupService.allGroups());
    }

    @GetMapping("/config")
    public ApiResult<Map<String, Object>> config() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("writeDiffusionThreshold", threshold);
        data.put("fileBaseDir", "./data/files");
        data.put("websocketPath", "/ws");
        return ApiResult.ok(data);
    }
}
