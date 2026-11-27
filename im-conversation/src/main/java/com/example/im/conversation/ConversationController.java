package com.example.im.conversation;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @GetMapping
    public ApiResult<List<Conversation>> list(@RequestParam("userId") long userId) {
        AuthContext.assertSameUser(userId);
        return ApiResult.ok(conversationService.list(userId));
    }
}
