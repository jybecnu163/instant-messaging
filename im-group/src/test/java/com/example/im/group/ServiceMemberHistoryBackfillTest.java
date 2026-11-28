package com.example.im.group;

import com.example.im.common.ConversationIds;
import com.example.im.infra.sequence.SequenceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 新进客服的历史消息回填：写扩散收件箱、幂等、上限与普通群隔离。
 */
@JdbcTest
@Import({GroupService.class, SequenceService.class, FanoutModeResolver.class})
@Sql(scripts = "classpath:schema.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ServiceMemberHistoryBackfillTest {

    @SpringBootConfiguration
    static class TestConfig {
    }

    @Autowired
    private GroupService groupService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void newServiceMemberReceivesRecentHistory() {
        long groupId = createServiceGroup("sku-backfill-basic");
        String conversationId = ConversationIds.group(groupId);
        insertMessage(conversationId, 1, "客户：商品还在吗");
        insertMessage(conversationId, 2, "机器人：在的");
        insertMessage(conversationId, 3, "客户：能优惠吗");

        groupService.ensureServiceMember(groupId, 31L, 0);

        List<Long> msgIds = jdbcTemplate.queryForList(
                "SELECT msg_id FROM im_user_inbox WHERE user_id = ? AND conversation_id = ? ORDER BY seq",
                Long.class, 31L, conversationId);
        assertEquals(3, msgIds.size());
        assertEquals(3, unreadCount(31L));
        assertTrue(groupService.isMember(groupId, 31L));
    }

    @Test
    void repeatedEnsureDoesNotDuplicateHistory() {
        long groupId = createServiceGroup("sku-backfill-repeat");
        String conversationId = ConversationIds.group(groupId);
        insertMessage(conversationId, 1, "历史消息");

        groupService.ensureServiceMember(groupId, 31L, 0);
        groupService.ensureServiceMember(groupId, 31L, 0);

        assertEquals(1, inboxCount(31L, conversationId));
    }

    @Test
    void restoredMemberReceivesHistoryAgain() {
        long groupId = createServiceGroup("sku-backfill-restore");
        String conversationId = ConversationIds.group(groupId);
        insertMessage(conversationId, 1, "历史消息");

        groupService.ensureServiceMember(groupId, 31L, 0);
        groupService.removeMember(groupId, 31L, 1L);
        assertEquals(0, inboxCount(31L, conversationId));
        groupService.ensureServiceMember(groupId, 31L, 0);

        assertEquals(1, inboxCount(31L, conversationId));
    }

    @Test
    void backfillIsLimitedToLatest200Messages() {
        long groupId = createServiceGroup("sku-backfill-limit");
        String conversationId = ConversationIds.group(groupId);
        for (int seq = 1; seq <= 205; seq++) {
            insertMessage(conversationId, seq, "消息" + seq);
        }

        groupService.ensureServiceMember(groupId, 31L, 0);

        assertEquals(200, inboxCount(31L, conversationId));
        Long minSeq = jdbcTemplate.queryForObject(
                "SELECT MIN(seq) FROM im_user_inbox WHERE user_id = ? AND conversation_id = ?",
                Long.class, 31L, conversationId);
        assertEquals(6L, minSeq);
    }

    @Test
    void normalGroupDoesNotBackfillHistory() {
        long groupId = groupService.createGroup(1L, "普通群", 200);
        String conversationId = ConversationIds.group(groupId);
        insertMessage(conversationId, 1, "普通群消息");

        groupService.ensureServiceMember(groupId, 31L, 0);

        assertEquals(0, inboxCount(31L, conversationId));
    }

    private long createServiceGroup(String bizKey) {
        return groupService.createServiceGroup(1L, "客服群", "", 200,
                "mall", 2L, "PRODUCT", bizKey, 21L);
    }

    private void insertMessage(String conversationId, long seq, String content) {
        jdbcTemplate.update(
                "INSERT INTO im_message (id, conversation_id, seq, sender_id, msg_type, content, created_at) " +
                        "VALUES (?, ?, ?, ?, 'TEXT', ?, ?)",
                seq, conversationId, seq, 2L, content, Timestamp.from(Instant.now()));
    }

    private int inboxCount(long userId, String conversationId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_user_inbox WHERE user_id = ? AND conversation_id = ?",
                Integer.class, userId, conversationId);
        return count == null ? 0 : count;
    }

    private int unreadCount(long userId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_user_inbox WHERE user_id = ? AND is_read = 0",
                Integer.class, userId);
        return count == null ? 0 : count;
    }
}
