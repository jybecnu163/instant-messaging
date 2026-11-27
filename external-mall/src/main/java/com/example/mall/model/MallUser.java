package com.example.mall.model;

/**
 * 外部商城用户：externalUserId 为商城侧身份，imUserId 为 IM 侧映射用户 ID。
 */
public class MallUser {

    private final String username;
    private final String nickname;
    private final long imUserId;

    public MallUser(String username, String nickname, long imUserId) {
        this.username = username;
        this.nickname = nickname;
        this.imUserId = imUserId;
    }

    public String getUsername() {
        return username;
    }

    public String getNickname() {
        return nickname;
    }

    public long getImUserId() {
        return imUserId;
    }
}
