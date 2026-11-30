package com.example.im.search;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/messages")
public class MessageSearchController {

    private final MessageSearchService searchService;

    public MessageSearchController(MessageSearchService searchService) {
        this.searchService = searchService;
    }

    @GetMapping("/search")
    public ApiResult<List<MessageSearchService.SearchHit>> search(
            @RequestParam long userId,
            @RequestParam String keyword,
            @RequestParam(required = false) String conversationId,
            @RequestParam(defaultValue = "50") int limit) {
        AuthContext.assertSameUser(userId);
        return ApiResult.ok(searchService.search(userId, keyword, conversationId, limit));
    }
}
