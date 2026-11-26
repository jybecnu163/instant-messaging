package com.example.im.gateway;

import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MessageApi;
import com.example.im.protocol.PullMessageResp;
import com.example.im.protocol.SendMessageResp;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;

@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan("com.example.im")
public class GatewayTestApplication {

    @Bean
    public MessageApi messageApi() {
        return new MessageApi() {
            @Override
            public SendMessageResp send(long userId, ChatMessage message) {
                return new SendMessageResp(message.getMsgId(), 1L, System.currentTimeMillis());
            }

            @Override
            public PullMessageResp pull(long userId, String conversationId, long lastSeq, int limit) {
                return new PullMessageResp();
            }

            @Override
            public void ack(long userId, String msgId, int ackType) {
            }
        };
    }
}
