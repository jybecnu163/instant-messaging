package com.example.im.cs;

import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import com.example.im.common.JsonUtils;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客服 ticket 签发与校验：使用 HMAC-SHA256 防伪造，使用 nonce 防重放。
 */
@Component
public class TicketService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final CsProperties properties;
    private final Map<String, Long> usedNonces = new ConcurrentHashMap<>();

    public TicketService(CsProperties properties) {
        this.properties = properties;
    }

    /**
     * 生成 ticket，可供测试和外部系统签名实现参考。
     */
    public String generate(TicketClaims claims) {
        if (claims.getExp() <= 0) {
            claims.setExp(System.currentTimeMillis() + properties.getTicketTtlSeconds() * 1000L);
        }
        if (claims.getNonce() == null || claims.getNonce().isBlank()) {
            claims.setNonce(UUID.randomUUID().toString().replace("-", ""));
        }
        String claimsJson = JsonUtils.toJson(claims);
        String payload = base64UrlEncode(claimsJson.getBytes(StandardCharsets.UTF_8));
        String signature = base64UrlEncode(hmacSha256(claimsJson));
        return payload + "." + signature;
    }

    /**
     * 校验 ticket 签名、有效期、角色、必填声明与 nonce。
     */
    public TicketClaims verify(String ticket) {
        if (ticket == null || ticket.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "ticket 不能为空");
        }
        String[] parts = ticket.split("\\.", 2);
        if (parts.length != 2) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "ticket 格式错误");
        }
        try {
            String claimsJson = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            byte[] actual = Base64.getUrlDecoder().decode(parts[1]);
            if (!MessageDigest.isEqual(hmacSha256(claimsJson), actual)) {
                throw new BizException(ErrorCode.UNAUTHORIZED, "ticket 签名错误");
            }
            TicketClaims claims = JsonUtils.fromJson(claimsJson, TicketClaims.class);
            validateClaims(claims);
            Long previous = usedNonces.putIfAbsent(claims.getNonce(), claims.getExp());
            if (previous != null) {
                throw new BizException(ErrorCode.UNAUTHORIZED, "ticket 已使用");
            }
            purgeExpiredNonces();
            return claims;
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "ticket 编码错误");
        }
    }

    private void validateClaims(TicketClaims claims) {
        if (claims == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "ticket 内容为空");
        }
        if (System.currentTimeMillis() > claims.getExp()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "ticket 已过期");
        }
        if (!"CUSTOMER".equalsIgnoreCase(claims.getRole())) {
            throw new BizException(ErrorCode.FORBIDDEN, "ticket 角色不合法");
        }
        if (isBlank(claims.getTenantId()) || isBlank(claims.getExternalUserId())
                || claims.getImUserId() <= 0 || isBlank(claims.getUsername())
                || isBlank(claims.getBizType()) || isBlank(claims.getBizKey())
                || isBlank(claims.getNonce())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "ticket 声明不完整");
        }
    }

    private byte[] hmacSha256(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(properties.getSharedSecret().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "ticket 签名计算失败");
        }
    }

    private void purgeExpiredNonces() {
        long now = System.currentTimeMillis();
        usedNonces.entrySet().removeIf(entry -> entry.getValue() < now);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String base64UrlEncode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
