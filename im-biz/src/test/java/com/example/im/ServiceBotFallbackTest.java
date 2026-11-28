package com.example.im;

import com.example.im.ai.AiClient;
import com.example.im.ai.AiReplyListener;
import com.example.im.common.ConversationIds;
import com.example.im.cs.AgentPresenceService;
import com.example.im.group.GroupService;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 客服群机器人兜底回复测试。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
@Import(ServiceBotFallbackTest.TestAiConfig.class)
class ServiceBotFallbackTest {

    @Autowired
    private GroupService groupService;

    @Autowired
    private MessageService messageService;

    @Autowired
    private AiReplyListener aiReplyListener;

    @MockBean
    private AgentPresenceService agentPresenceService;

    @Test
    void repliesToCustomerWhenNoAgentOnline() {
        long groupId = createServiceGroup("no-agent", 21L);
        when(agentPresenceService.hasOnlineAgent(anyString())).thenReturn(false);

        SendMessageResp response = sendCustomerMessage(groupId, "bot-fallback-msg-1");
        aiReplyListener.process(event(groupId, response));

        PullMessageResp pulled = messageService.pull(2L, ConversationIds.group(groupId), 0, 1000);
        assertTrue(pulled.getMessages().stream().anyMatch(m ->
                m.getFromUserId() == 21L && "fake-llama".equals(m.getContent())));
    }

    @Test
    void doesNotReplyWhenAgentOnline() {
        long groupId = createServiceGroup("agent-online", 21L);
        groupService.ensureServiceMember(groupId, 31L, 0);
        when(agentPresenceService.isOnline(31L)).thenReturn(true);

        SendMessageResp response = sendCustomerMessage(groupId, "bot-fallback-msg-2");
        aiReplyListener.process(event(groupId, response));

        PullMessageResp pulled = messageService.pull(2L, ConversationIds.group(groupId), 0, 1000);
        assertTrue(pulled.getMessages().stream().noneMatch(m -> m.getFromUserId() == 21L));
    }

    private long createServiceGroup(String bizKey, long botUserId) {
        long groupId = groupService.createServiceGroup(1L, "客服群-" + bizKey, "", 2,
                "mall", 2L, "PRODUCT", bizKey, botUserId);
        groupService.ensureServiceMember(groupId, 2L, 0);
        groupService.ensureServiceMember(groupId, botUserId, 0);
        return groupId;
    }

    private SendMessageResp sendCustomerMessage(long groupId, String msgId) {
        ChatMessage message = new ChatMessage();
        message.setMsgId(msgId);
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent("我要咨询商品");
        return messageService.send(2L, message);
    }

    private AiReplyEvent event(long groupId, SendMessageResp response) {
        return new AiReplyEvent(2L, response.getClientMsgId(), response.getMsgId(),
                2, groupId, 0L, "我要咨询商品", null);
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
