package com.example.im.group;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 群组 REST 接口：建群、成员管理、群列表与解散操作。
 */
@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @PostMapping
    public ApiResult<Map<String, Object>> create(@RequestBody CreateGroupRequest request) {
        AuthContext.assertNotCustomer();
        long groupId = groupService.createGroup(
                request.getOwnerId(), request.getName(), request.getDescription(), request.getThreshold());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("groupId", String.valueOf(groupId));
        data.put("conversationId", "G_" + groupId);
        return ApiResult.ok(data);
    }

    @PostMapping("/{groupId}/members")
    public ApiResult<Void> join(@PathVariable("groupId") long groupId, @RequestParam("userId") long userId) {
        AuthContext.assertNotCustomer();
        groupService.joinGroup(groupId, userId);
        groupService.notifyGroupMembers(groupId);
        return ApiResult.ok();
    }

    @GetMapping("/{groupId}/members")
    public ApiResult<List<GroupMember>> members(@PathVariable("groupId") long groupId) {
        return ApiResult.ok(groupService.members(groupId));
    }

    /**
     * 移除群成员。operatorId 由前端传入当前登录用户，服务端再次校验是否为群主。
     */
    @DeleteMapping("/{groupId}/members/{userId}")
    public ApiResult<Void> removeMember(@PathVariable("groupId") long groupId,
                                        @PathVariable("userId") long userId,
                                        @RequestParam("operatorId") long operatorId) {
        AuthContext.assertNotCustomer();
        groupService.removeMember(groupId, userId, operatorId);
        groupService.notifyGroupMembers(groupId);
        groupService.notifyUsers(List.of(userId));
        return ApiResult.ok();
    }

    /**
     * 解散群组。先收集原成员用于推送群变更通知，再执行删除。
     */
    @DeleteMapping("/{groupId}")
    public ApiResult<Void> dissolve(@PathVariable("groupId") long groupId,
                                    @RequestParam("operatorId") long operatorId) {
        AuthContext.assertNotCustomer();
        List<Long> userIds = new ArrayList<>();
        for (GroupMember member : groupService.members(groupId)) {
            userIds.add(member.getUserId());
        }
        groupService.dissolveGroup(groupId, operatorId);
        groupService.notifyUsers(userIds);
        return ApiResult.ok();
    }

    @GetMapping("/mine")
    public ApiResult<List<Group>> mine(@RequestParam("userId") long userId) {
        return ApiResult.ok(groupService.groupsOfUser(userId));
    }

    public static class CreateGroupRequest {
        private long ownerId;
        private String name;
        private String description;
        private Integer threshold;

        public long getOwnerId() {
            return ownerId;
        }

        public void setOwnerId(long ownerId) {
            this.ownerId = ownerId;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public Integer getThreshold() {
            return threshold;
        }

        public void setThreshold(Integer threshold) {
            this.threshold = threshold;
        }
    }
}
