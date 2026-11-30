package com.example.im.user;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class UserService {

    private static final RowMapper<User> USER_MAPPER = (rs, rowNum) -> new User(
            rs.getLong("id"),
            rs.getString("username"),
            rs.getString("nickname"),
            rs.getString("avatar"),
            rs.getString("department"),
            rs.getString("phone"));

    private final JdbcTemplate jdbcTemplate;

    public UserService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<User> list() {
        return jdbcTemplate.query(
                "SELECT id, username, nickname, avatar, " +
                        "COALESCE(department, '未分组') AS department, COALESCE(phone, '') AS phone " +
                        "FROM im_user ORDER BY id", USER_MAPPER);
    }

    /**
     * 启用/禁用用户：status=1 正常，status=0 禁止登录与访问。
     */
    public void setStatus(long id, int status) {
        jdbcTemplate.update("UPDATE im_user SET status = ? WHERE id = ?",
                status == 0 ? 0 : 1, id);
    }

    public User findById(long id) {
        List<User> users = jdbcTemplate.query(
                "SELECT id, username, nickname, avatar, " +
                        "COALESCE(department, '未分组') AS department, COALESCE(phone, '') AS phone " +
                        "FROM im_user WHERE id = ?", USER_MAPPER, id);
        return users.isEmpty() ? null : users.get(0);
    }

    public String nickname(long id) {
        User user = findById(id);
        if (user == null) {
            return String.valueOf(id);
        }
        return user.getNickname() == null || user.getNickname().isEmpty() ? user.getUsername() : user.getNickname();
    }
}
