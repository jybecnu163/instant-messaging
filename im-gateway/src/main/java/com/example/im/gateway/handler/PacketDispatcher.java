package com.example.im.gateway.handler;

import com.example.im.auth.AuthService;
import com.example.im.common.JsonUtils;
import com.example.im.gateway.session.SessionManager;
import com.example.im.protocol.AckReq;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.Cmd;
import com.example.im.protocol.MessageApi;
import com.example.im.protocol.Packet;
import com.example.im.protocol.PullMessageReq;
import com.example.im.protocol.SendMessageResp;
import com.fasterxml.jackson.databind.JsonNode;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.util.AttributeKey;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class PacketDispatcher {

    public static final AttributeKey<Long> USER_ID = AttributeKey.valueOf("im.userId");
    public static final AttributeKey<String> DEVICE_ID = AttributeKey.valueOf("im.deviceId");

    private final AuthService authService;
    private final MessageApi messageApi;
    private final SessionManager sessionManager;

    public PacketDispatcher(AuthService authService,
                            MessageApi messageApi,
                            SessionManager sessionManager) {
        this.authService = authService;
        this.messageApi = messageApi;
        this.sessionManager = sessionManager;
    }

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
        Long userId = authService.resolve(token);
        if (userId == null) {
            send(channel, Cmd.ERROR, Map.of("message", "token 无效"));
            return;
        }
        String deviceId = deviceNode == null ? "WEB-" + channel.id().asShortText() : deviceNode.asText();
        channel.attr(USER_ID).set(userId);
        channel.attr(DEVICE_ID).set(deviceId);
        sessionManager.register(userId, deviceId, channel);
        send(channel, Cmd.LOGIN_ACK, Map.of("userId", userId, "deviceId", deviceId));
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

    private void send(Channel channel, Cmd cmd, Object body) {
        channel.writeAndFlush(new TextWebSocketFrame(JsonUtils.toJson(Packet.of(cmd, body))));
    }
}
