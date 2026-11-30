package com.example.im;

import com.example.im.message.MessageService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.example.im.push.PushService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 离线成员触发离线推送。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
@Import(OfflinePushTest.FakePushConfig.class)
class OfflinePushTest {

    @Autowired
    private MessageService messageService;

    @BeforeEach
    void clear() {
        FakePushConfig.calls.clear();
    }

    @Test
    void offlineRecipientReceivesPush() {
        ChatMessage message = new ChatMessage();
        message.setMsgId(UUID.randomUUID().toString());
        message.setConversationType(1);
        message.setToUserId(2L);
        message.setMsgType(MsgType.TEXT);
        message.setContent("离线推送测试");
        messageService.send(1L, message);

        assertEquals(1, FakePushConfig.calls.size());
        assertEquals(2L, FakePushConfig.calls.get(0).userId());
        assertEquals("离线推送测试", FakePushConfig.calls.get(0).content());
    }

    @Test
    void emptyContentUsesMessageType() {
        ChatMessage message = new ChatMessage();
        message.setMsgId(UUID.randomUUID().toString());
        message.setConversationType(1);
        message.setToUserId(2L);
        message.setMsgType(MsgType.IMAGE);
        messageService.send(1L, message);

        assertTrue(FakePushConfig.calls.get(0).content().contains("IMAGE"));
    }

    @TestConfiguration
    static class FakePushConfig {
        static final List<Call> calls = new ArrayList<>();

        @Bean
        @Primary
        PushService pushService() {
            return (userId, title, content) -> calls.add(new Call(userId, title, content));
        }
    }

    record Call(long userId, String title, String content) {
    }
}
