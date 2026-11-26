package com.example.im.push;

public interface PushService {

    void sendOfflinePush(long userId, String title, String content);
}
