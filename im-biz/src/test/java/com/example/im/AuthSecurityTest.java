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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 全局鉴权与管理员角色校验。
 */
@SpringBootTest(properties = {
        "im.auth.require-token=true",
        "im.auth.admin-users=alice"
})
@AutoConfigureMockMvc
class AuthSecurityTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void apiRequiresToken() throws Exception {
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/conversations").param("userId", "1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void normalAgentCannotUseAdminApi() throws Exception {
        String token = login("bob");
        MvcResult result = mvc.perform(get("/api/admin/users").header("X-IM-Token", token))
                .andExpect(status().isOk()).andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(403, body.path("code").asInt());
    }

    @Test
    void adminCanUseAdminApi() throws Exception {
        String token = login("alice");
        mvc.perform(get("/api/admin/users").header("X-IM-Token", token))
                .andExpect(status().isOk());
    }

    @Test
    void bootstrapRemainsPublic() throws Exception {
        mvc.perform(get("/api/cs/embed/bootstrap").param("ticket", "invalid"))
                .andExpect(status().isOk());
    }

    private String login(String username) throws Exception {
        MvcResult result = mvc.perform(get("/api/auth/login").param("username", username))
                .andExpect(status().isOk()).andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(0, body.path("code").asInt());
        return body.path("data").path("token").asText();
    }
}
