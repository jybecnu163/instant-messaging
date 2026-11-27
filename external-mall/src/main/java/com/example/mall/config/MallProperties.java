package com.example.mall.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 外部商城客服接入配置：与 IM 侧共享密钥并指向 IM 服务地址。
 */
@Component
@ConfigurationProperties(prefix = "mall.cs")
public class MallProperties {

    private boolean enabled = true;
    private String tenantId = "mall-demo";
    private String imBaseUrl = "http://localhost:8080";
    private String sharedSecret = "change-me";
    private int ticketTtlSeconds = 300;
    private String password = "123456";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getImBaseUrl() {
        return imBaseUrl;
    }

    public void setImBaseUrl(String imBaseUrl) {
        this.imBaseUrl = imBaseUrl;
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

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}
