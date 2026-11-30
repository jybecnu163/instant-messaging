package com.example.im.gateway.handler;

import com.example.im.auth.AuthService;
import com.example.im.auth.AuthSession;
import com.example.im.common.JsonUtils;
import com.example.im.group.GroupMember;
import com.example.im.group.GroupService;
import com.example.im.gateway.session.SessionManager;
import com.example.im.protocol.AckReq;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.Cmd;
import com.example.im.protocol.MessageApi;
import com.example.im.protocol.Packet;
import com.example.im.protocol.PullMessageReq;
import com.example.im.protocol.SendMessageResp;
import com.example.im.protocol.TypingSink;
import com.fasterxml.jackson.databind.JsonNode;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.util.AttributeKey;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 网关协议分发器：解析登录、消息发送、拉取、ACK 与心跳包并调用对应服务。
 */
@Component
public class PacketDispatcher {

    public static final AttributeKey<Long> USER_ID = AttributeKey.valueOf("im.userId");
    public static final AttributeKey<String> DEVICE_ID = AttributeKey.valueOf("im.deviceId");
    public static final AttributeKey<String> ROLE = AttributeKey.valueOf("im.role");

    private final AuthService authService;
    private final MessageApi messageApi;
    private final SessionManager sessionManager;
    private final GroupService groupService;
    private final TypingSink typingSink;

    public PacketDispatcher(AuthService authService,
                            MessageApi messageApi,
                            SessionManager sessionManager,
                            ObjectProvider<GroupService> groupServiceProvider,
                            ObjectProvider<TypingSink> typingSinkProvider) {
        this.authService = authService;
        this.messageApi = messageApi;
        this.sessionManager = sessionManager;
        this.groupService = groupServiceProvider.getIfAvailable();
        this.typingSink = typingSinkProvider.getIfAvailable();
    }

    /**
     * 按协议 cmd 分发入站包；未知命令返回 ERROR 包。
     */
    public void dispatch(ChannelHandlerContext ctx, Packet packet) {
        Channel channel = ctx.channel();
        try {
            if (packet == null || packet.getCmd() == null) {
                send(channel, Cmd.ERROR, Map.of("message", "非法协议包"));
                return;
            }
            switch (packet.getCmd()) {
                case LOGIN -> login(channel, packet);
                case MSG_SEND -> sendMessage(channel, packet);
                case MSG_PULL -> pull(channel, packet);
                case MSG_ACK -> ack(channel, packet);
                case MSG_RECALL -> recall(channel, packet);
                case MSG_EDIT -> edit(channel, packet);
                case TYPING -> typing(channel, packet);
                case HEARTBEAT -> send(channel, Cmd.HEARTBEAT, Map.of("timestamp", System.currentTimeMillis()));
                default -> send(channel, Cmd.ERROR, Map.of("message", "不支持的命令"));
            }
        } catch (Exception e) {
            send(channel, Cmd.ERROR, Map.of("message", e.getMessage() == null ? "处理失败" : e.getMessage()));
        }
    }

    private void login(Channel channel, Packet packet) {
        JsonNode tokenNode = packet.getBody() == null ? null : packet.getBody().get("token");
        JsonNode deviceNode = packet.getBody() == null ? null : packet.getBody().get("deviceId");
        String token = tokenNode == null ? null : tokenNode.asText();
        AuthSession session = authService.resolveSession(token);
        if (session == null) {
            send(channel, Cmd.ERROR, Map.of("message", "token 无效"));
            return;
        }
        Long userId = session.getUserId();
        String deviceId = deviceNode == null ? "WEB-" + channel.id().asShortText() : deviceNode.asText();
        String role = session.getRole();
        channel.attr(USER_ID).set(userId);
        channel.attr(DEVICE_ID).set(deviceId);
        channel.attr(ROLE).set(role);
        sessionManager.register(userId, deviceId, channel);
        send(channel, Cmd.LOGIN_ACK,
                Map.of("userId", userId, "deviceId", deviceId, "role", role));
    }

    private void sendMessage(Channel channel, Packet packet) {
        Long userId = channel.attr(USER_ID).get();
        if (userId == null) {
            send(channel, Cmd.ERROR, Map.of("message", "请先登录"));
            return;
        }
        ChatMessage message = packet.bodyAs(ChatMessage.class);
        if (message == null) {
            send(channel, Cmd.ERROR, Map.of("message", "消息体为空"));
            return;
        }
        message.setFromUserId(userId);
        SendMessageResp response = messageApi.send(userId, message);
        send(channel, Cmd.MSG_SEND_ACK, response);
    }

    private void pull(Channel channel, Packet packet) {
        Long userId = channel.attr(USER_ID).get();
        if (userId == null) {
            send(channel, Cmd.ERROR, Map.of("message", "请先登录"));
            return;
        }
        PullMessageReq request = packet.bodyAs(PullMessageReq.class);
        if (request == null || request.getConversationId() == null) {
            send(channel, Cmd.ERROR, Map.of("message", "conversationId 不能为空"));
            return;
        }
        send(channel, Cmd.MSG_PULL_RESP, messageApi.pull(userId, request.getConversationId(),
                request.getLastSeq(), request.getLimit()));
    }

    private void ack(Channel channel, Packet packet) {
        Long userId = channel.attr(USER_ID).get();
        if (userId == null) {
            return;
        }
        AckReq request = packet.bodyAs(AckReq.class);
        if (request != null && request.getMsgId() != null) {
            messageApi.ack(userId, request.getMsgId(), request.getAckType());
        }
    }

    private void recall(Channel channel, Packet packet) {
        Long userId = channel.attr(USER_ID).get();
        if (userId == null) {
            return;
        }
        Map<String, Object> body = packet.bodyAs(Map.class);
        if (body != null && body.get("msgId") != null) {
            messageApi.recall(userId, String.valueOf(body.get("msgId")));
        }
    }

    private void edit(Channel channel, Packet packet) {
        Long userId = channel.attr(USER_ID).get();
        if (userId == null) {
            return;
        }
        Map<String, Object> body = packet.bodyAs(Map.class);
        if (body != null && body.get("msgId") != null && body.get("content") != null) {
            messageApi.edit(userId, String.valueOf(body.get("msgId")), String.valueOf(body.get("content")));
        }
    }

    private void typing(Channel channel, Packet packet) {
        Long userId = channel.attr(USER_ID).get();
        if (userId == null || groupService == null || typingSink == null) {
            return;
        }
        Map<String, Object> body = packet.bodyAs(Map.class);
        if (body == null || body.get("groupId") == null) {
            return;
        }
        long groupId;
        try {
            groupId = Long.parseLong(String.valueOf(body.get("groupId")));
        } catch (NumberFormatException e) {
            return;
        }
        if (!groupService.isMember(groupId, userId)) {
            return;
        }
        List<Long> targets = new ArrayList<>();
        for (GroupMember member : groupService.members(groupId)) {
            if (member.getUserId() != userId) {
                targets.add(member.getUserId());
            }
        }
        typingSink.pushTyping(targets, Map.of(
                "groupId", groupId,
                "userId", userId,
                "typing", body.get("typing") == null || Boolean.parseBoolean(String.valueOf(body.get("typing")))));
    }

    private void send(Channel channel, Cmd cmd, Object body) {
        channel.writeAndFlush(new TextWebSocketFrame(JsonUtils.toJson(Packet.of(cmd, body))));
    }
}
