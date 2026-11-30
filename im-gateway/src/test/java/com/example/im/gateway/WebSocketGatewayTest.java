package com.example.im.gateway;

import com.example.im.gateway.handler.BinaryFrameHandler;
import com.example.im.gateway.handler.TextFrameHandler;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(classes = GatewayTestApplication.class, properties = {
        "im.gateway.enabled=false",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema.sql"
})
class WebSocketGatewayTest {

    @Autowired
    private WebSocketGateway gateway;

    @Autowired
    private TextFrameHandler textFrameHandler;

    @Autowired
    private BinaryFrameHandler binaryFrameHandler;

    @Test
    void contextLoads() {
        assertNotNull(gateway);
    }

    @Test
    void frameHandlersCanBeSharedAcrossChannels() {
        EmbeddedChannel textChannel1 = new EmbeddedChannel(textFrameHandler);
        EmbeddedChannel textChannel2 = new EmbeddedChannel(textFrameHandler);
        EmbeddedChannel binaryChannel1 = new EmbeddedChannel(binaryFrameHandler);
        EmbeddedChannel binaryChannel2 = new EmbeddedChannel(binaryFrameHandler);
        try {
            assertNotNull(textChannel1);
            assertNotNull(textChannel2);
            assertNotNull(binaryChannel1);
            assertNotNull(binaryChannel2);
        } finally {
            textChannel1.close();
            textChannel2.close();
            binaryChannel1.close();
            binaryChannel2.close();
        }
    }
}
