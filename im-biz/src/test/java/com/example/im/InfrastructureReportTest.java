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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 基础设施能力报告仅管理员可见。
 */
@SpringBootTest(properties = {"im.auth.require-token=true", "im.auth.admin-users=alice"})
@AutoConfigureMockMvc
class InfrastructureReportTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminCanReadInfrastructureReport() throws Exception {
        MvcResult login = mvc.perform(get("/api/auth/login").param("username", "alice"))
                .andExpect(status().isOk()).andReturn();
        String token = objectMapper.readTree(login.getResponse().getContentAsString())
                .path("data").path("token").asText();

        MvcResult result = mvc.perform(get("/api/admin/infrastructure").header("X-IM-Token", token))
                .andExpect(status().isOk()).andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals("LOCAL", body.path("data").path("mode").asText());
        assertTrue(body.path("data").path("pending").isArray());
    }
}
