package com.example.im.gateway.handler;

import com.example.im.protocol.Packet;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.websocketx.BinaryWebSocketFrame;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
@ChannelHandler.Sharable
public class BinaryFrameHandler extends SimpleChannelInboundHandler<BinaryWebSocketFrame> {

    private final PacketDispatcher dispatcher;

    public BinaryFrameHandler(PacketDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, BinaryWebSocketFrame frame) {
        byte[] bytes = new byte[frame.content().readableBytes()];
        frame.content().readBytes(bytes);
        String json = new String(bytes, StandardCharsets.UTF_8);
        dispatcher.dispatch(ctx, Packet.fromJson(json));
    }
}
