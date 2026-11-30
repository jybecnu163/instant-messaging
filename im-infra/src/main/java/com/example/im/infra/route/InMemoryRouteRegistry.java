package com.example.im.infra.route;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Primary
@Component
public class InMemoryRouteRegistry implements RouteRegistry {

    /**
     * 当前它不是用来存消息、会话或未读数的，而是给多网关路由预留的抽象：
     * <p>
     * register()：设备上线时记录用户设备属于哪个网关
     * unregister()：设备断开时删除路由
     * gatewayIds()：查询用户在哪些网关上有在线设备
     * 目前 SessionManager 会在连接建立和断开时更新它：
     */
    private final Map<Long, Map<String, String>> routes = new ConcurrentHashMap<>();

    @Override
    public void register(long userId, String deviceId, String gatewayId) {
        routes.computeIfAbsent(userId, k -> new ConcurrentHashMap<>()).put(deviceId, gatewayId);
    }

    @Override
    public void unregister(long userId, String deviceId) {
        Map<String, String> devices = routes.get(userId);
        if (devices == null) {
            return;
        }
        devices.remove(deviceId);
        if (devices.isEmpty()) {
            routes.remove(userId);
        }
    }

    @Override
    public int onlineDeviceCount(long userId) {
        Map<String, String> devices = routes.get(userId);
        return devices == null ? 0 : devices.size();
    }

    @Override
    public Set<String> gatewayIds(long userId) {
        Map<String, String> devices = routes.get(userId);
        if (devices == null || devices.isEmpty()) {
            return Collections.emptySet();
        }
        return new HashSet<>(devices.values());
    }
    /**
     * 它现在是“为未来 Redis / 多网关部署准备的本地路由表实现”，当前单进程版本中只是被写入和维护，真正推送还没有依赖它来跨网关转发。
     *
     * 特点：
     *
     * 使用 ConcurrentHashMap，线程安全
     * 数据只在当前 JVM 内存中
     * 服务重启后路由信息丢失
     * 多实例部署时各实例之间不共享
     * 当前没有 TTL / 过期清理机制，依赖 WebSocket 断开回调调用 unregister() 清理
     */
}
