package com.example.im;

import com.example.im.common.BizException;
import com.example.im.cs.CsProperties;
import com.example.im.cs.TicketClaims;
import com.example.im.cs.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Ticket 验签、过期、角色与 nonce 防重放测试。
 */
class TicketServiceTest {

    private TicketService service;

    @BeforeEach
    void setUp() {
        CsProperties properties = new CsProperties();
        properties.setSharedSecret("test-secret");
        properties.setTicketTtlSeconds(300);
        service = new TicketService(properties);
    }

    private TicketClaims claims() {
        TicketClaims claims = new TicketClaims();
        claims.setTenantId("mall");
        claims.setExternalUserId("ext-123");
        claims.setImUserId(2L);
        claims.setUsername("customer");
        claims.setNickname("张三");
        claims.setRole("CUSTOMER");
        claims.setBizType("PRODUCT");
        claims.setBizKey("sku-1");
        claims.setDisplayName("商品A");
        return claims;
    }

    @Test
    void validTicketPasses() {
        TicketClaims verified = service.verify(service.generate(claims()));
        assertEquals("mall", verified.getTenantId());
        assertEquals("sku-1", verified.getBizKey());
        assertEquals("张三", verified.getNickname());
    }

    @Test
    void tamperedSignatureRejected() {
        String ticket = service.generate(claims());
        String tampered = ticket.substring(0, ticket.indexOf('.') + 1) + "AAAA";
        BizException e = assertThrows(BizException.class, () -> service.verify(tampered));
        assertEquals(401, e.getCode());
    }

    @Test
    void expiredTicketRejected() {
        TicketClaims claims = claims();
        claims.setExp(System.currentTimeMillis() - 1000);
        String ticket = service.generate(claims);
        BizException e = assertThrows(BizException.class, () -> service.verify(ticket));
        assertEquals(401, e.getCode());
    }

    @Test
    void replayedNonceRejected() {
        TicketClaims claims = claims();
        claims.setNonce("fixed-nonce");
        String ticket = service.generate(claims);
        service.verify(ticket);
        BizException e = assertThrows(BizException.class, () -> service.verify(ticket));
        assertEquals(401, e.getCode());
    }

    @Test
    void invalidRoleRejected() {
        TicketClaims claims = claims();
        claims.setRole("AGENT");
        String ticket = service.generate(claims);
        BizException e = assertThrows(BizException.class, () -> service.verify(ticket));
        assertEquals(403, e.getCode());
    }
}
