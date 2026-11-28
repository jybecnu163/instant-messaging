package com.example.im.cs;

import com.example.im.auth.AuthService;
import com.example.im.auth.AuthSession;
import com.example.im.common.ApiResult;
import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import com.example.im.user.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 外部业务系统客服弹窗入口。
 */
@RestController
@RequestMapping("/api/cs")
public class CustomerServiceController {

    private static final Logger log = LoggerFactory.getLogger(CustomerServiceController.class);

    private final CsProperties properties;
    private final TicketService ticketService;
    private final AuthService authService;
    private final AgentSelector agentSelector;
    private final ServiceGroupService serviceGroupService;
    private final UserService userService;

    public CustomerServiceController(CsProperties properties,
                                     TicketService ticketService,
                                     AuthService authService,
                                     AgentSelector agentSelector,
                                     ServiceGroupService serviceGroupService,
                                     UserService userService) {
        this.properties = properties;
        this.ticketService = ticketService;
        this.authService = authService;
        this.agentSelector = agentSelector;
        this.serviceGroupService = serviceGroupService;
        this.userService = userService;
    }

    /**
     * 外部 iframe 一次请求完成 ticket 校验、登录、建群/复用群和会话返回。
     */
    @GetMapping("/embed/bootstrap")
    public ApiResult<Map<String, Object>> bootstrap(@RequestParam("ticket") String ticket) {
        if (!properties.isEnabled()) {
            throw new BizException(ErrorCode.FORBIDDEN, "客服接入未启用");
        }
        TicketClaims claims = ticketService.verify(ticket);
        String token = authService.issueToken(
                claims.getImUserId(), claims.getUsername(), AuthSession.ROLE_CUSTOMER,
                claims.getTenantId(), claims.getExternalUserId());

        AgentSelection selection = agentSelector.select(claims.getBizType());
        Long agentUserId = selection.isBot() ? null : selection.getUserId();
        Long botUserId = agentSelector.botFor(claims.getBizType());
        ServiceGroupResult group = serviceGroupService.open(claims, agentUserId, botUserId);

        log.info("客服会话进入：tenant={}, externalUser={}, bizType={}, bizKey={}, groupId={}, bot={}",
                claims.getTenantId(), claims.getExternalUserId(), claims.getBizType(),
                claims.getBizKey(), group.getGroupId(), selection.isBot());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("userId", claims.getImUserId());
        data.put("username", claims.getUsername());
        data.put("role", AuthSession.ROLE_CUSTOMER);
        data.put("groupId", String.valueOf(group.getGroupId()));
        data.put("conversationId", group.getConversationId());
        data.put("groupName", group.getGroupName());
        data.put("serviceStatus", group.getServiceStatus());
        data.put("botMode", group.getBotMode());
        data.put("embedMode", true);
        data.put("assignedAgentId", agentUserId == null ? null : String.valueOf(agentUserId));
        data.put("assignedAgentName", agentUserId == null ? null : userService.nickname(agentUserId));
        data.put("department", selection.getDepartment());

        // 群主是管理员身份，不是接待客服；前端据此单独展示，避免把群主误认为客服。
        long ownerId = properties.getServiceOwnerId();
        data.put("ownerId", String.valueOf(ownerId));
        data.put("ownerName", userService.nickname(ownerId));
        data.put("ownerRole", "OWNER");

        data.put("agentMode", selection.isBot() ? "BOT" : "HUMAN");
        String botName = userService.nickname(botUserId) + "（智能助手）";
        data.put("botName", botName);
        data.put("botUserId", String.valueOf(botUserId));
        data.put("botModel", "llama3.1:8b");

        Map<String, String> roleLabels = new LinkedHashMap<>();
        roleLabels.put("OWNER", "群主/管理员");
        roleLabels.put("AGENT", "在线客服");
        roleLabels.put("BOT", "智能助手");
        roleLabels.put("CUSTOMER", "客户");
        data.put("roleLabels", roleLabels);

        String notice;
        if (selection.isBot()) {
            notice = "当前" + selection.getDepartment() + "暂无专属客服在线，已为您接入" + botName
                    + "（由 llama3.1:8b 驱动）。"
                    + "群内管理员仅负责群组管理，不参与咨询接待，请直接描述您的问题。";
        } else {
            notice = "已为您接入" + selection.getDepartment() + "在线客服，"
                    + "群内管理员仅负责群组管理，不参与咨询接待。";
        }
        data.put("notice", notice);
        return ApiResult.ok(data);
    }
}
