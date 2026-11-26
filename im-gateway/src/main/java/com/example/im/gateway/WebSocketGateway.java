package com.example.im.gateway;

import com.example.im.gateway.handler.BinaryFrameHandler;
import com.example.im.gateway.handler.PacketDispatcher;
import com.example.im.gateway.handler.TextFrameHandler;
import com.example.im.gateway.session.SessionManager;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.timeout.IdleStateHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class WebSocketGateway implements ApplicationRunner, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(WebSocketGateway.class);

    @Value("${im.gateway.enabled:true}")
    private boolean enabled;

    @Value("${im.gateway.port:8081}")
    private int port;

    @Value("${im.gateway.path:/ws}")
    private String path;

    private final TextFrameHandler textFrameHandler;
    private final BinaryFrameHandler binaryFrameHandler;
    private final SessionManager sessionManager;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;

    public WebSocketGateway(TextFrameHandler textFrameHandler,
                            BinaryFrameHandler binaryFrameHandler,
                            SessionManager sessionManager) {
        this.textFrameHandler = textFrameHandler;
        this.binaryFrameHandler = binaryFrameHandler;
        this.sessionManager = sessionManager;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("WebSocket 网关已禁用");
            return;
        }
        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();
        try {
            ServerBootstrap bootstrap = new ServerBootstrap();
            bootstrap.group(bossGroup, workerGroup)
                    .channel(NioServerSocketChannel.class)
                    .childOption(ChannelOption.TCP_NODELAY, true)
                    .childHandler(new ChannelInitializer<SocketChannel>() {
                        @Override
                        protected void initChannel(SocketChannel ch) {
                            ch.pipeline().addLast(
                                    new HttpServerCodec(),
                                    new HttpObjectAggregator(65536),
                                    new WebSocketServerProtocolHandler(path),
                                    new IdleStateHandler(0, 0, 90),
                                    textFrameHandler,
                                    binaryFrameHandler,
                                    new ConnectionLifecycleHandler(sessionManager));
                        }
                    });
            serverChannel = bootstrap.bind(port).sync().channel();
            log.info("WebSocket 网关已启动: ws://localhost:{}{}", port, path);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("WebSocket 网关启动失败", e);
        }
    }

    @Override
    public void close() {
        if (serverChannel != null) {
            serverChannel.close();
        }
        if (workerGroup != null) {
            workerGroup.shutdownGracefully();
        }
        if (bossGroup != null) {
            bossGroup.shutdownGracefully();
        }
    }

    private static class ConnectionLifecycleHandler extends ChannelDuplexHandler {

        private final SessionManager sessionManager;

        ConnectionLifecycleHandler(SessionManager sessionManager) {
            this.sessionManager = sessionManager;
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            Long userId = ctx.channel().attr(PacketDispatcher.USER_ID).get();
            String deviceId = ctx.channel().attr(PacketDispatcher.DEVICE_ID).get();
            if (userId != null && deviceId != null) {
                sessionManager.unregister(userId, deviceId, ctx.channel());
            }
            ctx.fireChannelInactive();
        }
    }
}
