package com.example.im.message;

import com.example.im.common.BizException;
import com.example.im.common.ConversationIds;
import com.example.im.common.ErrorCode;
import com.example.im.common.IdGenerator;
import com.example.im.common.JsonUtils;
import com.example.im.conversation.ConversationService;
import com.example.im.group.GroupService;
import com.example.im.infra.sequence.SequenceService;
import com.example.im.protocol.Attachment;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MessageApi;
import com.example.im.protocol.PullMessageResp;
import com.example.im.protocol.SendMessageResp;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * 消息核心服务：编排去重、会话解析、序列号分配、持久化、fanout 与 ACK。
 *
 * <p>消息提交后会发布 {@link AiReplyEvent}，由 AI 监听器异步处理自动回复。</p>
 */
@Service
public class MessageService implements MessageApi {

    private static final RowMapper<ChatMessage> MESSAGE_MAPPER = (rs, rowNum) -> {
        ChatMessage message = new ChatMessage();
        message.setMsgId(String.valueOf(rs.getLong("id")));
        message.setConversationId(rs.getString("conversation_id"));
        message.setConversationType(ConversationIds.isGroup(rs.getString("conversation_id")) ? 2 : 1);
        message.setFromUserId(rs.getLong("sender_id"));
        if (message.getConversationType() == 2) {
            message.setGroupId(Long.parseLong(rs.getString("conversation_id").substring(2)));
        } else {
            String[] participants = rs.getString("conversation_id").substring(2).split("_");
            long first = Long.parseLong(participants[0]);
            long second = Long.parseLong(participants[1]);
            message.setToUserId(first == message.getFromUserId() ? second : first);
        }
        message.setSeq(rs.getLong("seq"));
        message.setMsgType(com.example.im.protocol.MsgType.valueOf(rs.getString("msg_type")));
        message.setContent(rs.getString("content"));
        message.setCreatedAt(rs.getTimestamp("created_at").getTime());
        String attachmentJson = rs.getString("attachment_json");
        if (attachmentJson != null && !attachmentJson.isEmpty()) {
            message.setAttachment(JsonUtils.fromJson(attachmentJson, Attachment.class));
        }
        String extraJson = rs.getString("extra_json");
        if (extraJson != null && !extraJson.isEmpty()) {
            message.setExtra(JsonUtils.fromJson(extraJson, java.util.Map.class));
        }
        return message;
    };

    private final JdbcTemplate jdbcTemplate;
    private final IdGenerator idGenerator = IdGenerator.defaultGenerator();
    private final SequenceService sequenceService;
    private final ConversationService conversationService;
    private final GroupService groupService;
    private final DedupeService dedupeService;
    private final MessageFanoutService fanoutService;
    private final ApplicationEventPublisher eventPublisher;

    public MessageService(JdbcTemplate jdbcTemplate,
                          SequenceService sequenceService,
                          ConversationService conversationService,
                          GroupService groupService,
                          DedupeService dedupeService,
                          MessageFanoutService fanoutService,
                          ApplicationEventPublisher eventPublisher) {
        this.jdbcTemplate = jdbcTemplate;
        this.sequenceService = sequenceService;
        this.conversationService = conversationService;
        this.groupService = groupService;
        this.dedupeService = dedupeService;
        this.fanoutService = fanoutService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 发送消息的统一入口：去重、解析会话、分配 seq、落库、fanout 并发布 AI 回复事件。
     *
     * @param userId 真实发送者 ID，由网关鉴权后传入，避免客户端伪造
     * @param input  客户端消息体
     * @return 包含 clientMsgId / msgId / seq 的发送回执
     */
    @Override
    @Transactional
    public SendMessageResp send(long userId, ChatMessage input) {
        if (input == null) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        String clientMsgId = input.getMsgId();
        if (clientMsgId == null || clientMsgId.isEmpty()) {
            clientMsgId = String.valueOf(idGenerator.nextId());
            input.setMsgId(clientMsgId);
        }
        SendMessageResp previous = dedupeService.get(userId, clientMsgId);
        if (previous != null) {
            return previous;
        }

        String conversationId = resolveConversationId(userId, input);
        long msgId = idGenerator.nextId();
        long seq = sequenceService.next(conversationId);
        long now = Instant.now().toEpochMilli();

        jdbcTemplate.update(
                "INSERT INTO im_message " +
                        "(id, conversation_id, seq, sender_id, msg_type, content, attachment_json, extra_json, created_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                msgId, conversationId, seq, userId, input.getMsgType().name(), input.getContent(),
                input.getAttachment() == null ? null : JsonUtils.toJson(input.getAttachment()),
                input.getExtra() == null || input.getExtra().isEmpty() ? null : JsonUtils.toJson(input.getExtra()),
                Timestamp.from(Instant.now()));
        if (input.getAttachment() != null) {
            Attachment attachment = input.getAttachment();
            jdbcTemplate.update(
                    "INSERT INTO im_attachment " +
                            "(id, msg_id, file_name, object_key, url, size, mime_type, duration, width, height, checksum, created_at) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    idGenerator.nextId(), msgId, attachment.getFileName(),
                    attachment.getUrl(), attachment.getUrl(), attachment.getSize(), attachment.getMimeType(),
                    attachment.getDuration(), attachment.getWidth(), attachment.getHeight(),
                    attachment.getChecksum(), Timestamp.from(Instant.now()));
        }
        conversationService.touch(conversationId, seq);

        ChatMessage stored = copyOf(input, userId, conversationId, String.valueOf(msgId), seq, now);
        fanoutService.fanout(userId, stored);

        SendMessageResp response = new SendMessageResp(clientMsgId, String.valueOf(msgId), seq, now);
        dedupeService.remember(userId, clientMsgId, response);
        Long groupId = stored.getConversationType() == 2 ? stored.getGroupId() : null;
        eventPublisher.publishEvent(new AiReplyEvent(
                userId, clientMsgId, String.valueOf(msgId), stored.getConversationType(),
                groupId, stored.getToUserId(), stored.getContent(), stored.getExtra()));
        return response;
    }

    @Override
    public PullMessageResp pull(long userId, String conversationId, long lastSeq, int limit) {
        String sql;
        Object[] params;
        if (isReadDiffusionGroup(conversationId)) {
            sql = "SELECT m.*, c.ref_id FROM im_message m " +
                    "JOIN im_conversation c ON c.id = m.conversation_id " +
                    "WHERE m.conversation_id = ? AND m.seq > ? ORDER BY m.seq LIMIT ?";
            params = new Object[]{conversationId, lastSeq, limit};
        } else {
            sql = "SELECT m.*, c.ref_id FROM im_user_inbox i " +
                    "JOIN im_message m ON m.id = i.msg_id " +
                    "JOIN im_conversation c ON c.id = m.conversation_id " +
                    "WHERE i.user_id = ? AND i.conversation_id = ? AND m.seq > ? " +
                    "ORDER BY m.seq LIMIT ?";
            params = new Object[]{userId, conversationId, lastSeq, limit};
        }
        List<ChatMessage> messages = jdbcTemplate.query(sql, MESSAGE_MAPPER, params);
        return new PullMessageResp(messages, messages.size() == limit);
    }

    /**
     * 处理投递 / 已读回执；读扩散群聊在已读 ACK 时推进用户群游标。
     */
    @Override
    @Transactional
    public void ack(long userId, String msgId, int ackType) {
        long id;
        try {
            id = Long.parseLong(msgId);
        } catch (Exception e) {
            return;
        }
        if (ackType == 1) {
            jdbcTemplate.update("UPDATE im_user_inbox SET delivered = 1 WHERE user_id = ? AND msg_id = ?",
                    userId, id);
            return;
        }
        jdbcTemplate.update("UPDATE im_user_inbox SET is_read = 1, delivered = 1 WHERE user_id = ? AND msg_id = ?",
                userId, id);
        List<MessageLocation> locations = jdbcTemplate.query(
                "SELECT conversation_id, seq FROM im_message WHERE id = ?",
                (rs, rowNum) -> new MessageLocation(
                        rs.getString("conversation_id"), rs.getLong("seq")), id);
        for (MessageLocation location : locations) {
            if (!ConversationIds.isGroup(location.conversationId())) {
                continue;
            }
            long groupId = Long.parseLong(location.conversationId().substring(2));
            jdbcTemplate.update(
                    "UPDATE im_group_cursor SET last_seq = ?, updated_at = ? " +
                            "WHERE user_id = ? AND group_id = ? AND last_seq < ?",
                    location.seq(), Timestamp.from(Instant.now()), userId, groupId, location.seq());
        }
    }

    private String resolveConversationId(long userId, ChatMessage message) {
        if (message.getConversationType() == 2) {
            long groupId = message.getGroupId();
            if (groupId <= 0 && message.getConversationId() != null) {
                groupId = Long.parseLong(message.getConversationId().substring(2));
            }
            if (!groupService.isMember(groupId, userId)) {
                throw new BizException(ErrorCode.FORBIDDEN, "不是群成员");
            }
            message.setGroupId(groupId);
            return ConversationIds.group(groupId);
        }
        if (message.getToUserId() <= 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "缺少接收方");
        }
        return conversationService.ensureP2p(userId, message.getToUserId());
    }

    private boolean isReadDiffusionGroup(String conversationId) {
        if (!ConversationIds.isGroup(conversationId)) {
            return false;
        }
        com.example.im.group.Group group = groupService.getGroup(Long.parseLong(conversationId.substring(2)));
        return group != null && group.getFanoutMode() == com.example.im.group.FanoutModeResolver.READ_DIFFUSION;
    }

    private ChatMessage copyOf(ChatMessage source, long senderId, String conversationId,
                               String msgId, long seq, long createdAt) {
        ChatMessage message = new ChatMessage();
        message.setMsgId(msgId);
        message.setConversationId(conversationId);
        message.setConversationType(source.getConversationType());
        message.setFromUserId(senderId);
        message.setToUserId(source.getToUserId());
        message.setGroupId(source.getGroupId());
        message.setSeq(seq);
        message.setMsgType(source.getMsgType());
        message.setContent(source.getContent());
        message.setAttachment(source.getAttachment());
        message.setExtra(source.getExtra());
        message.setCreatedAt(createdAt);
        return message;
    }

    private record MessageLocation(String conversationId, long seq) {
    }
}
