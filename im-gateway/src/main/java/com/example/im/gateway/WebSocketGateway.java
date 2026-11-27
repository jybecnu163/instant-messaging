package com.example.im.gateway;

import com.example.im.gateway.handler.BinaryFrameHandler;
import com.example.im.gateway.handler.PacketDispatcher;
import com.example.im.gateway.handler.TextFrameHandler;
import com.example.im.gateway.session.SessionManager;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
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

/**
 * Netty WebSocket 网关启动器。
 *
 * <p>实现 {@link ApplicationRunner} 以便在 Spring 容器就绪后启动独立端口的 WebSocket 服务；
 * 实现 {@link AutoCloseable} 以便在应用关闭时优雅释放 boss/worker 线程组和监听通道。
 * 文本帧与二进制帧分别交给 {@link TextFrameHandler} 和 {@link BinaryFrameHandler} 处理，
 * 连接断开时由内部的 {@link ConnectionLifecycleHandler} 从会话注册表移除。</p>
 */
@Component
public class WebSocketGateway implements ApplicationRunner, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(WebSocketGateway.class);

    /** 是否启动嵌入式网关；测试环境通常关闭。 */
    @Value("${im.gateway.enabled:true}")
    private boolean enabled;

    /** WebSocket 监听端口。 */
    @Value("${im.gateway.port:8081}")
    private int port;

    /** WebSocket 握手路径。 */
    @Value("${im.gateway.path:/ws}")
    private String path;

    /** JSON 文本帧处理器。 */
    private final TextFrameHandler textFrameHandler;
    /** 二进制协议帧处理器（预留给 APP Protobuf）。 */
    private final BinaryFrameHandler binaryFrameHandler;
    /** 在线会话注册表，连接断开时使用。 */
    private final SessionManager sessionManager;
    /** 接收连接的 boss 线程组。 */
    private EventLoopGroup bossGroup;
    /** 处理读写事件的 worker 线程组。 */
    private EventLoopGroup workerGroup;
    /** 服务端监听通道，关闭时用于主动释放端口。 */
    private Channel serverChannel;

    /**
     * 创建网关实例并注入帧处理器与会话注册表。
     *
     * @param textFrameHandler    Web 端 JSON 文本帧处理器
     * @param binaryFrameHandler  二进制帧处理器
     * @param sessionManager      在线会话管理器
     */
    public WebSocketGateway(TextFrameHandler textFrameHandler,
                            BinaryFrameHandler binaryFrameHandler,
                            SessionManager sessionManager) {
        this.textFrameHandler = textFrameHandler;
        this.binaryFrameHandler = binaryFrameHandler;
        this.sessionManager = sessionManager;
    }

    /**
     * 启动 Netty 服务：配置 HTTP/WebSocket 编解码、空闲检测、帧处理器和连接生命周期处理器。
     *
     * <p>端口绑定使用同步等待，启动失败时保留中断状态并抛出 {@link IllegalStateException}。</p>
     *
     * @param args Spring 应用参数，当前未使用
     */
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
                                    // HTTP 编解码与聚合，用于完成 WebSocket 握手前的 HTTP 请求
                                    new HttpServerCodec(),
                                    new HttpObjectAggregator(65536),
                                    // WebSocket 协议升级，path 与前端连接地址保持一致
                                    new WebSocketServerProtocolHandler(path),
                                    // 90 秒无任何读写时触发空闲事件，由帧处理器统一关闭连接
                                    new IdleStateHandler(0, 0, 90),
                                    // JSON 文本帧与预留二进制帧的业务处理
                                    textFrameHandler,
                                    binaryFrameHandler,
                                    // 连接断开时从 SessionManager 移除在线会话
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

    /**
     * 关闭网关：先关闭监听通道，再优雅停止 worker 与 boss 线程组。
     */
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

    /**
     * 连接生命周期处理器：只在连接失效时清理 userId/deviceId 对应的在线会话。
     */
    private static class ConnectionLifecycleHandler extends ChannelDuplexHandler {

        /** 在线会话注册表。 */
        private final SessionManager sessionManager;

        ConnectionLifecycleHandler(SessionManager sessionManager) {
            this.sessionManager = sessionManager;
        }

        /**
         * 从 Channel 属性中取出登录时写入的用户与设备信息，注销会话后继续传播事件。
         */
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
