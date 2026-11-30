package com.example.im.protocol;

import java.util.Collection;
import java.util.Map;

/**
 * 消息状态变更（撤回/编辑）下行通知出口，由网关实现。
 */
public interface MessageEventSink {

    void pushUpdate(Collection<Long> userIds, Map<String, Object> payload);
}
