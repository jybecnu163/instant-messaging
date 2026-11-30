package com.example.im;

import com.example.im.auth.AuthService;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 重启/多端一致性：去重、token 与会话位点均落库。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
class ConsistencyTest {

    @Autowired
    private MessageService messageService;

    @Autowired
    private AuthService authService;

    @Autowired
    private com.example.im.conversation.ConversationService conversationService;

    @Test
    void tokenIsPersistedAndResolvable() {
        String token = authService.login("alice");
        assertNotNull(authService.resolveSession(token));
        assertEquals(1L, authService.resolve(token));
        authService.logout(token);
        assertEquals(null, authService.resolveSession(token));
    }

    @Test
    void duplicateClientMessageIdReturnsSameResponse() {
        String clientMsgId = UUID.randomUUID().toString();
        ChatMessage message = new ChatMessage();
        message.setMsgId(clientMsgId);
        message.setConversationType(1);
        message.setToUserId(2L);
        message.setMsgType(MsgType.TEXT);
        message.setContent("幂等测试");
        SendMessageResp first = messageService.send(1L, message);
        SendMessageResp second = messageService.send(1L, message);
        assertEquals(first.getMsgId(), second.getMsgId());
        assertEquals(first.getSeq(), second.getSeq());
    }

    @Test
    void pullCursorPersistsAcrossDevices() {
        long sender = 9001L;
        long receiver = 9002L;
        ChatMessage message = new ChatMessage();
        message.setMsgId(UUID.randomUUID().toString());
        message.setConversationType(1);
        message.setToUserId(receiver);
        message.setMsgType(MsgType.TEXT);
        message.setContent("位点测试");
        messageService.send(sender, message);
        String conversationId = ConversationIds.p2p(sender, receiver);

        assertEquals(1, messageService.pull(sender, conversationId, 0, 100).getMessages().size());
        long cursor = conversationService.cursor(sender, conversationId);
        assertTrue(cursor > 0);
        assertTrue(messageService.pull(sender, conversationId, cursor, 100).getMessages().isEmpty());
    }
}
