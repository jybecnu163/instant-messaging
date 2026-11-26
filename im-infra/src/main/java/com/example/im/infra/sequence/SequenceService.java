package com.example.im.infra.sequence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SequenceService {

    private final JdbcTemplate jdbcTemplate;

    public SequenceService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void ensureConversation(String conversationId) {
        jdbcTemplate.update(
                "INSERT INTO im_sequence (conversation_id, next_seq) " +
                        "SELECT ?, 0 WHERE NOT EXISTS " +
                        "(SELECT 1 FROM im_sequence WHERE conversation_id = ?)",
                conversationId, conversationId);
    }

    @Transactional
    public long next(String conversationId) {
        ensureConversation(conversationId);
        jdbcTemplate.update("UPDATE im_sequence SET next_seq = next_seq + 1 WHERE conversation_id = ?", conversationId);
        Long value = jdbcTemplate.queryForObject(
                "SELECT next_seq FROM im_sequence WHERE conversation_id = ?", Long.class, conversationId);
        return value == null ? 0L : value;
    }

    public long current(String conversationId) {
        ensureConversation(conversationId);
        Long value = jdbcTemplate.queryForObject(
                "SELECT next_seq FROM im_sequence WHERE conversation_id = ?", Long.class, conversationId);
        return value == null ? 0L : value;
    }
}
