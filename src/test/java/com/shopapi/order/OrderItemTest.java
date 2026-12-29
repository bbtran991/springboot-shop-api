
package com.shopapi.order;

import com.shopapi.product.Product;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class OrderItemTest {

    private Product createProduct() {
        return new Product(
            1,
            "Flash Sale Product",
            new BigDecimal("19.99"),
            10
        );
    }

    @Test
    void calculatesSubtotalCorrectly() {
        OrderItem item = new OrderItem(
            new Order(),
            createProduct(),
            3
        );

        assertEquals(
            new BigDecimal("59.97"),
            item.getSubtotal()
        );
    }

    @Test
    void rejectsZeroQuantity() {
        assertThrows(
            IllegalArgumentException.class,
            () -> new OrderItem(
                new Order(),
                createProduct(),
                0
            )
        );
    }

    @Test
    void rejectsNegativeQuantity() {
        assertThrows(
            IllegalArgumentException.class,
            () -> new OrderItem(
                new Order(),
                createProduct(),
                -1
            )
        );
    }

    @Test
    void preservesHistoricalUnitPrice() {
        Product product = createProduct();

        OrderItem item = new OrderItem(
            new Order(),
            product,
            2
        );

        product.setPrice(
            new BigDecimal("29.99")
        );

        assertEquals(
            new BigDecimal("19.99"),
            item.getUnitPrice()
        );

        assertEquals(
            new BigDecimal("39.98"),
            item.getSubtotal()
        );
    }

    @Test
    void preservesHistoricalProductName() {
        Product product = createProduct();

        OrderItem item = new OrderItem(
            new Order(),
            product,
            1
        );

        product.setName("New Product Name");

        assertEquals(
            "Flash Sale Product",
            item.getProductName()
        );
    }

    @Test
    void rejectsSubtotalOverflow() {
        Product product = new Product(
            1,
            "Expensive Product",
            new BigDecimal("9999999999.99"),
            10
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> new OrderItem(
                new Order(),
                product,
                2
            )
        );
    }
}
