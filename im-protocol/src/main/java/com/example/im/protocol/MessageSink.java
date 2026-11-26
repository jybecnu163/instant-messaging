package com.example.im.protocol;

public interface MessageSink {

    void push(long userId, ChatMessage message);
}
