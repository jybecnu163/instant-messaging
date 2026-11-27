package com.example.mall.model;

import java.math.BigDecimal;

/**
 * 订单模型。
 */
public class Order {

    private final String id;
    private final String orderNo;
    private final String productName;
    private final BigDecimal amount;
    private final String status;
    private final String createdAt;

    public Order(String id, String orderNo, String productName, BigDecimal amount,
                 String status, String createdAt) {
        this.id = id;
        this.orderNo = orderNo;
        this.productName = productName;
        this.amount = amount;
        this.status = status;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public String getProductName() {
        return productName;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getStatus() {
        return status;
    }

    public String getCreatedAt() {
        return createdAt;
    }
}
