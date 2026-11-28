package com.example.mall.service;

import com.example.mall.config.MallProperties;
import com.example.mall.model.MallUser;
import com.example.mall.model.Product;
import com.example.mall.model.Order;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 商城侧 ticket 签发：与 IM 端 TicketService.verify 使用相同 HMAC-SHA256 协议。
 */
@Service
public class MallTicketService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final MallProperties properties;

    public MallTicketService(MallProperties properties) {
        this.properties = properties;
    }

    /**
     * 为商品咨询签发售前 ticket。
     */
    public String productTicket(MallUser user, Product product) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("cardType", "PRODUCT");
        card.put("title", "商品信息");
        card.put("fields", java.util.List.of(
                field("商品名称", product.getName()),
                field("商品编号", product.getId()),
                field("分类", product.getCategory()),
                field("价格", "¥" + product.getPrice().toPlainString()),
                field("描述", product.getDescription())));
        return sign(user, "PRODUCT", product.getId(), product.getName(),
                "咨询商品：" + product.getName(), com.example.im.common.JsonUtils.toJson(card));
    }

    /**
     * 为订单咨询签发售后 ticket。
     */
    public String orderTicket(MallUser user, Order order) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("cardType", "ORDER");
        card.put("title", "订单信息");
        card.put("fields", java.util.List.of(
                field("订单号", order.getOrderNo()),
                field("商品", order.getProductName()),
                field("金额", "¥" + order.getAmount().toPlainString()),
                field("状态", order.getStatus()),
                field("下单时间", order.getCreatedAt())));
        return sign(user, "ORDER", order.getId(), order.getOrderNo(),
                "咨询订单：" + order.getOrderNo(), com.example.im.common.JsonUtils.toJson(card));
    }

    private Map<String, String> field(String label, String value) {
        Map<String, String> item = new LinkedHashMap<>();
        item.put("label", label);
        item.put("value", value);
        return item;
    }

    private String sign(MallUser user, String bizType, String bizKey,
                        String displayName, String groupHint, String cardJson) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("tenantId", properties.getTenantId());
        claims.put("externalUserId", user.getUsername());
        claims.put("imUserId", user.getImUserId());
        claims.put("username", user.getUsername());
        claims.put("nickname", user.getNickname());
        claims.put("role", "CUSTOMER");
        claims.put("bizType", bizType);
        claims.put("bizKey", bizKey);
        claims.put("displayName", displayName + "（" + groupHint + "）");
        claims.put("cardJson", cardJson);
        claims.put("exp", System.currentTimeMillis() + properties.getTicketTtlSeconds() * 1000L);
        claims.put("nonce", UUID.randomUUID().toString().replace("-", ""));

        String claimsJson = com.example.im.common.JsonUtils.toJson(claims);
        String payload = base64UrlEncode(claimsJson.getBytes(StandardCharsets.UTF_8));
        String signature = base64UrlEncode(hmacSha256(claimsJson));
        return payload + "." + signature;
    }

    private byte[] hmacSha256(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(properties.getSharedSecret().getBytes(StandardCharsets.UTF_8),
                    HMAC_ALGORITHM));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("ticket 签名计算失败", e);
        }
    }

    private String base64UrlEncode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
