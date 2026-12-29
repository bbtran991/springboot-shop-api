
package com.shopapi.order;

import com.shopapi.product.Product;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(nullable = false)
    private int quantity;

    @Column(
        name = "unit_price",
        nullable = false,
        precision = 12,
        scale = 2
    )
    private BigDecimal unitPrice;

    @Column(
        nullable = false,
        precision = 12,
        scale = 2
    )
    private BigDecimal subtotal;

    protected OrderItem() {
    }

    public OrderItem(
            Order order,
            Product product,
            int quantity
    ) {
        this.order = Objects.requireNonNull(order);
        this.product = Objects.requireNonNull(product);

        if (quantity <= 0) {
            throw new IllegalArgumentException(
                "Quantity must be greater than zero"
            );
        }

        this.productName = product.getName();
        this.quantity = quantity;

        this.unitPrice = Objects.requireNonNull(
            product.getPrice()
        ).setScale(2, RoundingMode.UNNECESSARY);

        if (unitPrice.signum() < 0
                || unitPrice.precision() > 12) {
            throw new IllegalArgumentException(
                "Invalid unit price"
            );
        }

        this.subtotal = unitPrice.multiply(
            BigDecimal.valueOf(quantity)
        );

        if (subtotal.precision() > 12) {
            throw new IllegalArgumentException(
                "Subtotal exceeds monetary precision"
            );
        }
    }

    public Integer getId() {
        return id;
    }

    public Order getOrder() {
        return order;
    }

    public Product getProduct() {
        return product;
    }

    public String getProductName() {
        return productName;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }
}

