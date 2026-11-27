package com.example.im.group;

import com.example.im.common.BizException;
import com.example.im.common.ConversationIds;
import com.example.im.common.ErrorCode;
import com.example.im.common.IdGenerator;
import com.example.im.infra.sequence.SequenceService;
import com.example.im.protocol.GroupEventSink;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class GroupService {

    private static final RowMapper<Group> GROUP_MAPPER = (rs, rowNum) -> new Group(
            rs.getLong("id"),
            rs.getString("name"),
            rs.getString("description"),
            rs.getLong("owner_id"),
            rs.getInt("member_count"),
            rs.getInt("fanout_mode"),
            rs.getInt("fanout_threshold"));

    private static final RowMapper<GroupMember> MEMBER_MAPPER = (rs, rowNum) -> new GroupMember(
            rs.getLong("group_id"),
            rs.getLong("user_id"),
            rs.getInt("role"),
            rs.getTimestamp("joined_at").getTime());

    private final JdbcTemplate jdbcTemplate;
    private final SequenceService sequenceService;
    private final IdGenerator idGenerator = IdGenerator.defaultGenerator();
    private final FanoutModeResolver modeResolver;
    private final ObjectProvider<GroupEventSink> eventSinkProvider;

    public GroupService(JdbcTemplate jdbcTemplate,
                        SequenceService sequenceService,
                        FanoutModeResolver modeResolver,
                        ObjectProvider<GroupEventSink> eventSinkProvider) {
        this.jdbcTemplate = jdbcTemplate;
        this.sequenceService = sequenceService;
        this.modeResolver = modeResolver;
        this.eventSinkProvider = eventSinkProvider;
    }

    @Transactional
    public long createGroup(long ownerId, String name, Integer threshold) {
        return createGroup(ownerId, name, "", threshold);
    }

    @Transactional
    public long createGroup(long ownerId, String name, String description, Integer threshold) {
        long groupId = idGenerator.nextId();
        int effectiveThreshold = threshold == null || threshold <= 0 ? 200 : threshold;
        String groupDescription = description == null ? "" : description;
        jdbcTemplate.update(
                "INSERT INTO im_group (id, name, description, owner_id, member_count, fanout_mode, fanout_threshold, created_at) " +
                        "VALUES (?, ?, ?, ?, 1, 1, ?, ?)",
                groupId, name, groupDescription, ownerId, effectiveThreshold, Timestamp.from(Instant.now()));
        jdbcTemplate.update(
                "INSERT INTO im_group_member (group_id, user_id, role, joined_at) VALUES (?, ?, 2, ?)",
                groupId, ownerId, Timestamp.from(Instant.now()));
        String conversationId = ConversationIds.group(groupId);
        jdbcTemplate.update(
                "INSERT INTO im_conversation (id, type, ref_id, last_msg_seq, updated_at) VALUES (?, 2, ?, 0, ?)",
                conversationId, groupId, Timestamp.from(Instant.now()));
        sequenceService.ensureConversation(conversationId);
        jdbcTemplate.update(
                "INSERT INTO im_group_cursor (user_id, group_id, last_seq, updated_at) VALUES (?, ?, 0, ?)",
                ownerId, groupId, Timestamp.from(Instant.now()));
        return groupId;
    }

    @Transactional
    public void joinGroup(long groupId, long userId) {
        Group group = getGroup(groupId);
        if (group == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "群不存在");
        }
        try {
            jdbcTemplate.update(
                    "INSERT INTO im_group_member (group_id, user_id, role, joined_at) VALUES (?, ?, 0, ?)",
                    groupId, userId, Timestamp.from(Instant.now()));
        } catch (DuplicateKeyException ignored) {
            return;
        }
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_group_member WHERE group_id = ? AND status = 1", Integer.class, groupId);
        int memberCount = count == null ? 1 : count;
        int mode = useWriteDiffusion(group.getFanoutThreshold(), memberCount)
                ? FanoutModeResolver.WRITE_DIFFUSION
                : FanoutModeResolver.READ_DIFFUSION;
        jdbcTemplate.update("UPDATE im_group SET member_count = ?, fanout_mode = ? WHERE id = ?",
                memberCount, mode, groupId);
        Long lastSeq = jdbcTemplate.queryForObject(
                "SELECT last_msg_seq FROM im_conversation WHERE id = ?", Long.class,
                ConversationIds.group(groupId));
        jdbcTemplate.update(
                "INSERT INTO im_group_cursor (user_id, group_id, last_seq, updated_at) VALUES (?, ?, ?, ?)",
                userId, groupId, lastSeq == null ? 0L : lastSeq, Timestamp.from(Instant.now()));
    }

    @Transactional
    public void removeMember(long groupId, long userId) {
        Group group = getGroup(groupId);
        if (group == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "群不存在");
        }
        if (group.getOwnerId() == userId) {
            throw new BizException(ErrorCode.PARAM_ERROR, "群主不能移出群组");
        }
        jdbcTemplate.update(
                "UPDATE im_group_member SET status = 0 WHERE group_id = ? AND user_id = ?",
                groupId, userId);
        jdbcTemplate.update("DELETE FROM im_group_cursor WHERE group_id = ? AND user_id = ?", groupId, userId);
        jdbcTemplate.update("DELETE FROM im_user_inbox WHERE conversation_id = ? AND user_id = ?",
                ConversationIds.group(groupId), userId);
        refreshGroupMode(groupId);
    }

    @Transactional
    public void dissolveGroup(long groupId) {
        Group group = getGroup(groupId);
        if (group == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "群不存在");
        }
        String conversationId = ConversationIds.group(groupId);
        jdbcTemplate.update("DELETE FROM im_user_inbox WHERE conversation_id = ?", conversationId);
        jdbcTemplate.update("DELETE FROM im_group_cursor WHERE group_id = ?", groupId);
        jdbcTemplate.update("DELETE FROM im_group_member WHERE group_id = ?", groupId);
        jdbcTemplate.update("DELETE FROM im_sequence WHERE conversation_id = ?", conversationId);
        jdbcTemplate.update("DELETE FROM im_conversation WHERE id = ?", conversationId);
        jdbcTemplate.update("DELETE FROM im_group WHERE id = ?", groupId);
    }

    public void notifyUsers(Collection<Long> userIds) {
        GroupEventSink sink = eventSinkProvider.getIfAvailable();
        if (sink == null) {
            return;
        }
        Set<Long> distinct = new LinkedHashSet<>(userIds);
        for (Long userId : distinct) {
            sink.groupUpdated(userId);
        }
    }

    public void notifyGroupMembers(long groupId) {
        GroupEventSink sink = eventSinkProvider.getIfAvailable();
        if (sink == null) {
            return;
        }
        for (GroupMember member : members(groupId)) {
            sink.groupUpdated(member.getUserId());
        }
    }

    private void refreshGroupMode(long groupId) {
        Group group = getGroup(groupId);
        if (group == null) {
            return;
        }
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_group_member WHERE group_id = ? AND status = 1", Integer.class, groupId);
        int memberCount = count == null ? 0 : count;
        int mode = useWriteDiffusion(group.getFanoutThreshold(), memberCount)
                ? FanoutModeResolver.WRITE_DIFFUSION
                : FanoutModeResolver.READ_DIFFUSION;
        jdbcTemplate.update("UPDATE im_group SET member_count = ?, fanout_mode = ? WHERE id = ?",
                memberCount, mode, groupId);
    }

    private boolean useWriteDiffusion(int threshold, int memberCount) {
        return memberCount <= (threshold > 0 ? threshold : 200);
    }

    public List<Group> allGroups() {
        return jdbcTemplate.query(
                "SELECT id, name, description, owner_id, member_count, fanout_mode, fanout_threshold FROM im_group ORDER BY id",
                GROUP_MAPPER);
    }

    public Group getGroup(long groupId) {
        List<Group> groups = jdbcTemplate.query(
                "SELECT id, name, description, owner_id, member_count, fanout_mode, fanout_threshold FROM im_group WHERE id = ?",
                GROUP_MAPPER, groupId);
        return groups.isEmpty() ? null : groups.get(0);
    }

    public List<Group> groupsOfUser(long userId) {
        return jdbcTemplate.query(
                "SELECT g.id, g.name, g.description, g.owner_id, g.member_count, g.fanout_mode, g.fanout_threshold " +
                        "FROM im_group g JOIN im_group_member m ON m.group_id = g.id " +
                        "WHERE m.user_id = ? AND m.status = 1 ORDER BY g.id",
                GROUP_MAPPER, userId);
    }

    public List<GroupMember> members(long groupId) {
        return jdbcTemplate.query(
                "SELECT group_id, user_id, role, joined_at FROM im_group_member " +
                        "WHERE group_id = ? AND status = 1 ORDER BY user_id",
                MEMBER_MAPPER, groupId);
    }

    public boolean isMember(long groupId, long userId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_group_member WHERE group_id = ? AND user_id = ? AND status = 1",
                Integer.class, groupId, userId);
        return count != null && count > 0;
    }
}
