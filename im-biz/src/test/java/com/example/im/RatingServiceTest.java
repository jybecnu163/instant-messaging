package com.example.im;

import com.example.im.common.BizException;
import com.example.im.cs.RatingService;
import com.example.im.cs.ServiceGroupService;
import com.example.im.cs.TicketClaims;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 满意度评价：客户本人、评分范围与每会话唯一。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
class RatingServiceTest {

    @Autowired
    private ServiceGroupService serviceGroupService;

    @Autowired
    private RatingService ratingService;

    @Test
    void customerCanRateOnce() {
        long groupId = openGroup();
        ratingService.rate(groupId, 2L, 5, "很满意");
        BizException conflict = assertThrows(BizException.class, () -> ratingService.rate(groupId, 2L, 4, ""));
        assertEquals(409, conflict.getCode());
    }

    @Test
    void rejectsOtherUserAndInvalidScore() {
        long groupId = openGroup();
        assertEquals(403, assertThrows(BizException.class,
                () -> ratingService.rate(groupId, 3L, 5, "")).getCode());
        assertEquals(400, assertThrows(BizException.class,
                () -> ratingService.rate(groupId, 2L, 0, "")).getCode());
    }

    private long openGroup() {
        TicketClaims claims = new TicketClaims();
        claims.setTenantId("mall");
        claims.setExternalUserId("ext-rating");
        claims.setImUserId(2L);
        claims.setUsername("customer2");
        claims.setNickname("测试客户");
        claims.setRole("CUSTOMER");
        claims.setBizType("PRODUCT");
        claims.setBizKey("rating-" + UUID.randomUUID());
        claims.setDisplayName("评价测试");
        claims.setNonce("rating-" + UUID.randomUUID());
        return serviceGroupService.open(claims, null, 29L).getGroupId();
    }
}
