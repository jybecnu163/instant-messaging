package com.example.im.message;

import com.example.im.common.ConversationIds;
import com.example.im.common.IdGenerator;
import com.example.im.common.JsonUtils;
import com.example.im.group.FanoutModeResolver;
import com.example.im.group.Group;
import com.example.im.group.GroupMember;
import com.example.im.group.GroupService;
import com.example.im.infra.route.RouteRegistry;
import com.example.im.protocol.ChatMessage;
import com.example.im.push.PushService;
import com.example.im.protocol.MessageSink;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 消息扩散服务：根据单聊 / 群聊和写扩散 / 读扩散模式写入收件箱或游标，并触发下行推送。
 */
@Service
public class MessageFanoutService {

    private final JdbcTemplate jdbcTemplate;
    private final GroupService groupService;
    private final FanoutModeResolver modeResolver;
    private final IdGenerator idGenerator = IdGenerator.defaultGenerator();
    private final MessageSink messageSink;
    private final RouteRegistry routeRegistry;
    private final PushService pushService;

    public MessageFanoutService(JdbcTemplate jdbcTemplate,
                                GroupService groupService,
                                FanoutModeResolver modeResolver,
                                ObjectProvider<MessageSink> messageSinkProvider,
                                RouteRegistry routeRegistry,
                                ObjectProvider<PushService> pushServiceProvider) {
        this.jdbcTemplate = jdbcTemplate;
        this.groupService = groupService;
        this.modeResolver = modeResolver;
        this.messageSink = messageSinkProvider.getIfAvailable();
        this.routeRegistry = routeRegistry;
        this.pushService = pushServiceProvider.getIfAvailable();
    }

    /**
     * 按会话类型选择扩散策略：单聊写双方 inbox，群聊按扩散模式处理。
     */
    public void fanout(long senderId, ChatMessage message) {
        if (message.getConversationType() == 2) {
            fanoutGroup(senderId, message);
        } else {
            writeInbox(message.getToUserId(), message, senderId == message.getToUserId());
            if (senderId != message.getToUserId()) {
                writeInbox(senderId, message, true);
            }
            push(message.getToUserId(), message);
        }
    }

    private void fanoutGroup(long senderId, ChatMessage message) {
        Group group = groupService.getGroup(message.getGroupId());
        if (group == null) {
            return;
        }
        List<Long> memberIds = new ArrayList<>();
        for (GroupMember member : groupService.members(group.getId())) {
            memberIds.add(member.getUserId());
        }
        boolean writeDiffusion = group.getFanoutMode() == FanoutModeResolver.WRITE_DIFFUSION
                || modeResolver.useWriteDiffusion(group);

        if (writeDiffusion) {
            for (long memberId : memberIds) {
                writeInbox(memberId, message, memberId == senderId);
            }
        } else {
            updateCursor(senderId, group.getId(), message.getSeq());
            Set<Long> mentioned = parseMentions(message, memberIds);
            for (long memberId : mentioned) {
                if (memberIds.contains(memberId)) {
                    writeInbox(memberId, message, memberId == senderId);
                }
            }
        }

        Set<Long> pushTargets = new LinkedHashSet<>(memberIds);
        pushTargets.remove(senderId);
        for (long memberId : pushTargets) {
            push(memberId, message);
        }
    }

    private void writeInbox(long userId, ChatMessage message, boolean alreadyRead) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO im_user_inbox " +
                            "(id, user_id, conversation_id, msg_id, seq, delivered, is_read, created_at) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    idGenerator.nextId(), userId, message.getConversationId(),
                    Long.parseLong(message.getMsgId()), message.getSeq(),
                    alreadyRead ? 1 : 0, alreadyRead ? 1 : 0,
                    Timestamp.from(Instant.now()));
        } catch (DuplicateKeyException ignored) {
            // 幂等：同一条消息只写一次收件箱
        } catch (NumberFormatException e) {
            throw new IllegalStateException("消息 ID 不是数字", e);
        }
    }

    private void updateCursor(long userId, long groupId, long seq) {
        jdbcTemplate.update(
                "UPDATE im_group_cursor SET last_seq = ?, updated_at = ? " +
                        "WHERE user_id = ? AND group_id = ? AND last_seq < ?",
                seq, Timestamp.from(Instant.now()), userId, groupId, seq);
    }

    /**
     * 解析 extra 中的 @提醒：mentions 数组按用户 ID 处理，mentionAll 展开为全部群成员。
     */
    private Set<Long> parseMentions(ChatMessage message, Collection<Long> groupMemberIds) {
        Set<Long> result = new LinkedHashSet<>();
        String extraJson = JsonUtils.toJson(message.getExtra());
        try {
            JsonNode root = JsonUtils.mapper().readTree(extraJson);
            JsonNode mentions = root.get("mentions");
            if (mentions != null && mentions.isArray()) {
                for (JsonNode item : mentions) {
                    result.add(item.asLong());
                }
            }
            JsonNode mentionAll = root.get("mentionAll");
            if (mentionAll != null && mentionAll.asBoolean(false) && groupMemberIds != null) {
                result.addAll(groupMemberIds);
            }
        } catch (Exception ignored) {
            // extra 中 mentions 不是合法 JSON 数组时忽略
        }
        return result;
    }

    private void push(long userId, ChatMessage message) {
        if (messageSink != null) {
            messageSink.push(userId, message);
        }
        if (pushService != null && routeRegistry.onlineDeviceCount(userId) == 0) {
            String content = message.getContent();
            if (content == null || content.isBlank()) {
                content = "[" + message.getMsgType() + "]";
            }
            if (content.length() > 100) {
                content = content.substring(0, 100);
            }
            String title = message.getConversationType() == 2 ? "群聊新消息" : "新消息";
            pushService.sendOfflinePush(userId, title, content);
        }
    }
}
