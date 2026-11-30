package com.example.im.search;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 基于数据库的消息搜索：消息表是唯一数据源，索引器保留占位接口供后续 ES 替换。
 */
@Service
public class MessageSearchService {

    private static final String SQL = """
            SELECT m.id, m.conversation_id, m.sender_id, m.content, m.created_at
            FROM im_message m
            WHERE m.content LIKE ?
              AND (? IS NULL OR ? = '' OR m.conversation_id = ?)
              AND (
                (SUBSTRING(m.conversation_id, 1, 2) = 'G_' AND EXISTS (
                    SELECT 1 FROM im_group_member gm
                    WHERE gm.group_id = CAST(SUBSTRING(m.conversation_id, 3) AS BIGINT)
                      AND gm.user_id = ? AND gm.status = 1))
                OR (SUBSTRING(m.conversation_id, 1, 2) <> 'G_' AND EXISTS (
                    SELECT 1 FROM im_user_inbox i WHERE i.msg_id = m.id AND i.user_id = ?))
              )
            ORDER BY m.seq DESC
            LIMIT ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public MessageSearchService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<SearchHit> search(long userId, String keyword, String conversationId, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        int size = Math.max(1, Math.min(limit, 200));
        String pattern = "%" + keyword.trim() + "%";
        return jdbcTemplate.query(SQL,
                (rs, rowNum) -> new SearchHit(
                        rs.getLong("id"),
                        rs.getString("conversation_id"),
                        rs.getLong("sender_id"),
                        rs.getString("content"),
                        rs.getTimestamp("created_at").toLocalDateTime()),
                pattern, conversationId, conversationId, conversationId, userId, userId, size);
    }

    public record SearchHit(long msgId, String conversationId, long senderId,
                            String content, java.time.LocalDateTime createdAt) {
    }
}
