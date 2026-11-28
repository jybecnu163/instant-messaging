package com.example.im;

import com.example.im.cs.AgentPresenceService;
import com.example.im.cs.CsProperties;
import com.example.im.cs.HandoffResult;
import com.example.im.cs.HumanHandoffService;
import com.example.im.group.GroupService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 转人工服务测试：关键词识别与最少负载分配。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
class HumanHandoffServiceTest {

    @Autowired
    private HumanHandoffService handoffService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private CsProperties properties;

    @MockBean
    private AgentPresenceService presenceService;

    @Test
    void matchesHandoffKeywords() {
        assertTrue(handoffService.matchesHandoffIntent("我要转人工"));
        assertTrue(handoffService.matchesHandoffIntent("请叫人工客服"));
        assertFalse(handoffService.matchesHandoffIntent("这个商品价格多少"));
    }

    @Test
    void returnsNoAgentWhenNoOneOnline() {
        when(presenceService.onlineAgentIds("售前组")).thenReturn(List.of());
        HandoffResult result = handoffService.handoff(1001L, "售前组", 2L);
        assertFalse(result.isAgentJoined());
    }

    @Test
    void selectsLeastLoadedAgent() {
        long groupId = groupService.createServiceGroup(1L, "负载测试群", "", 2,
                "mall", 2L, "PRODUCT", "load-test", 29L);
        long otherGroupId = groupService.createServiceGroup(1L, "负载测试群2", "", 2,
                "mall", 2L, "PRODUCT", "load-test-2", 29L);
        groupService.ensureServiceMember(groupId, 23L, 0);
        groupService.ensureServiceMember(groupId, 24L, 0);
        groupService.ensureServiceMember(otherGroupId, 24L, 0);

        when(presenceService.onlineAgentIds("售前组")).thenReturn(List.of(24L, 23L));
        HandoffResult result = handoffService.handoff(groupId, "售前组", 2L);
        assertTrue(result.isAgentJoined());
        assertEquals(23L, result.getAgentUserId());
    }
}
