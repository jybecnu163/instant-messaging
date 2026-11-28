package com.example.im.cs;

import com.example.im.gateway.session.SessionManager;
import com.example.im.user.User;
import com.example.im.user.UserService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 客服在线状态服务：基于用户部门与本地 WebSocket 会话判断在线客服。
 */
@Service
public class AgentPresenceService {

    private final UserService userService;
    private final SessionManager sessionManager;

    public AgentPresenceService(UserService userService, SessionManager sessionManager) {
        this.userService = userService;
        this.sessionManager = sessionManager;
    }

    /**
     * 查询指定部门的在线客服用户 ID。
     */
    public List<Long> onlineAgentIds(String department) {
        if (department == null || department.isBlank()) {
            return List.of();
        }
        //在线判断是「部门匹配 + WebSocket 有活跃设备」：
        return userService.list().stream()
                .filter(user -> department.equals(user.getDepartment()))
                .filter(user -> sessionManager.onlineDevices(user.getId()) > 0)
                .map(User::getId)
                .toList();
    }

    /**
     * 判断指定部门是否有在线客服。
     */
    public boolean hasOnlineAgent(String department) {
        return !onlineAgentIds(department).isEmpty();
    }

    /**
     * 判断指定用户是否有在线设备。
     */
    public boolean isOnline(long userId) {
        return sessionManager.onlineDevices(userId) > 0;
    }
}
