package com.example.im.cs;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 客服业务群接入配置。
 */
@Component
@ConfigurationProperties(prefix = "im.cs")
public class CsProperties {

    private boolean enabled = true;
    private String sharedSecret = "change-me";
    private int ticketTtlSeconds = 300;
    // 客服组长用户 ID
    private long serviceOwnerId = 1L;
    private String preSaleDepartment = "售前组";
    private String afterSaleDepartment = "售后组";
    private long preSaleBotUserId = 21L;
    private long afterSaleBotUserId = 22L;
    private String handoffKeywords = "有真人,转人工,人工客服,真人客服,人工服务,转客服";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSharedSecret() {
        return sharedSecret;
    }

    public void setSharedSecret(String sharedSecret) {
        this.sharedSecret = sharedSecret;
    }

    public int getTicketTtlSeconds() {
        return ticketTtlSeconds;
    }

    public void setTicketTtlSeconds(int ticketTtlSeconds) {
        this.ticketTtlSeconds = ticketTtlSeconds;
    }

    public long getServiceOwnerId() {
        return serviceOwnerId;
    }

    public void setServiceOwnerId(long serviceOwnerId) {
        this.serviceOwnerId = serviceOwnerId;
    }

    public String getPreSaleDepartment() {
        return preSaleDepartment;
    }

    public void setPreSaleDepartment(String preSaleDepartment) {
        this.preSaleDepartment = preSaleDepartment;
    }

    public String getAfterSaleDepartment() {
        return afterSaleDepartment;
    }

    public void setAfterSaleDepartment(String afterSaleDepartment) {
        this.afterSaleDepartment = afterSaleDepartment;
    }

    public long getPreSaleBotUserId() {
        return preSaleBotUserId;
    }

    public void setPreSaleBotUserId(long preSaleBotUserId) {
        this.preSaleBotUserId = preSaleBotUserId;
    }

    public long getAfterSaleBotUserId() {
        return afterSaleBotUserId;
    }

    public void setAfterSaleBotUserId(long afterSaleBotUserId) {
        this.afterSaleBotUserId = afterSaleBotUserId;
    }

    public String getHandoffKeywords() {
        return handoffKeywords;
    }

    public void setHandoffKeywords(String handoffKeywords) {
        this.handoffKeywords = handoffKeywords;
    }
}
