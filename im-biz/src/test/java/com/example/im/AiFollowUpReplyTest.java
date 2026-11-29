package com.example.im;

import com.example.im.ai.AiClient;
import com.example.im.ai.AiReplyListener;
import com.example.im.common.ConversationIds;
import com.example.im.cs.CsProperties;
import com.example.im.cs.ServiceGroupService;
import com.example.im.cs.TicketClaims;
import com.example.im.message.AiReplyEvent;
import com.example.im.message.MessageService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.example.im.protocol.SendMessageResp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 售前机器人答案携带追问建议、转人工话术不携带建议。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
@Import(AiFollowUpReplyTest.FollowUpAiConfig.class)
class AiFollowUpReplyTest {

    private static final String ANSWER =
            "这是售前答案\n---FOLLOWUPS---\n有优惠活动吗？\n支持七天无理由吗？\n多久发货？";

    @Autowired
    private MessageService messageService;

    @Autowired
    private AiReplyListener aiReplyListener;

    @Autowired
    private ServiceGroupService serviceGroupService;

    @Autowired
    private CsProperties csProperties;

    @Test
    void serviceBotAnswerCarriesSuggestions() {
        long botUserId = csProperties.getPreSaleBotUserId();
        long groupId = openGroup("followup-answer", "PRODUCT", botUserId);

        trigger(groupId, "咨询商品价格", botUserId);

        assertTrue(FollowUpAiConfig.LAST_SYSTEM_PROMPT.contains("---FOLLOWUPS---"));
        ChatMessage botReply = pull(groupId).stream()
                .filter(m -> m.getFromUserId() == botUserId && "这是售前答案".equals(m.getContent()))
                .findFirst().orElseThrow();
        assertTrue(botReply.getExtra() != null && botReply.getExtra().containsKey("suggestions"));
        @SuppressWarnings("unchecked")
        List<String> suggestions = (List<String>) botReply.getExtra().get("suggestions");
        assertEquals(List.of("有优惠活动吗？", "支持七天无理由吗？", "多久发货？"), suggestions);
    }

    @Test
    void handoffReplyDoesNotCarrySuggestions() {
        long botUserId = csProperties.getPreSaleBotUserId();
        long groupId = openGroup("followup-handoff", "PRODUCT", botUserId);

        trigger(groupId, "转人工", botUserId);

        List<ChatMessage> messages = pull(groupId);
        ChatMessage last = messages.get(messages.size() - 1);
        assertTrue(last.getFromUserId() == botUserId);
        assertTrue(last.getContent().contains("抱歉") || last.getContent().contains("已为您转接人工客服"));
        assertFalse(last.getExtra() != null && last.getExtra().containsKey("suggestions"));
    }

    private long openGroup(String bizKey, String bizType, long botUserId) {
        TicketClaims claims = new TicketClaims();
        claims.setTenantId("mall");
        claims.setExternalUserId("ext-followup");
        claims.setImUserId(2L);
        claims.setUsername("customer2");
        claims.setNickname("测试客户");
        claims.setRole("CUSTOMER");
        claims.setBizType(bizType);
        claims.setBizKey(bizKey);
        claims.setDisplayName("建议测试");
        claims.setNonce(bizKey);
        return serviceGroupService.open(claims, null, botUserId).getGroupId();
    }

    private void trigger(long groupId, String content, long botUserId) {
        ChatMessage message = new ChatMessage();
        message.setMsgId("followup-trigger-" + UUID.randomUUID());
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent(content);
        SendMessageResp response = messageService.send(2L, message);
        aiReplyListener.process(new AiReplyEvent(
                2L, message.getMsgId(), response.getMsgId(), 2, groupId, 0L,
                content, message.getExtra()));
    }

    private List<ChatMessage> pull(long groupId) {
        return messageService.pull(2L, ConversationIds.group(groupId), 0, 1000).getMessages();
    }

    @TestConfiguration
    static class FollowUpAiConfig {
        static volatile String LAST_SYSTEM_PROMPT;

        @Bean
        @Primary
        AiClient aiClient() {
            return new AiClient() {
                @Override
                public String chat(String role, String prompt) {
                    return ANSWER;
                }

                @Override
                public String chat(String role, String systemPrompt, String prompt) {
                    LAST_SYSTEM_PROMPT = systemPrompt;
                    return ANSWER;
                }
            };
        }
    }
}
