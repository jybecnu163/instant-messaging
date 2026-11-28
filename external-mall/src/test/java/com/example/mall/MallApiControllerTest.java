package com.example.mall;

import com.example.im.common.ApiResult;
import com.example.mall.model.MallUser;
import com.example.mall.service.MallTicketService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商城 REST 接口与 ticket 签发测试。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MallApiControllerTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private MallTicketService ticketService;

    private String login() {
        ResponseEntity<ApiResult<Map>> response = restTemplate.exchange(
                "/api/login?username=shopper&password=123456", HttpMethod.POST,
                HttpEntity.EMPTY, new ParameterizedTypeReference<>() {
                });
        assertEquals(HttpStatus.OK, response.getStatusCode());
        ApiResult<?> body = response.getBody();
        assert body != null;
        Map<?, ?> data = (Map<?, ?>) body.getData();
        return (String) data.get("token");
    }

    @Test
    void loginAndListProducts() {
        String token = login();
        assertFalse(token.isBlank());

        ResponseEntity<ApiResult<java.util.List>> products = restTemplate.exchange(
                "/api/products?token=" + token, HttpMethod.GET, null,
                new ParameterizedTypeReference<>() {
                });
        assertEquals(0, products.getBody().getCode());
        assertEquals(4, products.getBody().getData().size());
    }

    @Test
    void loginAndListOrders() {
        String token = login();
        ResponseEntity<ApiResult<java.util.List>> orders = restTemplate.exchange(
                "/api/orders?token=" + token, HttpMethod.GET, null,
                new ParameterizedTypeReference<>() {
                });
        assertEquals(0, orders.getBody().getCode());
        assertEquals(3, orders.getBody().getData().size());
    }

    @Test
    void imEntryReturnsTicketAndUrl() {
        String token = login();
        ResponseEntity<ApiResult<Map>> response = restTemplate.exchange(
                "/api/products/P1001/im-entry?token=" + token, HttpMethod.GET, null,
                new ParameterizedTypeReference<>() {
                });
        assertEquals(0, response.getBody().getCode());
        Map<?, ?> data = response.getBody().getData();
        String ticket = (String) data.get("ticket");
        String url = (String) data.get("url");
        assertTrue(ticket.contains("."));
        assertTrue(url.contains("ticket="));
    }

    @Test
    void generatedTicketHasExpectedShape() {
        String ticket = ticketService.productTicket(new MallUser("shopper", "商城客户", 9001L),
                new com.example.mall.model.Product("P1001", "无线降噪耳机",
                        java.math.BigDecimal.TEN, "数码", "desc", "🎧"));
        assertEquals(2, ticket.split("\\.").length);
        String payload = ticket.split("\\.")[0];
        String claims = new String(java.util.Base64.getUrlDecoder().decode(payload),
                java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(claims.contains("cardJson"), "ticket 应包含 cardJson: " + claims);
        assertTrue(claims.contains("PRODUCT"), "cardJson 应包含卡片类型");
    }
}
