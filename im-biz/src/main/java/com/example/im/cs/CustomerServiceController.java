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
        /**
         * 1. ticket 校验（TicketService.verify）
         * 格式、HMAC 签名（常量时间比较）
         * exp 未过期
         * role 必须为 CUSTOMER
         * 必填 claims 非空
         * nonce 内存去重防重放
         */
        TicketClaims claims = ticketService.verify(ticket);
        /**
         * 2. 签发客户 token
         * AuthService.issueToken(...) 生成 role=CUSTOMER 的 IM token，存入内存映射 token -> AuthSession
         */
        String token = authService.issueToken(
                claims.getImUserId(), claims.getUsername(), AuthSession.ROLE_CUSTOMER,
                claims.getTenantId(), claims.getExternalUserId());

        // 机器人先行：进入时不再分配人工客服。转人工由 HumanHandoffService 按意图触发。
        String department = agentSelector.departmentFor(claims.getBizType());
        Long agentUserId = null;
        Long botUserId = agentSelector.botFor(claims.getBizType());
        ServiceGroupResult group = serviceGroupService.open(claims, agentUserId, botUserId);

        log.info("客服会话进入：tenant={}, externalUser={}, bizType={}, bizKey={}, groupId={}, bot=true",
                claims.getTenantId(), claims.getExternalUserId(), claims.getBizType(),
                claims.getBizKey(), group.getGroupId());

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
        data.put("department", department);

        // 群主是管理员身份，不是接待客服；前端据此单独展示，避免把群主误认为客服。
        long ownerId = properties.getServiceOwnerId();
        data.put("ownerId", String.valueOf(ownerId));
        data.put("ownerName", userService.nickname(ownerId));
        data.put("ownerRole", "OWNER");

        data.put("agentMode", "BOT");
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

        String notice = "已为您接入" + botName + "（由 llama3.1:8b 驱动），您可以直接描述问题；"
                + "如需人工服务，请说“转人工”。群内管理员仅负责群组管理，不参与咨询接待。";
        data.put("notice", notice);
        return ApiResult.ok(data);
    }
}
