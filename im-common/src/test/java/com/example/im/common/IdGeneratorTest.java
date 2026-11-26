package com.example.im.common;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdGeneratorTest {

    @Test
    void generatesUniqueIds() {
        IdGenerator generator = IdGenerator.defaultGenerator();
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            ids.add(generator.nextId());
        }
        assertEquals(1000, ids.size());
    }

    @Test
    void buildsConversationId() {
        assertEquals("P_1_2", ConversationIds.p2p(2, 1));
        assertEquals("G_100", ConversationIds.group(100));
        assertTrue(ConversationIds.isGroup("G_100"));
    }
}
