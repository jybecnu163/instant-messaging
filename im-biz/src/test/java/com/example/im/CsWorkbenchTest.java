package com.example.im;

import com.example.im.cs.ServiceGroupService;
import com.example.im.cs.TicketClaims;
import com.example.im.group.GroupService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 客服会话生命周期：分配客服、关闭会话。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
class CsWorkbenchTest {

    @Autowired
    private ServiceGroupService serviceGroupService;

    @Autowired
    private GroupService groupService;

    @Test
    void canAssignAgentAndCloseServiceGroup() {
        TicketClaims claims = new TicketClaims();
        claims.setTenantId("mall");
        claims.setExternalUserId("ext-workbench");
        claims.setImUserId(2L);
        claims.setUsername("customer2");
        claims.setNickname("测试客户");
        claims.setRole("CUSTOMER");
        claims.setBizType("PRODUCT");
        claims.setBizKey("wb-" + UUID.randomUUID());
        claims.setDisplayName("工作台测试");
        claims.setNonce("wb-" + UUID.randomUUID());
        long groupId = serviceGroupService.open(claims, null, 29L).getGroupId();

        groupService.assignServiceAgent(groupId, 32L, 1L);
        assertTrue(groupService.isMember(groupId, 32L));

        groupService.closeServiceGroup(groupId, 1L);
        assertEquals("CLOSED", groupService.getGroup(groupId).getServiceStatus());
    }
}
