package com.example.im;

import com.example.im.ai.AiClient;
import com.example.im.ai.AiReplyListener;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 售前/售后机器人角色提示词测试：同一 llama 模型、不同 system prompt。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
@Import(AiPersonaTest.PersonaCaptureConfig.class)
class AiPersonaTest {

    @Autowired
    private MessageService messageService;

    @Autowired
    private AiReplyListener aiReplyListener;

    @Autowired
    private ServiceGroupService serviceGroupService;

    @Autowired
    private CsProperties csProperties;

    @Test
    void preSaleAndAfterSaleUseDifferentPersonasWithSameModel() {
        long preGroup = openGroup("persona-pre", "PRODUCT", csProperties.getPreSaleBotUserId());
        long afterGroup = openGroup("persona-after", "ORDER", csProperties.getAfterSaleBotUserId());

        trigger(preGroup, "咨询商品价格", csProperties.getPreSaleBotUserId());
        String preRole = PersonaCaptureConfig.LAST_ROLE;
        String prePrompt = PersonaCaptureConfig.LAST_SYSTEM_PROMPT;

        trigger(afterGroup, "咨询订单物流", csProperties.getAfterSaleBotUserId());
        String afterRole = PersonaCaptureConfig.LAST_ROLE;
        String afterPrompt = PersonaCaptureConfig.LAST_SYSTEM_PROMPT;

        assertEquals("llama", preRole);
        assertEquals("llama", afterRole);
        assertTrue(prePrompt != null && prePrompt.contains("售前客服助手"), "pre: " + prePrompt);
        assertTrue(afterPrompt != null && afterPrompt.contains("售后客服助手"), "after: " + afterPrompt);
    }

    private long openGroup(String bizKey, String bizType, long botUserId) {
        TicketClaims claims = new TicketClaims();
        claims.setTenantId("mall");
        claims.setExternalUserId("ext-persona");
        claims.setImUserId(2L);
        claims.setUsername("customer2");
        claims.setNickname("测试客户");
        claims.setRole("CUSTOMER");
        claims.setBizType(bizType);
        claims.setBizKey(bizKey);
        claims.setDisplayName("角色测试");
        claims.setNonce(bizKey);
        return serviceGroupService.open(claims, null, botUserId).getGroupId();
    }

    private void trigger(long groupId, String content, long botUserId) {
        ChatMessage message = new ChatMessage();
        message.setMsgId("persona-trigger-" + groupId);
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent(content);
        SendMessageResp response = messageService.send(2L, message);
        aiReplyListener.process(new AiReplyEvent(
                2L, message.getMsgId(), response.getMsgId(), 2, groupId, 0L,
                content, message.getExtra()));
    }

    @TestConfiguration
    static class PersonaCaptureConfig {
        static volatile String LAST_ROLE;
        static volatile String LAST_SYSTEM_PROMPT;

        @Bean
        @Primary
        AiClient aiClient() {
            return new AiClient() {
                @Override
                public String chat(String role, String prompt) {
                    return "fake-" + role;
                }

                @Override
                public String chat(String role, String systemPrompt, String prompt) {
                    LAST_ROLE = role;
                    LAST_SYSTEM_PROMPT = systemPrompt;
                    return "fake-" + role;
                }
            };
        }
    }
}
