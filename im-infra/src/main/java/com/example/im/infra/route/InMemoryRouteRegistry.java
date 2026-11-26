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
    public Set<String> gatewayIds(long userId) {
        Map<String, String> devices = routes.get(userId);
        if (devices == null || devices.isEmpty()) {
            return Collections.emptySet();
        }
        return new HashSet<>(devices.values());
    }
}
