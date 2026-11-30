package com.example.im.protocol;

import java.util.Collection;
import java.util.Map;

/**
 * 输入中状态下行通知出口，由网关实现。
 */
public interface TypingSink {

    void pushTyping(Collection<Long> userIds, Map<String, Object> payload);
}
