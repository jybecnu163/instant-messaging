package com.example.im;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 管理治理：审计、禁用与踢人。
 */
@SpringBootTest(properties = {
        "im.auth.require-token=true", "im.auth.admin-users=alice",
        "im.rate-limit.capacity=100"
})
@AutoConfigureMockMvc
class GovernanceTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminCanAuditAndDisableUser() throws Exception {
        String token = login("alice");
        mvc.perform(get("/api/admin/messages").param("limit", "5").header("X-IM-Token", token))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/users/3/status").param("status", "0").header("X-IM-Token", token))
                .andExpect(status().isOk());
        try {
            JsonNode denied = objectMapper.readTree(mvc.perform(get("/api/auth/login")
                            .param("username", "carol"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
            assertEquals(401, denied.path("code").asInt());
        } finally {
            mvc.perform(post("/api/admin/users/3/status").param("status", "1").header("X-IM-Token", token));
        }
    }

    private String login(String username) throws Exception {
        MvcResult result = mvc.perform(get("/api/auth/login").param("username", username))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("token").asText();
    }
}
