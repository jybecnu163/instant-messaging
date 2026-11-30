package com.example.im.protocol;

/**
 * 踢用户下线的出口，由网关实现。
 */
public interface SessionKicker {

    /**
     * @return 被断开的连接数
     */
    int kick(long userId);
}
