package com.shopapi.product;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Entity
@Table(name = "products")
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private int stockQuantity;

    public Product() {
    }

    public Product(Integer id, String name, BigDecimal price, int stockQuantity) {
        this.id = id;
        this.name = name;
        setPrice(price);
        setStockQuantity(stockQuantity);
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }


    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }


    public BigDecimal getPrice() {
        return price;
    }


public void setPrice(BigDecimal price) {
    if (price == null) {
        throw new IllegalArgumentException(
            "Price cannot be null"
        );
    }

    if (price.compareTo(BigDecimal.ZERO) < 0) {
        throw new IllegalArgumentException(
            "Price cannot be negative"
        );
    }

    BigDecimal normalizedPrice;

    try {
        normalizedPrice = price.setScale(
            2, RoundingMode.UNNECESSARY
        );
    } catch (ArithmeticException e) {
        throw new IllegalArgumentException(
            "Price cannot have more than two decimal places"
        );
    }

    if (normalizedPrice.precision() > 12) {
        throw new IllegalArgumentException(
            "Price exceeds maximum supported value"
        );
    }

    this.price = normalizedPrice;
}



    public int getStockQuantity() {
        return stockQuantity;
    }

    public void setStockQuantity(int stockQuantity) {
        if (stockQuantity < 0) {
            throw new IllegalArgumentException("Stock quantity cannot be negative.");
        }

        this.stockQuantity = stockQuantity;
    }
}