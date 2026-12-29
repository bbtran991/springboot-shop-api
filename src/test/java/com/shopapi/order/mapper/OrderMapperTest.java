
package com.shopapi.order.mapper;

import com.shopapi.order.Order;
import com.shopapi.order.OrderItem;
import com.shopapi.product.Product;

import com.shopapi.order.dto.OrderResponse;
import com.shopapi.order.dto.OrderItemResponse;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class OrderMapperTest {

    private final OrderMapper mapper = new OrderMapper();

    private Order createOrder() {

        return new Order(
            1,
            100,
            "Test Product",
            3,
            new BigDecimal("59.97"),
            "PENDING"
        );
    }

    private Product createProduct() {

        return new Product(
            2,
            "Keyboard",
            new BigDecimal("19.99"),
            10
        );
    }

    @Test
    void toResponse_mapsOrderIdAndCustomerId() {

        Order order = createOrder();

        OrderResponse response = mapper.toResponse(order);

        assertEquals(1, response.id());
        assertEquals(100, response.customerId());
    }

    @Test
    void toResponse_preservesOrderStatus() {

        OrderResponse response =
            mapper.toResponse(createOrder());

        assertEquals("PENDING", response.status());
    }

    @Test
    void toResponse_preservesTotalPrice() {

        OrderResponse response =
            mapper.toResponse(createOrder());

        assertEquals(
            new BigDecimal("59.97"),
            response.totalPrice()
        );
    }

    @Test
    void toResponse_emptyOrderHasEmptyItems() {

        OrderResponse response =
            mapper.toResponse(createOrder());

        assertNotNull(response.items());
        assertTrue(response.items().isEmpty());
    }

    @Test
    void toItemResponse_mapsProductInformation() {

        Order order = createOrder();
        Product product = createProduct();

        OrderItem item = new OrderItem(order, product, 3);

        OrderItemResponse response =
            mapper.toItemResponse(item);

        assertEquals(2, response.productId());
        assertEquals("Keyboard", response.productName());
        assertEquals(3, response.quantity());
    }

    @Test
    void toItemResponse_preservesMonetaryPrecision() {

        OrderItem item = new OrderItem(
            createOrder(),
            createProduct(),
            3
        );

        OrderItemResponse response =
            mapper.toItemResponse(item);

        assertEquals(
            new BigDecimal("19.99"),
            response.unitPrice()
        );

        assertEquals(
            new BigDecimal("59.97"),
            response.subtotal()
        );
    }

    @Test
    void toResponse_mapsMultipleOrderItems() {

        Order order = createOrder();

        order.addItem(
            new OrderItem(order, createProduct(), 1)
        );

        order.addItem(
            new OrderItem(order, createProduct(), 2)
        );

        OrderResponse response = mapper.toResponse(order);

        assertEquals(2, response.items().size());
        assertEquals(1, response.items().get(0).quantity());
        assertEquals(2, response.items().get(1).quantity());
    }

    @Test
    void toItemResponse_preservesHistoricalPrice() {

        Product product = createProduct();

        OrderItem item = new OrderItem(
            createOrder(),
            product,
            3
        );

        product.setPrice(new BigDecimal("29.99"));

        OrderItemResponse response =
            mapper.toItemResponse(item);

        assertEquals(
            new BigDecimal("19.99"),
            response.unitPrice()
        );

        assertEquals(
            new BigDecimal("59.97"),
            response.subtotal()
        );
    }

    @Test
    void toResponse_itemsCannotBeModified() {

        Order order = createOrder();

        order.addItem(
            new OrderItem(order, createProduct(), 3)
        );

        OrderResponse response = mapper.toResponse(order);

        assertThrows(
            UnsupportedOperationException.class,
            () -> response.items().clear()
        );
    }

    @Test
    void toResponse_preservesHistoricalProductName() {

        Product product = createProduct();

        OrderItem item = new OrderItem(
            createOrder(),
            product,
            3
        );

        product.setName("New Keyboard Name");

        OrderItemResponse response =
            mapper.toItemResponse(item);

        assertEquals("Keyboard", response.productName());
    }
}

