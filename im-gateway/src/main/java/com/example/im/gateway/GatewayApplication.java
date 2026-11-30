package com.example.im.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 独立网关启动入口：可单独部署，只承担 WebSocket 接入与在线状态。
 * 与 im-biz 共用 im-auth / im-infra / im-protocol 等基础模块。
 */
@SpringBootApplication(scanBasePackages = {
        "com.example.im.gateway",
        "com.example.im.auth",
        "com.example.im.infra"
})
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
