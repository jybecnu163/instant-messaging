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
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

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

    @Autowired
    private JdbcTemplate jdbcTemplate;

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

        String conversationId = ConversationIds.group(groupId);
        assertEquals(1L, findConversation(2L, conversationId).getUnread());

        messageService.ack(2L, response.getMsgId(), 2);
        assertEquals(0L, findConversation(2L, conversationId).getUnread());
    }

    @Test
    void mentionInReadDiffusionGroupWritesInboxForMentionedUser() {
        long groupId = groupService.createGroup(1L, "@提醒测试群", 1);
        groupService.joinGroup(groupId, 2L);
        groupService.joinGroup(groupId, 3L);

        ChatMessage message = new ChatMessage();
        message.setMsgId("mention-test-1");
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent("@Bob 看一下");
        message.setExtra(Map.of("clientMsgId", "mention-test-1", "mentions", List.of(2L)));

        SendMessageResp response = messageService.send(1L, message);

        Integer bobInboxRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_user_inbox WHERE user_id = 2 AND msg_id = ?",
                Integer.class, Long.parseLong(response.getMsgId()));
        Integer carolInboxRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM im_user_inbox WHERE user_id = 3 AND msg_id = ?",
                Integer.class, Long.parseLong(response.getMsgId()));
        assertEquals(1, bobInboxRows);
        assertEquals(0, carolInboxRows);
    }

    private Conversation findConversation(long userId, String conversationId) {
        return conversationService.list(userId).stream()
                .filter(c -> conversationId.equals(c.getId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("未找到会话 " + conversationId));
    }
}
