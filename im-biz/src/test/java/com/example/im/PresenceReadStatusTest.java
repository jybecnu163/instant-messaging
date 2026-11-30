package com.example.im;

import com.example.im.common.ConversationIds;
import com.example.im.message.MessageService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.example.im.protocol.SendMessageResp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 已读人数统计；在线状态由 PresenceController 提供。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
class PresenceReadStatusTest {

    @Autowired
    private MessageService messageService;

    @Test
    void readCountIncreasesAfterAck() {
        ChatMessage message = new ChatMessage();
        message.setMsgId(UUID.randomUUID().toString());
        message.setConversationType(1);
        message.setToUserId(2L);
        message.setMsgType(MsgType.TEXT);
        message.setContent("已读测试");
        SendMessageResp response = messageService.send(1L, message);
        String conversationId = ConversationIds.p2p(1L, 2L);

        assertEquals(0, messageService.readStatus(1L, conversationId).getOrDefault(response.getMsgId(), 0));

        messageService.ack(2L, response.getMsgId(), 2);

        assertEquals(1, messageService.readStatus(1L, conversationId).getOrDefault(response.getMsgId(), 0));
    }
}
