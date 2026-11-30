package com.example.im;

import com.example.im.common.BizException;
import com.example.im.message.MessageService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.example.im.protocol.SendMessageResp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 消息撤回与编辑：仅发送者可操作，内容就地更新。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
class MessageRecallEditTest {

    @Autowired
    private MessageService messageService;

    @Test
    void senderCanRecallAndEdit() {
        String msgId = sendMessage();

        messageService.edit(1L, msgId, "编辑后的内容");
        assertTrue(contentOf(msgId).contains("编辑后的内容"));

        messageService.recall(1L, msgId);
        assertEquals("消息已撤回", contentOf(msgId));
    }

    @Test
    void otherUserCannotRecall() {
        String msgId = sendMessage();
        assertThrows(BizException.class, () -> messageService.recall(2L, msgId));
    }

    private String sendMessage() {
        ChatMessage message = new ChatMessage();
        message.setMsgId(UUID.randomUUID().toString());
        message.setConversationType(1);
        message.setToUserId(2L);
        message.setMsgType(MsgType.TEXT);
        message.setContent("原始内容 " + UUID.randomUUID());
        SendMessageResp response = messageService.send(1L, message);
        return response.getMsgId();
    }

    private String contentOf(String msgId) {
        return messageService.pull(1L, com.example.im.common.ConversationIds.p2p(1L, 2L), 0, 100)
                .getMessages().stream()
                .filter(m -> m.getMsgId().equals(msgId))
                .findFirst().orElseThrow().getContent();
    }
}
