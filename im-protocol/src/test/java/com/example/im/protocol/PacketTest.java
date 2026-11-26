package com.example.im.protocol;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PacketTest {

    @Test
    void serializesPacket() {
        Packet packet = Packet.of(Cmd.MSG_SEND, Map.of("text", "hello"));
        String json = packet.toJson();
        Packet parsed = Packet.fromJson(json);
        assertEquals(Cmd.MSG_SEND, parsed.getCmd());
        assertEquals("hello", parsed.getBody().get("text").asText());
    }
}
