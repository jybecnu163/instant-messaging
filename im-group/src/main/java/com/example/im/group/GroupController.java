package com.example.im.group;

import com.example.im.common.ApiResult;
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

@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @PostMapping
    public ApiResult<Map<String, Object>> create(@RequestBody CreateGroupRequest request) {
        long groupId = groupService.createGroup(
                request.getOwnerId(), request.getName(), request.getDescription(), request.getThreshold());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("groupId", String.valueOf(groupId));
        data.put("conversationId", "G_" + groupId);
        return ApiResult.ok(data);
    }

    @PostMapping("/{groupId}/members")
    public ApiResult<Void> join(@PathVariable("groupId") long groupId, @RequestParam("userId") long userId) {
        groupService.joinGroup(groupId, userId);
        groupService.notifyGroupMembers(groupId);
        return ApiResult.ok();
    }

    @GetMapping("/{groupId}/members")
    public ApiResult<List<GroupMember>> members(@PathVariable("groupId") long groupId) {
        return ApiResult.ok(groupService.members(groupId));
    }

    @DeleteMapping("/{groupId}/members/{userId}")
    public ApiResult<Void> removeMember(@PathVariable("groupId") long groupId,
                                        @PathVariable("userId") long userId) {
        groupService.removeMember(groupId, userId);
        groupService.notifyGroupMembers(groupId);
        groupService.notifyUsers(List.of(userId));
        return ApiResult.ok();
    }

    @DeleteMapping("/{groupId}")
    public ApiResult<Void> dissolve(@PathVariable("groupId") long groupId) {
        List<Long> userIds = new ArrayList<>();
        for (GroupMember member : groupService.members(groupId)) {
            userIds.add(member.getUserId());
        }
        groupService.dissolveGroup(groupId);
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
