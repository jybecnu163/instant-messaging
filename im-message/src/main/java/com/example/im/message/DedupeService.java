package com.example.im.message;

import com.example.im.protocol.SendMessageResp;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * 消息去重服务：按 userId + clientMsgId 持久化发送回执，服务重启后仍可幂等重发。
 */
@Service
public class DedupeService {

    private final JdbcTemplate jdbcTemplate;

    public DedupeService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public SendMessageResp get(long userId, String clientMsgId) {
        List<SendMessageResp> rows = jdbcTemplate.query(
                "SELECT client_msg_id, msg_id, seq, created_at FROM im_message_dedupe " +
                        "WHERE user_id = ? AND client_msg_id = ?",
                (rs, rowNum) -> new SendMessageResp(
                        rs.getString("client_msg_id"), rs.getString("msg_id"),
                        rs.getLong("seq"), rs.getTimestamp("created_at").getTime()),
                userId, clientMsgId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void remember(long userId, String clientMsgId, SendMessageResp response) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO im_message_dedupe (user_id, client_msg_id, msg_id, seq, created_at) " +
                            "VALUES (?, ?, ?, ?, ?)",
                    userId, clientMsgId, response.getMsgId(), response.getSeq(),
                    Timestamp.from(Instant.now()));
        } catch (DuplicateKeyException ignored) {
            // 幂等：同一客户端消息 ID 只记录一次
        }
    }
}
