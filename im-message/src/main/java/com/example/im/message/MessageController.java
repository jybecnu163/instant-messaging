package com.example.im.message;

import com.example.im.common.ApiResult;
import com.example.im.protocol.AckReq;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.PullMessageResp;
import com.example.im.protocol.SendMessageResp;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/messages")
public class MessageController {

    private final MessageService messageService;

    public MessageController(MessageService messageService) {
        this.messageService = messageService;
    }

    @PostMapping("/send")
    public ApiResult<SendMessageResp> send(@RequestParam("userId") long userId, @RequestBody ChatMessage message) {
        return ApiResult.ok(messageService.send(userId, message));
    }

    @GetMapping("/pull")
    public ApiResult<PullMessageResp> pull(@RequestParam("userId") long userId,
                                           @RequestParam("conversationId") String conversationId,
                                           @RequestParam(value = "lastSeq", defaultValue = "0") long lastSeq,
                                           @RequestParam(value = "limit", defaultValue = "100") int limit) {
        return ApiResult.ok(messageService.pull(userId, conversationId, lastSeq, limit));
    }

    @PostMapping("/ack")
    public ApiResult<Void> ack(@RequestParam("userId") long userId, @RequestBody AckReq request) {
        messageService.ack(userId, request.getMsgId(), request.getAckType());
        return ApiResult.ok();
    }
}
