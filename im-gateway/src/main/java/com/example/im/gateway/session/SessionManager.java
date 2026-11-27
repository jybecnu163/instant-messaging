package com.example.im.gateway.session;

import com.example.im.infra.route.RouteRegistry;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.Cmd;
import com.example.im.protocol.GroupEventSink;
import com.example.im.protocol.MessageSink;
import com.example.im.protocol.Packet;
import io.netty.channel.Channel;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.util.concurrent.GlobalEventExecutor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话管理器：维护 userId 到 Netty ChannelGroup 的映射，并向在线设备推送消息 / 群事件。
 */
@Component
public class SessionManager implements MessageSink, GroupEventSink {

    public static final String GATEWAY_ID = "local-gateway";

    private final Map<Long, ChannelGroup> sessions = new ConcurrentHashMap<>();
    private final RouteRegistry routeRegistry;

    public SessionManager(RouteRegistry routeRegistry) {
        this.routeRegistry = routeRegistry;
    }

    public void register(long userId, String deviceId, Channel channel) {
        sessions.computeIfAbsent(userId, id -> new DefaultChannelGroup(GlobalEventExecutor.INSTANCE)).add(channel);
        routeRegistry.register(userId, deviceId, GATEWAY_ID);
    }

    public void unregister(long userId, String deviceId, Channel channel) {
        ChannelGroup group = sessions.get(userId);
        if (group != null) {
            group.remove(channel);
            if (group.isEmpty()) {
                sessions.remove(userId);
            }
        }
        routeRegistry.unregister(userId, deviceId);
    }

    @Override
    public void push(long userId, ChatMessage message) {
        pushPacket(userId, Packet.of(Cmd.MSG_PUSH, message));
    }

    @Override
    public void groupUpdated(long userId) {
        pushPacket(userId, Packet.of(Cmd.GROUP_UPDATE,
                java.util.Map.of("timestamp", System.currentTimeMillis())));
    }

    private void pushPacket(long userId, Packet packet) {
        ChannelGroup group = sessions.get(userId);
        if (group == null || group.isEmpty()) {
            return;
        }
        group.writeAndFlush(new TextWebSocketFrame(packet.toJson()));
    }

    public int onlineDevices(long userId) {
        ChannelGroup group = sessions.get(userId);
        return group == null ? 0 : group.size();
    }
}
