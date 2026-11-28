package com.example.im;

import com.example.im.cs.TicketClaims;
import com.example.im.cs.TicketService;
import com.example.im.message.MessageService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 客服 bootstrap 全链路测试：验票、签发 token、建群/复用群与响应数据。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
@AutoConfigureMockMvc
class CustomerServiceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MessageService messageService;

    private TicketClaims claims(String nonce) {
        TicketClaims claims = new TicketClaims();
        claims.setTenantId("mall");
        claims.setExternalUserId("ext-9");
        claims.setImUserId(2L);
        claims.setUsername("customer9");
        claims.setNickname("李四");
        claims.setRole("CUSTOMER");
        claims.setBizType("ORDER");
        claims.setBizKey("order-integration-1");
        claims.setDisplayName("订单");
        claims.setCardJson("{\"cardType\":\"ORDER\",\"title\":\"订单信息\",\"fields\":[{\"label\":\"订单号\",\"value\":\"SO1\"}]}");
        claims.setNonce(nonce);
        return claims;
    }

    @Test
    void bootstrapReturnsAllFrontendData() throws Exception {
        String ticket = ticketService.generate(claims("boot-1"));
        mockMvc.perform(get("/api/cs/embed/bootstrap").param("ticket", ticket))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.data.embedMode").value(true))
                .andExpect(jsonPath("$.data.agentMode").value("BOT"))
                .andExpect(jsonPath("$.data.assignedAgentId").doesNotExist())
                .andExpect(jsonPath("$.data.botMode").value("AUTO_WHEN_NO_AGENT"))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.conversationId").isNotEmpty())
                .andExpect(jsonPath("$.data.groupName")
                        .value(org.hamcrest.Matchers.containsString("订单")))
                .andExpect(jsonPath("$.data.ownerRole").value("OWNER"))
                .andExpect(jsonPath("$.data.ownerName").value("Alice"))
                .andExpect(jsonPath("$.data.roleLabels.OWNER").value("群主/管理员"))
                .andExpect(jsonPath("$.data.roleLabels.AGENT").value("在线客服"))
                .andExpect(jsonPath("$.data.roleLabels.BOT").value("智能助手"))
                .andExpect(jsonPath("$.data.botUserId").value("30"))
                .andExpect(jsonPath("$.data.botName")
                        .value(org.hamcrest.Matchers.containsString("售后机器人")))
                .andExpect(jsonPath("$.data.botModel").value("llama3.1:8b"))
                .andExpect(jsonPath("$.data.notice")
                        .value(org.hamcrest.Matchers.containsString("不参与咨询接待")))
                .andExpect(jsonPath("$.data.notice")
                        .value(org.hamcrest.Matchers.containsString("售后机器人")));
    }

    @Test
    void invalidTicketReturnsError() throws Exception {
        mockMvc.perform(get("/api/cs/embed/bootstrap").param("ticket", "bad.ticket"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void sameBizKeyWithNewTicketReturnsSameGroup() throws Exception {
        String ticket1 = ticketService.generate(claims("boot-same-1"));
        String ticket2 = ticketService.generate(claims("boot-same-2"));

        String body1 = mockMvc.perform(get("/api/cs/embed/bootstrap").param("ticket", ticket1))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String body2 = mockMvc.perform(get("/api/cs/embed/bootstrap").param("ticket", ticket2))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String groupId1 = objectMapper.readTree(body1).path("data").path("groupId").asText();
        String groupId2 = objectMapper.readTree(body2).path("data").path("groupId").asText();
        assertFalse(groupId1.isBlank());
        assertEquals(groupId1, groupId2);
    }

    @Test
    void newGroupSendsBusinessCardOnlyOnce() throws Exception {
        TicketClaims claims = claims("card-once");
        String body1 = mockMvc.perform(get("/api/cs/embed/bootstrap")
                        .param("ticket", ticketService.generate(claims)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String conversationId = objectMapper.readTree(body1).path("data").path("conversationId").asText();
        long cardCount1 = countCards(conversationId);
        org.junit.jupiter.api.Assertions.assertEquals(1, cardCount1, "新建群应发送一张业务卡片");

        TicketClaims reuseClaims = claims("card-once-reuse");
        String reuseTicket = ticketService.generate(reuseClaims);
        mockMvc.perform(get("/api/cs/embed/bootstrap").param("ticket", reuseTicket))
                .andExpect(status().isOk());
        long cardCount2 = countCards(conversationId);
        org.junit.jupiter.api.Assertions.assertEquals(1, cardCount2, "复用群不应重复发送卡片");
    }

    private long countCards(String conversationId) {
        return messageService.pull(2L, conversationId, 0, 1000).getMessages().stream()
                .filter(m -> m.getMsgType() == MsgType.CUSTOM)
                .filter(m -> m.getExtra() != null && m.getExtra().containsKey("card"))
                .count();
    }
}
