package com.example.im.cs;

import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import com.example.im.common.IdGenerator;
import com.example.im.group.Group;
import com.example.im.group.GroupService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * 客服满意度评价：每个服务群一条，客户提交。
 */
@Service
public class RatingService {

    private final JdbcTemplate jdbcTemplate;
    private final GroupService groupService;
    private final IdGenerator idGenerator = IdGenerator.defaultGenerator();

    public RatingService(JdbcTemplate jdbcTemplate, GroupService groupService) {
        this.jdbcTemplate = jdbcTemplate;
        this.groupService = groupService;
    }

    @Transactional
    public void rate(long groupId, long customerUserId, int score, String comment) {
        Group group = groupService.getGroup(groupId);
        if (group == null || !"SERVICE".equalsIgnoreCase(group.getGroupType())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "不是客服服务群");
        }
        if (group.getCustomerUserId() == null || group.getCustomerUserId() != customerUserId) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有客户本人可评价");
        }
        if (score < 1 || score > 5) {
            throw new BizException(ErrorCode.PARAM_ERROR, "评分必须在 1-5 之间");
        }
        try {
            jdbcTemplate.update(
                    "INSERT INTO im_cs_rating (id, group_id, customer_user_id, score, comment, created_at) " +
                            "VALUES (?, ?, ?, ?, ?, ?)",
                    idGenerator.nextId(), groupId, customerUserId, score, comment,
                    Timestamp.from(Instant.now()));
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.CONFLICT, "该会话已评价");
        }
    }
}
