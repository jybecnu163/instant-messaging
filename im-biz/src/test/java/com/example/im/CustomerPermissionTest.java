package com.example.im;

import com.example.im.auth.AuthService;
import com.example.im.auth.AuthSession;
import com.example.im.group.GroupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 客服权限兜底测试：客户 token 不能越权，内部客服能力不回退。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
@AutoConfigureMockMvc
class CustomerPermissionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private GroupService groupService;

    private String customerToken;
    private String agentToken;

    @BeforeEach
    void setUp() {
        customerToken = authService.issueToken(2L, "customer", AuthSession.ROLE_CUSTOMER, "mall", "ext-2");
        agentToken = authService.issueToken(1L, "alice", AuthSession.ROLE_AGENT, null, null);
    }

    @Test
    void customerCannotCreateGroup() throws Exception {
        mockMvc.perform(post("/api/groups")
                        .header("X-IM-Token", customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":2,\"name\":\"越权群\",\"threshold\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void customerCannotDissolveServiceGroup() throws Exception {
        long groupId = groupService.createServiceGroup(1L, "客服群", "", 2,
                "mall", 2L, "PRODUCT", "perm-dissolve", 21L);
        mockMvc.perform(delete("/api/groups/" + groupId)
                        .param("operatorId", "1")
                        .header("X-IM-Token", customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void customerCannotAccessOtherConversations() throws Exception {
        mockMvc.perform(get("/api/conversations")
                        .param("userId", "3")
                        .header("X-IM-Token", customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void customerCanAccessOwnConversations() throws Exception {
        mockMvc.perform(get("/api/conversations")
                        .param("userId", "2")
                        .header("X-IM-Token", customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void customerCannotPullOtherGroupMessages() throws Exception {
        long groupA = groupService.createServiceGroup(1L, "客服群A", "", 2,
                "mall", 2L, "PRODUCT", "perm-a", 21L);
        long groupB = groupService.createServiceGroup(1L, "客服群B", "", 2,
                "mall", 3L, "PRODUCT", "perm-b", 21L);
        groupService.ensureServiceMember(groupA, 2L, 0);
        groupService.ensureServiceMember(groupB, 3L, 0);

        mockMvc.perform(get("/api/messages/pull")
                        .param("userId", "2")
                        .param("conversationId", "G_" + groupB)
                        .header("X-IM-Token", customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void agentCanStillCreateGroup() throws Exception {
        mockMvc.perform(post("/api/groups")
                        .header("X-IM-Token", agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":1,\"name\":\"内部客服群\",\"threshold\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }
}
