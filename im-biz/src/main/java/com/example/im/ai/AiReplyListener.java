package com.example.im.ai;

import com.example.im.common.BizException;
import com.example.im.cs.AgentPresenceService;
import com.example.im.cs.AgentSelector;
import com.example.im.cs.CsProperties;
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
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AI 自动回复监听器：在消息事务提交后异步判断是否需要调用 llama / qwen 回复。
 */
@Component
public class AiReplyListener {

    private static final Logger log = LoggerFactory.getLogger(AiReplyListener.class);

    private final AiClient aiClient;
    private final MessageService messageService;
    private final UserService userService;
    private final GroupService groupService;
    private final AgentSelector agentSelector;
    private final AgentPresenceService agentPresenceService;
    private final CsProperties csProperties;
    private final AiPersonaProperties personaProperties;
    private final boolean enabled;
    private final long llamaUserId;
    private final long qwenUserId;

    public AiReplyListener(AiClient aiClient,
                           MessageService messageService,
                           UserService userService,
                           GroupService groupService,
                           AgentSelector agentSelector,
                           AgentPresenceService agentPresenceService,
                           CsProperties csProperties,
                           AiPersonaProperties personaProperties,
                           @Value("${im.ai.enabled:true}") boolean enabled,
                           @Value("${im.ai.llama-user-id:21}") long llamaUserId,
                           @Value("${im.ai.qwen-user-id:22}") long qwenUserId) {
        this.aiClient = aiClient;
        this.messageService = messageService;
        this.userService = userService;
        this.groupService = groupService;
        this.agentSelector = agentSelector;
        this.agentPresenceService = agentPresenceService;
        this.csProperties = csProperties;
        this.personaProperties = personaProperties;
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
        Set<Long> targets = resolveTargets(event);
        for (Long aiId : targets) {
            try {
                String role = roleOf(aiId);
                String systemPrompt = systemPromptOf(aiId, role);
                String answer = aiClient.chat(role, systemPrompt, buildPrompt(event));
                if (answer == null || answer.isBlank()) {
                    answer = "我暂时没有生成回复。";
                }
                sendReply(aiId, event, answer);
            } catch (Exception e) {
                log.warn("AI 自动回复失败，aiId={}", aiId, e);
            }
        }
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
        if (agentPresenceService.hasOnlineAgent(department)) {
            return;
        }
        addIfMember(targets, groupId, botUserId);
    }

    private boolean isAi(long userId) {
        return userId == llamaUserId || userId == qwenUserId
                || userId == csProperties.getPreSaleBotUserId()
                || userId == csProperties.getAfterSaleBotUserId();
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

    private void sendReply(long aiId, AiReplyEvent event, String answer) {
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
        messageService.send(aiId, reply);
    }
}
