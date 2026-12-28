package com.shopapi.order;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Entity
@Table(name = "orders")
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false)
    private Integer customerId;

    @Column(nullable = false)
    private String productName;

    @Column(nullable = false)
    private int quantity;

    @Column(
        name = "total_price",
        nullable = false,
        precision = 12,
        scale = 2
    )
    private BigDecimal totalPrice;

    @Column(nullable = false)
    private String status;

    public Order() {
    }

    public Order(Integer id, Integer customerId, String productName, int quantity, BigDecimal totalPrice, String status) {
        this.id = id;
        this.customerId = customerId;
        this.productName = productName;
        this.quantity = quantity;
        setTotalPrice(totalPrice);
        this.status = status;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }


    public Integer getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Integer customerId) {
        this.customerId = customerId;
    }


    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }


    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }


    public BigDecimal getTotalPrice() {
        return totalPrice;
    }


    public void setTotalPrice(BigDecimal totalPrice) {

        if (totalPrice == null) {
            throw new IllegalArgumentException(
                "Total price cannot be null"
            );
        }

        if (totalPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                "Total price cannot be negative"
            );
        }

        BigDecimal normalizedTotal;

        try {
            normalizedTotal = totalPrice.setScale(
                2, RoundingMode.UNNECESSARY
            );
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(
                "Total price cannot have more than two decimal places"
            );
        }

        if (normalizedTotal.precision() > 12) {
            throw new IllegalArgumentException(
                "Total price exceeds maximum supported value"
            );
        }

        this.totalPrice = normalizedTotal;
    }


    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
