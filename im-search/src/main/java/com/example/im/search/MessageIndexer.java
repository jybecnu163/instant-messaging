package com.example.im.search;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class MessageIndexer {

    private static final Logger log = LoggerFactory.getLogger(MessageIndexer.class);

    public void index(long msgId, String content) {
        log.debug("消息索引占位: msgId={}, content={}", msgId, content);
    }
}
