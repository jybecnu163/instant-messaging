package com.example.im.push;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

@Primary
@Component
public class NoopPushService implements PushService {

    private static final Logger log = LoggerFactory.getLogger(NoopPushService.class);

    @Override
    public void sendOfflinePush(long userId, String title, String content) {
        log.info("离线推送占位: userId={}, title={}, content={}", userId, title, content);
    }
}
