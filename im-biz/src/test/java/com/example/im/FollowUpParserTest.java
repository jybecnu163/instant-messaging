package com.example.im;

import com.example.im.ai.FollowUpParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 答案与追问建议解析测试。
 */
class FollowUpParserTest {

    @Test
    void splitsAnswerAndCleansSuggestions() {
        String raw = "这是售前答案\n---FOLLOWUPS---\n支持货到付款吗？\n2. 有优惠活动吗？\n- 多久发货？";

        FollowUpParser.Result result = FollowUpParser.parse(raw);

        assertEquals("这是售前答案", result.answer());
        assertEquals(List.of("支持货到付款吗？", "有优惠活动吗？", "多久发货？"), result.suggestions());
    }

    @Test
    void dedupesFiltersHandoffAndLimitsToThree() {
        String raw = "答案\n---FOLLOWUPS---\n转人工\n问题A\n1. 问题A\n问题B\n问题C\n问题D";

        FollowUpParser.Result result = FollowUpParser.parse(raw, q -> q.contains("转人工"));

        assertEquals(List.of("问题A", "问题B", "问题C"), result.suggestions());
    }

    @Test
    void supportsInlineDelimiter() {
        FollowUpParser.Result result = FollowUpParser.parse("答案 ---FOLLOWUPS--- 问题1\n问题2");

        assertEquals("答案", result.answer());
        assertEquals(List.of("问题1", "问题2"), result.suggestions());
    }

    @Test
    void noDelimiterReturnsOnlyAnswer() {
        FollowUpParser.Result result = FollowUpParser.parse("普通答案，没有建议");

        assertEquals("普通答案，没有建议", result.answer());
        assertTrue(result.suggestions().isEmpty());
    }

    @Test
    void truncatesLongQuestion() {
        String longQuestion = "这是一个非常非常长的问题".repeat(10);

        FollowUpParser.Result result = FollowUpParser.parse("答案\n---FOLLOWUPS---\n" + longQuestion);

        assertEquals(1, result.suggestions().size());
        assertEquals(60, result.suggestions().get(0).length());
    }
}
