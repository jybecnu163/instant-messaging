package com.example.im.infra.sequence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;

import static org.junit.jupiter.api.Assertions.assertEquals;

@JdbcTest
@Import(SequenceService.class)
@Sql(scripts = "classpath:schema.sql")
class SequenceServiceTest {

    @Autowired
    private SequenceService sequenceService;

    @Test
    void allocatesMonotonicSequence() {
        String conversationId = "P_1_2";
        assertEquals(1L, sequenceService.next(conversationId));
        assertEquals(2L, sequenceService.next(conversationId));
        assertEquals(2L, sequenceService.current(conversationId));
    }
}
