package com.example.im;

import com.example.im.ai.AiClient;
import com.example.im.ai.AiReplyListener;
import com.example.im.common.ConversationIds;
import com.example.im.message.AiReplyEvent;
import com.example.im.message.MessageService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.example.im.protocol.PullMessageResp;
import com.example.im.protocol.SendMessageResp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
@Import(AiReplyTest.TestAiConfig.class)
class AiReplyTest {

    @Autowired
    private MessageService messageService;

    @Autowired
    private AiReplyListener aiReplyListener;

    @Test
    void repliesToPrivateChatWithLlama() {
        ChatMessage message = new ChatMessage();
        message.setMsgId("ai-p2p-test-1");
        message.setConversationType(1);
        message.setToUserId(21L);
        message.setMsgType(MsgType.TEXT);
        message.setContent("你好 llama");

        SendMessageResp response = messageService.send(1L, message);
        aiReplyListener.process(new AiReplyEvent(
                1L, message.getMsgId(), response.getMsgId(), 1, null, 21L,
                message.getContent(), message.getExtra()));

        PullMessageResp pulled = messageService.pull(1L, ConversationIds.p2p(1, 21), 0, 100);
        assertTrue(pulled.getMessages().stream().anyMatch(m ->
                m.getFromUserId() == 21L && "fake-llama".equals(m.getContent())));
    }

    @Test
    void repliesWhenMentionedInGroup() {
        long groupId = 1009L;
        ChatMessage message = new ChatMessage();
        message.setMsgId("ai-group-mention-test-1");
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent("@qwen 看一下这段设计");
        message.setExtra(Map.of("clientMsgId", message.getMsgId(), "mentions", List.of(22L)));

        SendMessageResp response = messageService.send(1L, message);
        aiReplyListener.process(new AiReplyEvent(
                1L, message.getMsgId(), response.getMsgId(), 2, groupId, 0L,
                message.getContent(), message.getExtra()));

        PullMessageResp pulled = messageService.pull(1L, ConversationIds.group(groupId), 0, 1000);
        assertTrue(pulled.getMessages().stream().anyMatch(m ->
                m.getFromUserId() == 22L && "fake-qwen".equals(m.getContent())));
    }

    @Test
    void repliesWithBothModelsWhenMentionAllInGroup() {
        long groupId = 1009L;
        ChatMessage message = new ChatMessage();
        message.setMsgId("ai-group-all-test-1");
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent("@全体成员 请同步进度");
        message.setExtra(Map.of("clientMsgId", message.getMsgId(), "mentionAll", true));

        SendMessageResp response = messageService.send(1L, message);
        aiReplyListener.process(new AiReplyEvent(
                1L, message.getMsgId(), response.getMsgId(), 2, groupId, 0L,
                message.getContent(), message.getExtra()));

        PullMessageResp pulled = messageService.pull(1L, ConversationIds.group(groupId), 0, 1000);
        assertTrue(pulled.getMessages().stream().anyMatch(m ->
                m.getFromUserId() == 21L && "fake-llama".equals(m.getContent())));
        assertTrue(pulled.getMessages().stream().anyMatch(m ->
                m.getFromUserId() == 22L && "fake-qwen".equals(m.getContent())));
    }

    @TestConfiguration
    static class TestAiConfig {
        @Bean
        @Primary
        AiClient aiClient() {
            return (role, prompt) -> "fake-" + role;
        }
    }
}
