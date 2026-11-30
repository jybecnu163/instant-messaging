package com.example.im.cs;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import com.example.im.group.Group;
import com.example.im.group.GroupService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 客服工作台：服务群列表、关闭与分配。
 */
@RestController
@RequestMapping("/api/cs/workbench")
public class CsWorkbenchController {

    private final GroupService groupService;

    public CsWorkbenchController(GroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping("/groups")
    public ApiResult<List<Group>> groups(@RequestParam(required = false) String bizType,
                                         @RequestParam(required = false) String status) {
        AuthContext.assertNotCustomer();
        return ApiResult.ok(groupService.allGroups().stream()
                .filter(group -> "SERVICE".equalsIgnoreCase(group.getGroupType()))
                .filter(group -> bizType == null || bizType.isBlank()
                        || bizType.equalsIgnoreCase(group.getBizType()))
                .filter(group -> status == null || status.isBlank()
                        || status.equalsIgnoreCase(group.getServiceStatus()))
                .toList());
    }

    @PostMapping("/groups/{groupId}/close")
    public ApiResult<Void> close(@PathVariable long groupId,
                                 @RequestParam(defaultValue = "0") long operatorId) {
        AuthContext.assertNotCustomer();
        groupService.closeServiceGroup(groupId, operatorId);
        return ApiResult.ok();
    }

    @PostMapping("/groups/{groupId}/assign")
    public ApiResult<Void> assign(@PathVariable long groupId,
                                  @RequestParam long agentId,
                                  @RequestParam(defaultValue = "0") long operatorId) {
        AuthContext.assertNotCustomer();
        groupService.assignServiceAgent(groupId, agentId, operatorId);
        return ApiResult.ok();
    }

    @GetMapping("/departments")
    public ApiResult<Map<String, Object>> departments() {
        AuthContext.assertNotCustomer();
        return ApiResult.ok(Map.of(
                "preSale", "售前组",
                "afterSale", "售后组"));
    }
}
