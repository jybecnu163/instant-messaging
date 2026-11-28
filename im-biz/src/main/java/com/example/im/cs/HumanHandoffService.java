package com.example.im.cs;

import com.example.im.group.GroupService;
import com.example.im.user.UserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 转人工服务：关键词意图识别 + 在线客服最少负载分配。
 */
@Service
public class HumanHandoffService {

    public static final String NO_AGENT_MESSAGE =
            "抱歉，当前暂无在线人工客服，我会继续为您服务，请稍后再试或留下您的问题。";
    public static final String HANDED_OFF_MESSAGE_PREFIX = "已为您转接人工客服 ";

    private final CsProperties properties;
    private final AgentPresenceService presenceService;
    private final GroupService groupService;
    private final UserService userService;
    private final JdbcTemplate jdbcTemplate;

    public HumanHandoffService(CsProperties properties,
                               AgentPresenceService presenceService,
                               GroupService groupService,
                               UserService userService,
                               JdbcTemplate jdbcTemplate) {
        this.properties = properties;
        this.presenceService = presenceService;
        this.groupService = groupService;
        this.userService = userService;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 关键词包含匹配（大小写不敏感）。
     */
    public boolean matchesHandoffIntent(String content) {
        if (content == null || content.isBlank()) {
            return false;
        }
        String text = content.toLowerCase(Locale.ROOT);
        String keywords = properties.getHandoffKeywords();
        if (keywords == null || keywords.isBlank()) {
            return false;
        }
        for (String keyword : keywords.split(",")) {
            String k = keyword.trim().toLowerCase(Locale.ROOT);
            if (!k.isEmpty() && text.contains(k)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 执行转人工：从部门在线客服中选择活跃客服群数最少者并加入群。
     */
    public HandoffResult handoff(long groupId, String department, long customerUserId) {
        List<Long> online = presenceService.onlineAgentIds(department);
        if (online.isEmpty()) {
            return HandoffResult.noAgent();
        }
        Long selected = online.stream()
                .filter(userId -> userId != customerUserId)
                .min(Comparator.comparingInt(this::activeServiceGroupCount))
                .orElse(null);
        if (selected == null) {
            return HandoffResult.noAgent();
        }
        groupService.ensureServiceMember(groupId, selected, 0);
        return HandoffResult.joined(selected, userService.nickname(selected));
    }

    /**
     * 统计客服当前服务的活跃客服群数（排除客户本人与机器人）。
     */
    private int activeServiceGroupCount(long userId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_group g " +
                        "JOIN im_group_member m ON m.group_id = g.id " +
                        "WHERE m.user_id = ? AND m.status = 1 " +
                        "AND g.group_type = 'SERVICE' AND g.service_status = 'ACTIVE' " +
                        "AND (g.customer_user_id IS NULL OR g.customer_user_id <> ?) " +
                        "AND (g.bot_user_id IS NULL OR g.bot_user_id <> ?)",
                Integer.class, userId, userId, userId);
        return count == null ? 0 : count;
    }
}
