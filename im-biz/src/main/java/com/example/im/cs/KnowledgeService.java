package com.example.im.cs;

import com.example.im.common.IdGenerator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * 客服知识库：本地 LIKE 检索，后续可替换为向量检索。
 */
@Service
public class KnowledgeService {

    private final JdbcTemplate jdbcTemplate;
    private final IdGenerator idGenerator = IdGenerator.defaultGenerator();

    public KnowledgeService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long save(String tenantId, String title, String content) {
        long id = idGenerator.nextId();
        jdbcTemplate.update(
                "INSERT INTO im_cs_knowledge (id, tenant_id, title, content, enabled, created_at) " +
                        "VALUES (?, ?, ?, ?, 1, ?)",
                id, tenantId, title, content, Timestamp.from(Instant.now()));
        return id;
    }

    public List<Knowledge> list(String tenantId) {
        return jdbcTemplate.query(
                "SELECT id, title, content, enabled FROM im_cs_knowledge WHERE tenant_id = ? " +
                        "ORDER BY created_at DESC LIMIT 200",
                (rs, rowNum) -> new Knowledge(rs.getLong("id"), rs.getString("title"),
                        rs.getString("content"), rs.getInt("enabled") == 1),
                tenantId);
    }

    /**
     * 简单关键词命中：标题或内容包含查询词（或查询词拆词后的任一片段）。
     */
    public List<Knowledge> search(String tenantId, String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String[] tokens = query.trim().split("[\\s，。？！、,，]+");
        List<Object> params = new java.util.ArrayList<>();
        params.add(tenantId);
        StringBuilder where = new StringBuilder();
        for (String token : tokens) {
            if (token.length() < 2) {
                continue;
            }
            String keyword = token.length() > 40 ? token.substring(0, 40) : token;
            String pattern = "%" + keyword + "%";
            where.append(where.length() == 0 ? " AND (" : " OR ");
            where.append("title LIKE ? OR content LIKE ?");
            params.add(pattern);
            params.add(pattern);
        }
        if (where.length() == 0) {
            return List.of();
        }
        where.append(')');
        params.add(Math.max(1, Math.min(limit, 10)));
        return jdbcTemplate.query(
                "SELECT id, title, content FROM im_cs_knowledge " +
                        "WHERE tenant_id = ? AND enabled = 1 " + where +
                        " ORDER BY id DESC LIMIT ?",
                (rs, rowNum) -> new Knowledge(rs.getLong("id"), rs.getString("title"),
                        rs.getString("content"), true),
                params.toArray());
    }

    public record Knowledge(long id, String title, String content, boolean enabled) {
    }
}
