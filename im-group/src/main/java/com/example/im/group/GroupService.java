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

/**
 * 群组领域服务：负责建群、成员变更、扩散模式刷新与解散清理。
 *
 * <p>所有 Destructive 操作（移除成员、解散群组）都在此层校验操作人是否为群主，
 * Controller 只负责参数传递和通知。</p>
 */
@Service
public class GroupService {

    private static final int HISTORY_BACKFILL_LIMIT = 200;

    private static final RowMapper<Group> GROUP_MAPPER = (rs, rowNum) -> new Group(
            rs.getLong("id"),
            rs.getString("name"),
            rs.getString("description"),
            rs.getLong("owner_id"),
            rs.getInt("member_count"),
            rs.getInt("fanout_mode"),
            rs.getInt("fanout_threshold"),
            rs.getString("group_type"),
            rs.getString("tenant_id"),
            (Long) rs.getObject("customer_user_id"),
            rs.getString("biz_type"),
            rs.getString("biz_key"),
            rs.getString("service_status"),
            (Long) rs.getObject("bot_user_id"),
            rs.getTimestamp("closed_at"));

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

    /**
     * 创建群组并初始化群主成员、会话、序列号和群主游标。
     *
     * @param ownerId     群主用户 ID
     * @param name        群名称
     * @param description 群说明，可为空
     * @param threshold   写扩散阈值，非法值回退为 200
     * @return 新生成的群 ID
     */
    @Transactional
    public long createGroup(long ownerId, String name, String description, Integer threshold) {
        return createGroupInternal(ownerId, name, description, threshold,
                "NORMAL", null, null, null, null, "ACTIVE", null);
    }

    /**
     * 创建客服业务群，写入 tenant / customer / bizKey / bot 等客服字段。
     */
    @Transactional
    public long createServiceGroup(long ownerId, String name, String description, Integer threshold,
                                   String tenantId, long customerUserId, String bizType,
                                   String bizKey, Long botUserId) {
        return createGroupInternal(ownerId, name, description, threshold,
                "SERVICE", tenantId, customerUserId, bizType, bizKey, "ACTIVE", botUserId);
    }

    private long createGroupInternal(long ownerId, String name, String description, Integer threshold,
                                     String groupType, String tenantId, Long customerUserId,
                                     String bizType, String bizKey, String serviceStatus, Long botUserId) {
        long groupId = idGenerator.nextId();
        int effectiveThreshold = threshold == null || threshold <= 0 ? 200 : threshold;
        String groupDescription = description == null ? "" : description;
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update(
                "INSERT INTO im_group (id, name, description, owner_id, member_count, fanout_mode, " +
                        "fanout_threshold, created_at, group_type, tenant_id, customer_user_id, " +
                        "biz_type, biz_key, service_status, bot_user_id, closed_at) " +
                        "VALUES (?, ?, ?, ?, 1, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL)",
                groupId, name, groupDescription, ownerId, effectiveThreshold, now,
                groupType, tenantId, customerUserId, bizType, bizKey, serviceStatus, botUserId);
        jdbcTemplate.update(
                "INSERT INTO im_group_member (group_id, user_id, role, joined_at) VALUES (?, ?, 2, ?)",
                groupId, ownerId, now);
        String conversationId = ConversationIds.group(groupId);
        jdbcTemplate.update(
                "INSERT INTO im_conversation (id, type, ref_id, last_msg_seq, updated_at) VALUES (?, 2, ?, 0, ?)",
                conversationId, groupId, now);
        sequenceService.ensureConversation(conversationId);
        jdbcTemplate.update(
                "INSERT INTO im_group_cursor (user_id, group_id, last_seq, updated_at) VALUES (?, ?, 0, ?)",
                ownerId, groupId, now);
        return groupId;
    }

    /**
     * 按业务键查询有效客服群。
     */
    public Group findActiveServiceGroup(String tenantId, long customerUserId,
                                        String bizType, String bizKey) {
        List<Group> groups = jdbcTemplate.query(
                "SELECT id, name, description, owner_id, member_count, fanout_mode, fanout_threshold, " +
                        "group_type, tenant_id, customer_user_id, biz_type, biz_key, service_status, bot_user_id, closed_at " +
                        "FROM im_group WHERE group_type = 'SERVICE' AND service_status = 'ACTIVE' " +
                        "AND tenant_id = ? AND customer_user_id = ? AND biz_type = ? AND biz_key = ?",
                GROUP_MAPPER, tenantId, customerUserId, bizType, bizKey);
        return groups.isEmpty() ? null : groups.get(0);
    }

    /**
     * 确保客服成员存在且有效：不存在则插入，软删除则恢复。
     */
    @Transactional
    public void ensureServiceMember(long groupId, long userId, int role) {
        List<Integer> statuses = jdbcTemplate.queryForList(
                "SELECT status FROM im_group_member WHERE group_id = ? AND user_id = ?",
                Integer.class, groupId, userId);
        if (statuses.isEmpty()) {
            jdbcTemplate.update(
                    "INSERT INTO im_group_member (group_id, user_id, role, joined_at) VALUES (?, ?, ?, ?)",
                    groupId, userId, role, Timestamp.from(Instant.now()));
        } else if (statuses.get(0) == null || statuses.get(0) == 0) {
            jdbcTemplate.update(
                    "UPDATE im_group_member SET status = 1, role = ?, joined_at = ? WHERE group_id = ? AND user_id = ?",
                    role, Timestamp.from(Instant.now()), groupId, userId);
        } else {
            return;
        }
        refreshGroupMembership(groupId, userId);
    }

    private void refreshGroupMembership(long groupId, long userId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_group_member WHERE group_id = ? AND status = 1", Integer.class, groupId);
        int memberCount = count == null ? 1 : count;
        Group group = getGroup(groupId);
        int threshold = group == null ? 200 : group.getFanoutThreshold();
        int mode = useWriteDiffusion(threshold, memberCount)
                ? FanoutModeResolver.WRITE_DIFFUSION
                : FanoutModeResolver.READ_DIFFUSION;
        jdbcTemplate.update("UPDATE im_group SET member_count = ?, fanout_mode = ? WHERE id = ?",
                memberCount, mode, groupId);
        Long lastSeq = jdbcTemplate.queryForObject(
                "SELECT last_msg_seq FROM im_conversation WHERE id = ?", Long.class,
                ConversationIds.group(groupId));
        try {
            jdbcTemplate.update(
                    "INSERT INTO im_group_cursor (user_id, group_id, last_seq, updated_at) VALUES (?, ?, ?, ?)",
                    userId, groupId, lastSeq == null ? 0L : lastSeq, Timestamp.from(Instant.now()));
        } catch (DuplicateKeyException ignored) {
            // 游标已存在时忽略
        }
        backfillServiceHistory(groupId, userId, group);
    }

    /**
     * 新进客服回填客服群最近 200 条历史消息到收件箱，使其在写扩散模式下也能拉取到进群前的消息。
     * 逐条插入并忽略重复键，保证重复加入/恢复成员时幂等。
     */
    private void backfillServiceHistory(long groupId, long userId, Group group) {
        if (group == null || !"SERVICE".equalsIgnoreCase(group.getGroupType())) {
            return;
        }
        String conversationId = ConversationIds.group(groupId);
        List<HistoryMessage> history = jdbcTemplate.query(
                "SELECT id, seq FROM im_message WHERE conversation_id = ? ORDER BY seq DESC LIMIT ?",
                (rs, rowNum) -> new HistoryMessage(rs.getLong("id"), rs.getLong("seq")),
                conversationId, HISTORY_BACKFILL_LIMIT);
        Timestamp now = Timestamp.from(Instant.now());
        for (HistoryMessage message : history) {
            try {
                jdbcTemplate.update(
                        "INSERT INTO im_user_inbox " +
                                "(id, user_id, conversation_id, msg_id, seq, delivered, is_read, created_at) " +
                                "VALUES (?, ?, ?, ?, ?, 1, 0, ?)",
                        idGenerator.nextId(), userId, conversationId, message.id(), message.seq(), now);
            } catch (DuplicateKeyException ignored) {
                // 幂等：消息已在收件箱中时忽略
            }
        }
    }

    private record HistoryMessage(long id, long seq) {
    }

    /**
     * 加入群组：写入成员关系、刷新人数和扩散模式，并按当前会话 seq 初始化读取游标。
     */
    @Transactional
    public void joinGroup(long groupId, long userId) {
        Group group = getGroup(groupId);
        if (group == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "群不存在");
        }
        assertNotServiceCustomer(group, userId);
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

    /**
     * 移除群成员。
     *
     * <p>只有群主可以执行移除操作；群主自身不可被移出。成员记录采用软删除，
     * 同时清理该成员的读扩散游标和收件箱，避免残留未读数据。</p>
     *
     * @param groupId    群 ID
     * @param userId     被移除的用户 ID
     * @param operatorId 当前操作人 ID，必须是群主
     */
    @Transactional
    public void removeMember(long groupId, long userId, long operatorId) {
        Group group = getGroup(groupId);
        if (group == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "群不存在");
        }
        assertNotServiceCustomer(group, operatorId);
        if (group.getOwnerId() != operatorId) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅群主可移除成员");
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

    /**
     * 解散群组。
     *
     * <p>只有群主可以解散群组。解散时按依赖顺序清理收件箱、群游标、成员、
     * 序列号、会话和群记录，避免留下无法访问的孤儿数据。</p>
     *
     * @param groupId    群 ID
     * @param operatorId 当前操作人 ID，必须是群主
     */
    @Transactional
    public void dissolveGroup(long groupId, long operatorId) {
        Group group = getGroup(groupId);
        if (group == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "群不存在");
        }
        assertNotServiceCustomer(group, operatorId);
        if (group.getOwnerId() != operatorId) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅群主可解散群组");
        }
        String conversationId = ConversationIds.group(groupId);
        jdbcTemplate.update("DELETE FROM im_user_inbox WHERE conversation_id = ?", conversationId);
        jdbcTemplate.update("DELETE FROM im_group_cursor WHERE group_id = ?", groupId);
        jdbcTemplate.update("DELETE FROM im_group_member WHERE group_id = ?", groupId);
        jdbcTemplate.update("DELETE FROM im_sequence WHERE conversation_id = ?", conversationId);
        jdbcTemplate.update("DELETE FROM im_conversation WHERE id = ?", conversationId);
        jdbcTemplate.update("DELETE FROM im_group WHERE id = ?", groupId);
    }

    /**
     * 客服群的客户即使持有合法身份，也不能执行加人、移人或解散等管理操作。
     */
    private void assertNotServiceCustomer(Group group, long userId) {
        if (group != null && "SERVICE".equalsIgnoreCase(group.getGroupType())
                && group.getCustomerUserId() != null
                && group.getCustomerUserId().longValue() == userId) {
            throw new BizException(ErrorCode.FORBIDDEN, "客户无权执行群管理操作");
        }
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
                "SELECT id, name, description, owner_id, member_count, fanout_mode, fanout_threshold, " +
                        "group_type, tenant_id, customer_user_id, biz_type, biz_key, service_status, bot_user_id, closed_at " +
                        "FROM im_group ORDER BY id",
                GROUP_MAPPER);
    }

    public Group getGroup(long groupId) {
        List<Group> groups = jdbcTemplate.query(
                "SELECT id, name, description, owner_id, member_count, fanout_mode, fanout_threshold, " +
                        "group_type, tenant_id, customer_user_id, biz_type, biz_key, service_status, bot_user_id, closed_at " +
                        "FROM im_group WHERE id = ?",
                GROUP_MAPPER, groupId);
        return groups.isEmpty() ? null : groups.get(0);
    }

    public List<Group> groupsOfUser(long userId) {
        return jdbcTemplate.query(
                "SELECT g.id, g.name, g.description, g.owner_id, g.member_count, g.fanout_mode, g.fanout_threshold, " +
                        "g.group_type, g.tenant_id, g.customer_user_id, g.biz_type, g.biz_key, g.service_status, g.bot_user_id, g.closed_at " +
                        "FROM im_group g JOIN im_group_member m ON m.group_id = g.id " +
                        "WHERE m.user_id = ? AND m.status = 1 ORDER BY g.id",
                GROUP_MAPPER, userId);
    }

    /**
     * 关闭服务会话：保留群与历史，仅标记生命周期状态。
     */
    public void closeServiceGroup(long groupId, long operatorId) {
        Group group = getGroup(groupId);
        if (group == null || !"SERVICE".equalsIgnoreCase(group.getGroupType())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "不是客服服务群");
        }
        if (operatorId > 0 && !isMember(groupId, operatorId) && operatorId != group.getOwnerId()) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权关闭该会话");
        }
        jdbcTemplate.update(
                "UPDATE im_group SET service_status = 'CLOSED', closed_at = ? WHERE id = ?",
                Timestamp.from(Instant.now()), groupId);
    }

    /**
     * 为服务群分配客服；已存在成员时幂等。
     */
    public void assignServiceAgent(long groupId, long agentId, long operatorId) {
        Group group = getGroup(groupId);
        if (group == null || !"SERVICE".equalsIgnoreCase(group.getGroupType())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "不是客服服务群");
        }
        if (operatorId > 0 && !isMember(groupId, operatorId) && operatorId != group.getOwnerId()) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作该会话");
        }
        ensureServiceMember(groupId, agentId, 0);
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
