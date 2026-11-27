package com.example.mall.service;

import com.example.mall.model.Order;
import com.example.mall.model.Product;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 商城演示数据：使用内存数据模拟商品与订单，保证外部系统可独立运行。
 */
@Service
public class MallDataService {

    private final List<Product> products = List.of(
            new Product("P1001", "无线降噪耳机", new BigDecimal("899.00"), "数码",
                    "主动降噪，续航 30 小时", "🎧"),
            new Product("P1002", "机械键盘 87 键", new BigDecimal("459.00"), "数码",
                    "热插拔轴体，三模连接", "⌨️"),
            new Product("P1003", "轻量登山背包", new BigDecimal("329.00"), "户外",
                    "28L 容量，防泼水面料", "🎒"),
            new Product("P1004", "智能台灯", new BigDecimal("259.00"), "家居",
                    "无级调光，护眼光效", "💡"));

    private final List<Order> orders = List.of(
            new Order("O20260001", "SO20261120001", "无线降噪耳机",
                    new BigDecimal("899.00"), "已发货", "2026-11-20 10:24"),
            new Order("O20260002", "SO20261122002", "机械键盘 87 键",
                    new BigDecimal("459.00"), "待发货", "2026-11-22 15:08"),
            new Order("O20260003", "SO20261125003", "轻量登山背包",
                    new BigDecimal("329.00"), "已完成", "2026-11-25 09:41"));

    private final Map<String, String> sessions = new ConcurrentHashMap<>();

    public List<Product> products() {
        return products;
    }

    public Optional<Product> product(String id) {
        return products.stream().filter(p -> p.getId().equals(id)).findFirst();
    }

    public List<Order> orders() {
        return orders;
    }

    public Optional<Order> order(String id) {
        return orders.stream().filter(o -> o.getId().equals(id)).findFirst();
    }

    public void saveSession(String token, String username) {
        sessions.put(token, username);
    }

    public String resolveSession(String token) {
        return token == null ? null : sessions.get(token);
    }
}
