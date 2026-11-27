package com.example.im;

import com.example.im.cs.ServiceGroupResult;
import com.example.im.cs.ServiceGroupService;
import com.example.im.cs.TicketClaims;
import com.example.im.group.Group;
import com.example.im.group.GroupService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 客服群 find-or-create、群名生成与客户成员恢复测试。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
class ServiceGroupServiceTest {

    @Autowired
    private ServiceGroupService serviceGroupService;

    @Autowired
    private GroupService groupService;

    private TicketClaims claims(String bizType, String bizKey, long imUserId,
                                String nickname, String displayName) {
        TicketClaims claims = new TicketClaims();
        claims.setTenantId("mall");
        claims.setExternalUserId("ext-" + imUserId);
        claims.setImUserId(imUserId);
        claims.setUsername("customer" + imUserId);
        claims.setNickname(nickname);
        claims.setRole("CUSTOMER");
        claims.setBizType(bizType);
        claims.setBizKey(bizKey);
        claims.setDisplayName(displayName);
        return claims;
    }

    @Test
    void sameBizKeyReturnsSameGroup() {
        TicketClaims claims = claims("PRODUCT", "sku-same", 2L, "张三", "商品A");
        ServiceGroupResult first = serviceGroupService.open(claims, null, 21L);
        ServiceGroupResult second = serviceGroupService.open(claims, null, 21L);
        assertEquals(first.getGroupId(), second.getGroupId());
        assertEquals(first.getConversationId(), second.getConversationId());
    }

    @Test
    void differentBizKeyReturnsDifferentGroup() {
        ServiceGroupResult a = serviceGroupService.open(
                claims("PRODUCT", "sku-a", 2L, "张三", "商品A"), null, 21L);
        ServiceGroupResult b = serviceGroupService.open(
                claims("PRODUCT", "sku-b", 2L, "张三", "商品B"), null, 21L);
        assertNotEquals(a.getGroupId(), b.getGroupId());
    }

    @Test
    void customerIsNotOwnerAndGroupNameIsGenerated() {
        TicketClaims claims = claims("PRODUCT", "sku-name", 2L, "张三", "商品A");
        ServiceGroupResult result = serviceGroupService.open(claims, null, 21L);
        Group group = groupService.getGroup(result.getGroupId());
        assertEquals("SERVICE", group.getGroupType());
        assertEquals(1L, group.getOwnerId());
        assertTrue(group.getName().contains("张三"));
        assertTrue(group.getName().contains("商品A"));
        assertTrue(result.getGroupName().contains("咨询"));
    }

    @Test
    void removedCustomerIsRestored() {
        TicketClaims claims = claims("ORDER", "order-restore", 2L, "张三", null);
        ServiceGroupResult first = serviceGroupService.open(claims, null, 22L);
        groupService.removeMember(first.getGroupId(), 2L, 1L);
        assertFalse(groupService.isMember(first.getGroupId(), 2L));

        ServiceGroupResult second = serviceGroupService.open(claims, null, 22L);
        assertEquals(first.getGroupId(), second.getGroupId());
        assertTrue(groupService.isMember(first.getGroupId(), 2L));
    }
}
