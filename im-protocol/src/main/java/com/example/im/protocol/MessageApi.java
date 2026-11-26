package com.example.im.protocol;

public interface MessageApi {

    SendMessageResp send(long userId, ChatMessage message);

    PullMessageResp pull(long userId, String conversationId, long lastSeq, int limit);

    void ack(long userId, String msgId, int ackType);
}
