package com.example.im;

import com.example.im.message.MessageService;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import com.example.im.search.MessageSearchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 消息搜索与会话权限。
 */
@SpringBootTest(properties = {"im.gateway.enabled=false", "im.ai.enabled=false"})
class MessageSearchIntegrationTest {

    @Autowired
    private MessageService messageService;

    @Autowired
    private MessageSearchService searchService;

    @Test
    void participantsCanSearchAndOthersCannot() {
        String keyword = "SEARCH_" + UUID.randomUUID().toString().substring(0, 8);
        ChatMessage message = new ChatMessage();
        message.setMsgId(UUID.randomUUID().toString());
        message.setConversationType(1);
        message.setToUserId(2L);
        message.setMsgType(MsgType.TEXT);
        message.setContent("这是一条" + keyword + "测试消息");
        messageService.send(1L, message);

        List<MessageSearchService.SearchHit> senderHits =
                searchService.search(1L, keyword, null, 50);
        List<MessageSearchService.SearchHit> receiverHits =
                searchService.search(2L, keyword, null, 50);
        List<MessageSearchService.SearchHit> strangerHits =
                searchService.search(3L, keyword, null, 50);

        assertEquals(1, senderHits.size());
        assertEquals(1, receiverHits.size());
        assertTrue(strangerHits.isEmpty());
        assertTrue(senderHits.get(0).content().contains(keyword));
    }

    @Test
    void blankKeywordReturnsEmpty() {
        assertTrue(searchService.search(1L, "  ", null, 50).isEmpty());
    }
}
