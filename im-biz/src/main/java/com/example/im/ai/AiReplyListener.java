package com.example.im.ai;

import com.example.im.common.BizException;
import com.example.im.cs.AgentPresenceService;
import com.example.im.cs.AgentSelector;
import com.example.im.common.ConversationIds;
import com.example.im.cs.CsProperties;
import com.example.im.cs.KnowledgeService;
import com.example.im.cs.HandoffResult;
import com.example.im.cs.HumanHandoffService;
import com.example.im.group.GroupMember;
import com.example.im.user.User;
import com.example.im.group.Group;
import com.example.im.group.GroupService;
import com.example.im.message.AiReplyEvent;
import com.example.im.message.MessageService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.example.im.user.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AI 自动回复监听器：在消息事务提交后异步判断是否需要调用 llama / qwen 回复。
 */
@Component
public class AiReplyListener {

    private static final Logger log = LoggerFactory.getLogger(AiReplyListener.class);

    private static final String FOLLOWUP_INSTRUCTION = """
            
            输出格式必须严格如下，不要输出其他内容：
            第一行：用中文简洁回答用户。
            第二行：---FOLLOWUPS---
            接下来三行：必须正好 3 个用户最可能追问的短问题，每行一个，不要编号，不要重复，不要包含“转人工”等人工客服关键词，少于或多于 3 个都不符合要求。
            示例：
            支持七天无理由退货。
            ---FOLLOWUPS---
            怎么申请退货？
            运费谁承担？
            多久能退款？
            """;

    private final AiClient aiClient;
    private final MessageService messageService;
    private final UserService userService;
    private final GroupService groupService;
    private final AgentSelector agentSelector;
    private final AgentPresenceService agentPresenceService;
    private final HumanHandoffService handoffService;
    private final CsProperties csProperties;
    private final AiPersonaProperties personaProperties;
    private final KnowledgeService knowledgeService;
    private final JdbcTemplate jdbcTemplate;
    private final boolean enabled;
    private final long llamaUserId;
    private final long qwenUserId;

    public AiReplyListener(AiClient aiClient,
                           MessageService messageService,
                           UserService userService,
                           GroupService groupService,
                           AgentSelector agentSelector,
                           AgentPresenceService agentPresenceService,
                           HumanHandoffService handoffService,
                           CsProperties csProperties,
                           AiPersonaProperties personaProperties,
                           KnowledgeService knowledgeService,
                           JdbcTemplate jdbcTemplate,
                           @Value("${im.ai.enabled:true}") boolean enabled,
                           @Value("${im.ai.llama-user-id:21}") long llamaUserId,
                           @Value("${im.ai.qwen-user-id:22}") long qwenUserId) {
        this.aiClient = aiClient;
        this.messageService = messageService;
        this.userService = userService;
        this.groupService = groupService;
        this.agentSelector = agentSelector;
        this.agentPresenceService = agentPresenceService;
        this.handoffService = handoffService;
        this.csProperties = csProperties;
        this.personaProperties = personaProperties;
        this.knowledgeService = knowledgeService;
        this.jdbcTemplate = jdbcTemplate;
        this.enabled = enabled;
        this.llamaUserId = llamaUserId;
        this.qwenUserId = qwenUserId;
    }

    /**
     * 事务提交后异步触发 AI 回复；关闭开关时直接忽略事件。
     */
    @Async("aiReplyExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEvent(AiReplyEvent event) {
        if (!enabled) {
            return;
        }
        process(event);
    }

    /**
     * 实际处理 AI 回复：识别目标模型、调用 AI 客户端并以 AI 身份发送回复消息。
     */
    public void process(AiReplyEvent event) {
        if (event == null || isAi(event.getSenderId())) {
            return;
        }
        if (handleHandoffIntent(event)) {
            return;
        }
        Set<Long> targets = resolveTargets(event);
        for (Long aiId : targets) {
            try {
                String role = roleOf(aiId);
                String systemPrompt = systemPromptOf(aiId, role);
                boolean serviceBot = isServiceBot(aiId);
                String prompt = buildPrompt(event);
                if (serviceBot) {
                    prompt += businessContext(event);
                }
                String answer = aiClient.chat(role,
                        serviceBot ? systemPrompt + FOLLOWUP_INSTRUCTION : systemPrompt,
                        prompt);
                if (answer == null || answer.isBlank()) {
                    answer = "我暂时没有生成回复。";
                }
                FollowUpParser.Result parsed = serviceBot
                        ? FollowUpParser.parse(answer, handoffService::matchesHandoffIntent)
                        : new FollowUpParser.Result(answer, List.of());
                boolean answerMissing = parsed.answer().isBlank();
                String content = answerMissing ? "我暂时没有生成回复。" : parsed.answer();
                List<String> suggestions = answerMissing ? List.of() : parsed.suggestions();
                sendReply(aiId, event, content, suggestions);
            } catch (Exception e) {
                log.warn("AI 自动回复失败，aiId={}", aiId, e);
            }
        }
    }

    /**
     * 客户在客服群中表达转人工意图时优先处理：由机器人发送转接/抱歉话术。
     */
    private boolean handleHandoffIntent(AiReplyEvent event) {
        if (event.getConversationType() != 2 || event.getGroupId() == null) {
            return false;
        }
        Group group = groupService.getGroup(event.getGroupId());
        if (group == null || !"SERVICE".equalsIgnoreCase(group.getGroupType())
                || group.getCustomerUserId() == null
                || group.getCustomerUserId().longValue() != event.getSenderId()) {
            return false;
        }
        if (!handoffService.matchesHandoffIntent(event.getContent())) {
            return false;
        }
        Long botUserId = group.getBotUserId();
        if (botUserId == null || botUserId <= 0) {
            return false;
        }
        String department;
        try {
            department = agentSelector.departmentFor(group.getBizType());
        } catch (BizException e) {
            return false;
        }
        HandoffResult result = handoffService.handoff(event.getGroupId(), department, event.getSenderId());
        String message = result.isAgentJoined()
                ? HumanHandoffService.HANDED_OFF_MESSAGE_PREFIX + result.getAgentName()
                : HumanHandoffService.NO_AGENT_MESSAGE;
        sendReply(botUserId, event, message);
        return true;
    }

    private Set<Long> resolveTargets(AiReplyEvent event) {
        Set<Long> targets = new LinkedHashSet<>();
        if (event.getConversationType() == 2) {
            Long groupId = event.getGroupId();
            if (groupId == null || groupId <= 0) {
                return targets;
            }
            for (Long mentionedId : parseMentionIds(event.getExtra())) {
                if (isAi(mentionedId)) {
                    addIfMember(targets, groupId, mentionedId);
                }
            }
            if (containsMentionAll(event)) {
                addIfMember(targets, groupId, llamaUserId);
                addIfMember(targets, groupId, qwenUserId);
            }
            String content = event.getContent() == null
                    ? "" : event.getContent().toLowerCase(Locale.ROOT);
            if (content.contains("@llama")) {
                addIfMember(targets, groupId, llamaUserId);
            }
            if (content.contains("@qwen")) {
                addIfMember(targets, groupId, qwenUserId);
            }
            addServiceBotIfNoAgent(targets, groupId, event);
        } else if (event.getConversationType() == 1) {
            if (event.getToUserId() == llamaUserId) {
                targets.add(llamaUserId);
            } else if (event.getToUserId() == qwenUserId) {
                targets.add(qwenUserId);
            }
        }
        return targets;
    }

    private boolean containsMentionAll(AiReplyEvent event) {
        Map<String, Object> extra = event.getExtra();
        if (Boolean.TRUE.equals(extra.get("mentionAll"))) {
            return true;
        }
        String content = event.getContent() == null
                ? "" : event.getContent().toLowerCase(Locale.ROOT);
        return content.contains("@全体成员") || content.contains("@all");
    }

    private Set<Long> parseMentionIds(Map<String, Object> extra) {
        Set<Long> ids = new LinkedHashSet<>();
        Object mentions = extra.get("mentions");
        if (!(mentions instanceof Iterable<?> items)) {
            return ids;
        }
        for (Object item : items) {
            Long id = toLong(item);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void addIfMember(Set<Long> targets, long groupId, long userId) {
        if (groupService.isMember(groupId, userId)) {
            targets.add(userId);
        }
    }

    /**
     * 客服群且当前无在线人工客服时，把配置的机器人加入自动回复目标。
     */
    private void addServiceBotIfNoAgent(Set<Long> targets, long groupId, AiReplyEvent event) {
        Group group = groupService.getGroup(groupId);
        if (group == null
                || !"SERVICE".equalsIgnoreCase(group.getGroupType())
                || group.getCustomerUserId() == null
                || group.getCustomerUserId().longValue() != event.getSenderId()) {
            return;
        }
        String serviceStatus = group.getServiceStatus();
        if (serviceStatus != null && !"ACTIVE".equalsIgnoreCase(serviceStatus)) {
            return;
        }
        Long botUserId = group.getBotUserId();
        if (botUserId == null || botUserId <= 0) {
            return;
        }
        String department;
        try {
            department = agentSelector.departmentFor(group.getBizType());
        } catch (BizException e) {
            return;
        }
        if (!shouldBotReply(group, groupId, department, botUserId, event)) {
            return;
        }
        addIfMember(targets, groupId, botUserId);
    }

    /**
     * 客服群 AI 触发条件：被@ / 群内无人工客服 / 群内人工客服均不在线。
     */
    private boolean shouldBotReply(Group group, long groupId, String department,
                                   long botUserId, AiReplyEvent event) {
        // 被机器人昵称或通用 AI 称呼点名时始终回复
        Map<String, Object> extra = event.getExtra();
        if (extra != null) {
            Object mentions = extra.get("mentions");
            if (mentions instanceof List<?> list) {
                for (Object id : list) {
                    if (id != null && String.valueOf(id).equals(String.valueOf(botUserId))) {
                        return true;
                    }
                }
            }
        }
        String content = event.getContent() == null
                ? "" : event.getContent().toLowerCase(Locale.ROOT);
        String botName = userService.nickname(botUserId).toLowerCase(Locale.ROOT);
        if (content.contains("@" + botName) || content.contains("@机器人") || content.contains("@ai")) {
            return true;
        }

        // 统计群内人工客服（排除客户、机器人、群主，且属于目标部门）及在线状态
        boolean hasOnlineAgent = false;
        for (GroupMember member : groupService.members(groupId)) {
            long userId = member.getUserId();
            if (userId == group.getOwnerId() || userId == group.getCustomerUserId()
                    || userId == botUserId || isAi(userId)) {
                continue;
            }
            User user = userService.findById(userId);
            if (user == null || !department.equals(user.getDepartment())) {
                continue;
            }
            if (agentPresenceService.isOnline(userId)) {
                hasOnlineAgent = true;
                break;
            }
        }
        return !hasOnlineAgent;
    }

    private boolean isAi(long userId) {
        return userId == llamaUserId || userId == qwenUserId
                || userId == csProperties.getPreSaleBotUserId()
                || userId == csProperties.getAfterSaleBotUserId();
    }

    private boolean isServiceBot(long aiId) {
        return aiId == csProperties.getPreSaleBotUserId()
                || aiId == csProperties.getAfterSaleBotUserId();
    }

    private String roleOf(long aiId) {
        // 仅原 qwen 账号使用 qwen 模型；售前/售后机器人统一使用 llama3.1:8b。
        return aiId == qwenUserId ? "qwen" : "llama";
    }

    /**
     * 按机器人 ID 选择角色提示词：售前/售后机器人各用专属 persona，其余用模型默认提示词。
     * 提示词与模型解耦：售前/售后共用 llama3.1:8b 但表现出不同服务身份。
     */
    private String systemPromptOf(long aiId, String role) {
        if (aiId == csProperties.getPreSaleBotUserId()) {
            return personaProperties.getPreSalePrompt();
        }
        if (aiId == csProperties.getAfterSaleBotUserId()) {
            return personaProperties.getAfterSalePrompt();
        }
        if (aiId == llamaUserId) {
            return personaProperties.getLlamaPrompt();
        }
        if (aiId == qwenUserId) {
            return personaProperties.getQwenPrompt();
        }
        return personaProperties.getDefaultPrompt();
    }

    private String buildPrompt(AiReplyEvent event) {
        String sender = userService.nickname(event.getSenderId());
        String content = event.getContent() == null ? "" : event.getContent();
        if (event.getConversationType() == 2) {
            return "群聊中用户 " + sender + " 提到了你，请结合上下文简短回复：\n" + content;
        }
        return "用户 " + sender + " 在私聊中对你说：\n" + content;
    }

    /**
     * 把业务卡片与命中的知识片段注入提示词，让售前/售后机器人基于真实业务数据回答。
     */
    private String businessContext(AiReplyEvent event) {
        StringBuilder context = new StringBuilder();
        if (event.getGroupId() != null && event.getGroupId() > 0) {
            List<String> cards = jdbcTemplate.queryForList(
                    "SELECT extra_json FROM im_message WHERE conversation_id = ? " +
                            "AND msg_type = 'CUSTOM' AND extra_json LIKE '%card%' ORDER BY seq DESC LIMIT 1",
                    String.class, ConversationIds.group(event.getGroupId()));
            if (!cards.isEmpty()) {
                context.append("\n当前业务卡片：").append(cards.get(0));
            }
        }
        for (KnowledgeService.Knowledge knowledge : knowledgeService.search("mall", event.getContent(), 3)) {
            context.append("\n知识[").append(knowledge.title()).append("]：").append(knowledge.content());
        }
        return context.toString();
    }

    private void sendReply(long aiId, AiReplyEvent event, String answer) {
        sendReply(aiId, event, answer, List.of());
    }

    private void sendReply(long aiId, AiReplyEvent event, String answer, List<String> suggestions) {
        ChatMessage reply = new ChatMessage();
        reply.setMsgId("ai-" + event.getMsgId() + "-" + aiId);
        reply.setConversationType(event.getConversationType());
        if (event.getConversationType() == 2) {
            reply.setGroupId(event.getGroupId());
        } else {
            reply.setToUserId(event.getSenderId());
        }
        reply.setMsgType(MsgType.TEXT);
        reply.setContent(answer);
        if (suggestions != null && !suggestions.isEmpty()) {
            reply.setExtra(Map.of("suggestions", suggestions));
        }
        messageService.send(aiId, reply);
    }
}
