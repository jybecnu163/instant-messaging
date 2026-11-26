package com.example.im.message;

import com.example.im.protocol.SendMessageResp;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class DedupeService {

    private final Map<String, SendMessageResp> cache = new ConcurrentHashMap<>();

    public SendMessageResp get(long userId, String clientMsgId) {
        return cache.get(key(userId, clientMsgId));
    }

    public void remember(long userId, String clientMsgId, SendMessageResp response) {
        cache.put(key(userId, clientMsgId), response);
    }

    private String key(long userId, String clientMsgId) {
        return userId + ":" + clientMsgId;
    }
}
