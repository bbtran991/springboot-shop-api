
package com.shopapi.order;

import com.shopapi.product.Product;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class OrderRelationshipTest {

    private Product createProduct() {
        return new Product(
            1,
            "Flash Sale Product",
            new BigDecimal("19.99"),
            10
        );
    }

    @Test
    void newOrderHasEmptyItems() {
        Order order = new Order();

        assertTrue(order.getItems().isEmpty());
    }

    @Test
    void addsItemToOrder() {
        Order order = new Order();

        OrderItem item = new OrderItem(
            order,
            createProduct(),
            2
        );

        order.addItem(item);

        assertEquals(1, order.getItems().size());
        assertSame(item, order.getItems().get(0));
        assertSame(order, item.getOrder());
    }

    @Test
    void supportsMultipleOrderItems() {
        Order order = new Order();

        Product product1 = createProduct();

        Product product2 = new Product(
            2,
            "Keyboard",
            new BigDecimal("39.99"),
            5
        );

        OrderItem item1 = new OrderItem(
            order,
            product1,
            2
        );

        OrderItem item2 = new OrderItem(
            order,
            product2,
            1
        );

        order.addItem(item1);
        order.addItem(item2);

        assertEquals(2, order.getItems().size());
    }

    @Test
    void rejectsNullOrderItem() {
        Order order = new Order();

        assertThrows(
            IllegalArgumentException.class,
            () -> order.addItem(null)
        );
    }

    @Test
    void rejectsItemBelongingToDifferentOrder() {
        Order order1 = new Order();
        Order order2 = new Order();

        OrderItem item = new OrderItem(
            order1,
            createProduct(),
            1
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> order2.addItem(item)
        );
    }

    @Test
    void rejectsDuplicateOrderItem() {
        Order order = new Order();

        OrderItem item = new OrderItem(
            order,
            createProduct(),
            1
        );

        order.addItem(item);

        assertThrows(
            IllegalArgumentException.class,
            () -> order.addItem(item)
        );
    }

    @Test
    void preventsExternalModificationOfItems() {
        Order order = new Order();

        OrderItem item = new OrderItem(
            order,
            createProduct(),
            1
        );

        order.addItem(item);

        assertThrows(
            UnsupportedOperationException.class,
            () -> order.getItems().clear()
        );

        assertEquals(1, order.getItems().size());
    }
}

