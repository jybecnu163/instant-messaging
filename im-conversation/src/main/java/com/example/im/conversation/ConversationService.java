package com.example.im.conversation;

import com.example.im.common.ConversationIds;
import com.example.im.group.FanoutModeResolver;
import com.example.im.group.Group;
import com.example.im.group.GroupService;
import com.example.im.infra.sequence.SequenceService;
import com.example.im.user.UserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 会话服务：维护单聊会话、会话列表和未读数计算。
 *
 * <p>读扩散群聊缺少游标时按 0 处理，避免新成员加入后查询报错。</p>
 */
@Service
public class ConversationService {

    private static final RowMapper<ConversationRow> ROW_MAPPER = (rs, rowNum) -> new ConversationRow(
            rs.getString("id"),
            rs.getInt("type"),
            rs.getLong("ref_id"),
            rs.getLong("last_msg_seq"),
            rs.getTimestamp("updated_at").getTime());

    private final JdbcTemplate jdbcTemplate;
    private final SequenceService sequenceService;
    private final UserService userService;
    private final GroupService groupService;

    public ConversationService(JdbcTemplate jdbcTemplate,
                               SequenceService sequenceService,
                               UserService userService,
                               GroupService groupService) {
        this.jdbcTemplate = jdbcTemplate;
        this.sequenceService = sequenceService;
        this.userService = userService;
        this.groupService = groupService;
    }

    public String ensureP2p(long userA, long userB) {
        String id = ConversationIds.p2p(userA, userB);
        jdbcTemplate.update(
                "INSERT INTO im_conversation (id, type, ref_id, last_msg_seq, updated_at) " +
                        "SELECT ?, 1, ?, 0, ? WHERE NOT EXISTS " +
                        "(SELECT 1 FROM im_conversation WHERE id = ?)",
                id, userA < userB ? userB : userA, Timestamp.from(Instant.now()), id);
        sequenceService.ensureConversation(id);
        return id;
    }

    /**
     * 服务端保存的用户会话拉取位点，供换设备/刷新页面时接续。
     */
    public long cursor(long userId, String conversationId) {
        List<Long> rows = jdbcTemplate.queryForList(
                "SELECT last_seq FROM im_conversation_cursor WHERE user_id = ? AND conversation_id = ?",
                Long.class, userId, conversationId);
        return rows.isEmpty() || rows.get(0) == null ? 0L : rows.get(0);
    }

    public void advanceCursor(long userId, String conversationId, long seq) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO im_conversation_cursor (user_id, conversation_id, last_seq, updated_at) " +
                            "VALUES (?, ?, ?, ?)",
                    userId, conversationId, seq, Timestamp.from(Instant.now()));
        } catch (org.springframework.dao.DuplicateKeyException ignored) {
            jdbcTemplate.update(
                    "UPDATE im_conversation_cursor SET last_seq = ?, updated_at = ? " +
                            "WHERE user_id = ? AND conversation_id = ? AND last_seq < ?",
                    seq, Timestamp.from(Instant.now()), userId, conversationId, seq);
        }
    }

    public void touch(String conversationId, long seq) {
        jdbcTemplate.update(
                "UPDATE im_conversation SET last_msg_seq = ?, updated_at = ? WHERE id = ?",
                seq, Timestamp.from(Instant.now()), conversationId);
    }

    public List<Conversation> list(long userId) {
        List<ConversationRow> rows = jdbcTemplate.query(
                "SELECT id, type, ref_id, last_msg_seq, updated_at FROM im_conversation c " +
                        "WHERE (c.type = 1 AND c.id IN " +
                        "(SELECT conversation_id FROM im_user_inbox WHERE user_id = ?)) " +
                        "OR (c.type = 2 AND c.ref_id IN " +
                        "(SELECT group_id FROM im_group_member WHERE user_id = ? AND status = 1)) " +
                        "ORDER BY c.updated_at DESC",
                ROW_MAPPER, userId, userId);
        List<Conversation> result = new ArrayList<>();
        for (ConversationRow row : rows) {
            if (row.type == 1) {
                long otherUserId = otherUserId(row, userId);
                result.add(new Conversation(row.id, row.type, otherUserId,
                        userService.nickname(otherUserId), row.lastMsgSeq,
                        unread(userId, row), row.updatedAt));
            } else {
                result.add(new Conversation(row.id, row.type, row.refId, groupName(row.refId),
                        row.lastMsgSeq, unread(userId, row), row.updatedAt));
            }
        }
        return result;
    }

    private long otherUserId(ConversationRow row, long userId) {
        String[] parts = row.id.substring(2).split("_");
        long first = Long.parseLong(parts[0]);
        long second = Long.parseLong(parts[1]);
        return first == userId ? second : first;
    }

    public long unread(long userId, ConversationRow row) {
        if (row.type == 2) {
            Group group = groupService.getGroup(row.refId);
            if (group != null && group.getFanoutMode() == FanoutModeResolver.READ_DIFFUSION) {
                Long maxSeq = jdbcTemplate.queryForObject(
                        "SELECT MAX(seq) FROM im_message WHERE conversation_id = ?", Long.class, row.id);
                List<Long> cursors = jdbcTemplate.queryForList(
                        "SELECT last_seq FROM im_group_cursor WHERE user_id = ? AND group_id = ?",
                        Long.class, userId, row.refId);
                long latest = maxSeq == null ? 0L : maxSeq;
                long read = cursors.isEmpty() || cursors.get(0) == null ? 0L : cursors.get(0);
                return Math.max(0, latest - read);
            }
        }
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_user_inbox WHERE user_id = ? AND conversation_id = ? AND is_read = 0",
                Long.class, userId, row.id);
        return count == null ? 0L : count;
    }

    private String groupName(long groupId) {
        Group group = groupService.getGroup(groupId);
        return group == null ? String.valueOf(groupId) : group.getName();
    }

    public static class ConversationRow {
        final String id;
        final int type;
        final long refId;
        final long lastMsgSeq;
        final long updatedAt;

        ConversationRow(String id, int type, long refId, long lastMsgSeq, long updatedAt) {
            this.id = id;
            this.type = type;
            this.refId = refId;
            this.lastMsgSeq = lastMsgSeq;
            this.updatedAt = updatedAt;
        }
    }
}
