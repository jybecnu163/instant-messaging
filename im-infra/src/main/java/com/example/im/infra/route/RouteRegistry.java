package com.example.im.infra.route;

import java.util.Set;

public interface RouteRegistry {

    void register(long userId, String deviceId, String gatewayId);

    void unregister(long userId, String deviceId);

    Set<String> gatewayIds(long userId);

    /**
     * 在线设备数；默认按是否有网关路由粗判，本地实现会返回真实设备数。
     */
    default int onlineDeviceCount(long userId) {
        return gatewayIds(userId).isEmpty() ? 0 : 1;
    }
}
