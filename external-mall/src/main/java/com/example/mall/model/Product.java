package com.example.mall.model;

import java.math.BigDecimal;

/**
 * 商品模型。
 */
public class Product {

    private final String id;
    private final String name;
    private final BigDecimal price;
    private final String category;
    private final String description;
    private final String emoji;

    public Product(String id, String name, BigDecimal price, String category,
                   String description, String emoji) {
        this.id = id;
        this.name = name;
        this.price = price;
        this.category = category;
        this.description = description;
        this.emoji = emoji;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public String getCategory() {
        return category;
    }

    public String getDescription() {
        return description;
    }

    public String getEmoji() {
        return emoji;
    }
}
