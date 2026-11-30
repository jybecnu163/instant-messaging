package com.example.im;

import com.example.im.ai.AiClient;
import com.example.im.ai.AiReplyListener;
import com.example.im.cs.KnowledgeService;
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

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 知识片段与业务卡片进入售前机器人提示词。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
@Import(KnowledgePromptTest.CaptureConfig.class)
class KnowledgePromptTest {

    @Autowired
    private KnowledgeService knowledgeService;

    @Autowired
    private ServiceGroupService serviceGroupService;

    @Autowired
    private MessageService messageService;

    @Autowired
    private AiReplyListener aiReplyListener;

    @Test
    void promptContainsKnowledgeAndCard() {
        String marker = "KB-" + UUID.randomUUID().toString().substring(0, 8);
        knowledgeService.save("mall", marker + "退货政策", "七天无理由退货");
        TicketClaims claims = new TicketClaims();
        claims.setTenantId("mall");
        claims.setExternalUserId("ext-kb");
        claims.setImUserId(2L);
        claims.setUsername("customer2");
        claims.setNickname("测试客户");
        claims.setRole("CUSTOMER");
        claims.setBizType("PRODUCT");
        claims.setBizKey("kb-" + UUID.randomUUID());
        claims.setDisplayName("知识测试商品");
        claims.setCardJson("{\"cardType\":\"PRODUCT\",\"title\":\"商品信息\",\"fields\":[]}");
        claims.setNonce("kb-" + UUID.randomUUID());
        long groupId = serviceGroupService.open(claims, null, 29L).getGroupId();

        ChatMessage message = new ChatMessage();
        message.setMsgId(UUID.randomUUID().toString());
        message.setConversationType(2);
        message.setGroupId(groupId);
        message.setMsgType(MsgType.TEXT);
        message.setContent(marker + " 退货政策是什么");
        SendMessageResp response = messageService.send(2L, message);
        aiReplyListener.process(new AiReplyEvent(
                2L, message.getMsgId(), response.getMsgId(), 2, groupId, 0L,
                message.getContent(), message.getExtra()));

        assertTrue(CaptureConfig.LAST_PROMPT.contains(marker + "退货政策"));
        assertTrue(CaptureConfig.LAST_PROMPT.contains("商品信息"));
    }

    @TestConfiguration
    static class CaptureConfig {
        static volatile String LAST_PROMPT = "";

        @Bean
        @Primary
        AiClient aiClient() {
            return new AiClient() {
                @Override
                public String chat(String role, String prompt) {
                    LAST_PROMPT = prompt;
                    return "答案\n---FOLLOWUPS---\n问题1\n问题2\n问题3";
                }
            };
        }
    }
}
