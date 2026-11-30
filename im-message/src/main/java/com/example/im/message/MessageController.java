package com.example.im.message;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import com.example.im.group.GroupService;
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

import java.util.Map;

@RestController
@RequestMapping("/api/messages")
public class MessageController {

    private final MessageService messageService;
    private final GroupService groupService;

    public MessageController(MessageService messageService, GroupService groupService) {
        this.messageService = messageService;
        this.groupService = groupService;
    }

    @PostMapping("/send")
    public ApiResult<SendMessageResp> send(@RequestParam("userId") long userId, @RequestBody ChatMessage message) {
        AuthContext.assertSameUser(userId);
        return ApiResult.ok(messageService.send(userId, message));
    }

    @GetMapping("/pull")
    public ApiResult<PullMessageResp> pull(@RequestParam("userId") long userId,
                                           @RequestParam("conversationId") String conversationId,
                                           @RequestParam(value = "lastSeq", defaultValue = "0") long lastSeq,
                                           @RequestParam(value = "limit", defaultValue = "100") int limit) {
        AuthContext.assertSameUser(userId);
        assertCustomerConversation(userId, conversationId);
        return ApiResult.ok(messageService.pull(userId, conversationId, lastSeq, limit));
    }

    @PostMapping("/ack")
    public ApiResult<Void> ack(@RequestParam("userId") long userId, @RequestBody AckReq request) {
        AuthContext.assertSameUser(userId);
        messageService.ack(userId, request.getMsgId(), request.getAckType());
        return ApiResult.ok();
    }

    @GetMapping("/read-status")
    public ApiResult<Map<String, Integer>> readStatus(@RequestParam("userId") long userId,
                                                      @RequestParam("conversationId") String conversationId) {
        AuthContext.assertSameUser(userId);
        return ApiResult.ok(messageService.readStatus(userId, conversationId));
    }

    @PostMapping("/recall")
    public ApiResult<Void> recall(@RequestParam("userId") long userId,
                                  @RequestParam("msgId") String msgId) {
        AuthContext.assertSameUser(userId);
        messageService.recall(userId, msgId);
        return ApiResult.ok();
    }

    @PostMapping("/edit")
    public ApiResult<Void> edit(@RequestParam("userId") long userId,
                                @RequestParam("msgId") String msgId,
                                @RequestParam("content") String content) {
        AuthContext.assertSameUser(userId);
        messageService.edit(userId, msgId, content);
        return ApiResult.ok();
    }

    /**
     * 客户只能拉取自己所在群的消息。
     */
    private void assertCustomerConversation(long userId, String conversationId) {
        if (!AuthContext.isCustomer() || conversationId == null || !conversationId.startsWith("G_")) {
            return;
        }
        long groupId;
        try {
            groupId = Long.parseLong(conversationId.substring(2));
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_ERROR, "会话 ID 不合法");
        }
        if (!groupService.isMember(groupId, userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该会话");
        }
    }
}
