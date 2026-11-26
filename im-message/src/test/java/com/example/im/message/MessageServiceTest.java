package com.example.im.message;

import com.example.im.common.ConversationIds;
import com.example.im.conversation.Conversation;
import com.example.im.conversation.ConversationService;
import com.example.im.group.GroupService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.example.im.protocol.PullMessageResp;
import com.example.im.protocol.SendMessageResp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@SpringBootTest(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema.sql",
        "spring.sql.init.data-locations=classpath:data.sql"
})
class MessageServiceTest {

    @Autowired
    private MessageService messageService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private ConversationService conversationService;

    @Test
    void sendsSingleChatMessage() {
        ChatMessage message = new ChatMessage();
        message.setMsgId("p2p-test-1");
        message.setConversationType(1);
        message.setToUserId(2L);
        message.setMsgType(MsgType.TEXT);
        message.setContent("hello bob");

        SendMessageResp response = messageService.send(1L, message);
        assertEquals(1L, response.getSeq());

        PullMessageResp pulled = messageService.pull(2L, ConversationIds.p2p(1, 2), 0, 100);
        assertFalse(pulled.getMessages().isEmpty());
        assertEquals("hello bob", pulled.getMessages().get(0).getContent());
    }

    @Test
    void sendsGroupMessageWithWriteDiffusion() {
        long groupId = groupService.createGroup(1L, "测试群", 200);
        groupService.joinGroup(groupId, 2L);

        ChatMessage message = new ChatMessage();
        message.setMsgId("group-test-1");
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent("hello group");

        messageService.send(1L, message);

        PullMessageResp pulled = messageService.pull(2L, ConversationIds.group(groupId), 0, 100);
        assertFalse(pulled.getMessages().isEmpty());
        assertEquals("hello group", pulled.getMessages().get(0).getContent());
    }

    @Test
    void sendsGroupMessageWithReadDiffusion() {
        long groupId = groupService.createGroup(1L, "大群", 1);
        groupService.joinGroup(groupId, 2L);
        groupService.joinGroup(groupId, 3L);

        ChatMessage message = new ChatMessage();
        message.setMsgId("group-read-test-1");
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent("hello large group");

        messageService.send(1L, message);

        PullMessageResp pulled = messageService.pull(3L, ConversationIds.group(groupId), 0, 100);
        assertFalse(pulled.getMessages().isEmpty());
        assertEquals("hello large group", pulled.getMessages().get(0).getContent());
    }

    @Test
    void groupUnreadClearsAfterReadAck() {
        long groupId = groupService.createGroup(1L, "未读测试群", 1);
        groupService.joinGroup(groupId, 2L);

        ChatMessage message = new ChatMessage();
        message.setMsgId("group-unread-test-1");
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent("unread message");

        SendMessageResp response = messageService.send(1L, message);
        assertEquals("group-unread-test-1", response.getClientMsgId());

        List<Conversation> conversations = conversationService.list(2L);
        assertFalse(conversations.isEmpty());
        assertEquals(1L, conversations.get(0).getUnread());

        messageService.ack(2L, response.getMsgId(), 2);
        assertEquals(0L, conversationService.list(2L).get(0).getUnread());
    }
}
