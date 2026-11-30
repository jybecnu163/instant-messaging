package com.example.im.push;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * 可配置的 Webhook 离线推送：配置 im.push.webhook-url 后替代 NoopPushService。
 */
@Primary
@Component
@ConditionalOnProperty(prefix = "im.push", name = "webhook-url")
public class WebhookPushService implements PushService {

    private final RestClient restClient;
    private final String webhookUrl;

    public WebhookPushService(@Value("${im.push.webhook-url}") String webhookUrl) {
        this.restClient = RestClient.create();
        this.webhookUrl = webhookUrl;
    }

    @Override
    public void sendOfflinePush(long userId, String title, String content) {
        restClient.post().uri(webhookUrl)
                .body(Map.of("userId", userId, "title", title, "content", content))
                .retrieve().toBodilessEntity();
    }
}
