package com.example.im.infra.route;

import java.util.Set;

public interface RouteRegistry {

    void register(long userId, String deviceId, String gatewayId);

    void unregister(long userId, String deviceId);

    Set<String> gatewayIds(long userId);
}
