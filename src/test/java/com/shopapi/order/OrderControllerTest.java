
package com.shopapi.order;

import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.OrderResponse;
import com.shopapi.order.dto.OrderItemResponse;

import com.shopapi.order.exception.InsufficientStockException;
import com.shopapi.order.exception.ProductNotFoundException;
import com.shopapi.idempotency.IdempotentCheckoutService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;


import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.shopapi.idempotency.IdempotencyConflictException;
import static org.mockito.ArgumentMatchers.eq;

@WebMvcTest(OrderController.class)
public class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private IdempotentCheckoutService idempotentCheckoutService;

    // ========================================
    // EXISTING GET TESTS
    // ========================================

    @Test
    void getOrderById_existingOrder_returns200AndJsonBody()
            throws Exception {

        Order order = new Order(
            1,
            1,
            "iPad",
            2,
            new BigDecimal("599.98"),
            "PENDING"
        );

        when(orderService.getOrderById(1))
            .thenReturn(order);

        mockMvc.perform(get("/api/orders/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.customerId").value(1))
            .andExpect(jsonPath("$.productName").value("iPad"))
            .andExpect(jsonPath("$.quantity").value(2))
            .andExpect(jsonPath("$.totalPrice").value(599.98))
            .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void getOrderById_unknownOrder_returns404()
            throws Exception {

        when(orderService.getOrderById(999))
            .thenReturn(null);

        mockMvc.perform(get("/api/orders/999"))
            .andExpect(status().isNotFound());
    }

    // ========================================
    // NEW POST TESTS
    // ========================================

    @Test
    void createOrder_validRequest_returns201()
            throws Exception {

        OrderItemResponse item =
            new OrderItemResponse(
                1,
                1,
                "iPhone",
                1,
                new BigDecimal("799.99"),
                new BigDecimal("799.99")
            );

        OrderResponse response =
            new OrderResponse(
                1,
                1,
                "PENDING",
                new BigDecimal("799.99"),
                List.of(item)
            );

        when(orderService.placeOrder(
                any(CreateOrderRequest.class)
        )).thenReturn(response);

        mockMvc.perform(
            post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "customerId": 1,
                        "items": [
                            {
                                "productId": 1,
                                "quantity": 1
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(1))
        .andExpect(jsonPath("$.status").value("PENDING"))
        .andExpect(jsonPath("$.totalPrice").value(799.99))
        .andExpect(jsonPath("$.items[0].productId").value(1))
        .andExpect(jsonPath("$.items[0].quantity").value(1));

        verify(orderService)
            .placeOrder(any(CreateOrderRequest.class));
    }

    @Test
    void createOrder_zeroQuantity_returns400()
            throws Exception {

        mockMvc.perform(
            post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "customerId": 1,
                        "items": [
                            {
                                "productId": 1,
                                "quantity": 0
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code")
            .value("VALIDATION_FAILED"));

        verifyNoInteractions(orderService);
    }

    @Test
    void createOrder_negativeQuantity_returns400()
            throws Exception {

        mockMvc.perform(
            post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "customerId": 1,
                        "items": [
                            {
                                "productId": 1,
                                "quantity": -1
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code")
            .value("VALIDATION_FAILED"));

        verifyNoInteractions(orderService);
    }

    @Test
    void createOrder_emptyItems_returns400()
            throws Exception {

        mockMvc.perform(
            post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "customerId": 1,
                        "items": []
                    }
                    """)
        )
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code")
            .value("VALIDATION_FAILED"));

        verifyNoInteractions(orderService);
    }

    @Test
    void createOrder_missingCustomerId_returns400()
            throws Exception {

        mockMvc.perform(
            post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "items": [
                            {
                                "productId": 1,
                                "quantity": 1
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code")
            .value("VALIDATION_FAILED"));

        verifyNoInteractions(orderService);
    }

    @Test
    void createOrder_productNotFound_returns404()
            throws Exception {

        when(orderService.placeOrder(
            any(CreateOrderRequest.class)
        )).thenThrow(
            new ProductNotFoundException(999)
        );

        mockMvc.perform(
            post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "customerId": 1,
                        "items": [
                            {
                                "productId": 999,
                                "quantity": 1
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code")
            .value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void createOrder_insufficientStock_returns409()
            throws Exception {

        when(orderService.placeOrder(
            any(CreateOrderRequest.class)
        )).thenThrow(
            new InsufficientStockException(1, 4, 3)
        );

        mockMvc.perform(
            post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "customerId": 1,
                        "items": [
                            {
                                "productId": 1,
                                "quantity": 4
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code")
            .value("INSUFFICIENT_STOCK"))
        .andExpect(jsonPath("$.details.requestedQuantity")
            .value("4"))
        .andExpect(jsonPath("$.details.availableQuantity")
            .value("3"));
    }

    @Test
    void createOrder_numericOverflow_returns400()
            throws Exception {

        when(orderService.placeOrder(
            any(CreateOrderRequest.class)
        )).thenThrow(
            new ArithmeticException("integer overflow")
        );

        mockMvc.perform(
            post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "customerId": 1,
                        "items": [
                            {
                                "productId": 1,
                                "quantity": 2147483647
                            },
                            {
                                "productId": 1,
                                "quantity": 1
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code")
            .value("NUMERIC_OVERFLOW"));
    }

    @Test
    void createOrder_withIdempotencyKey_returnsOriginalOrder()
            throws Exception {

        String key = "checkout-test-001";

        OrderResponse response = new OrderResponse(
            101,
            1,
            "PENDING",
            new BigDecimal("19.99"),
            List.of(
                new OrderItemResponse(
                    1,
                    3,
                    "Test Product",
                    1,
                    new BigDecimal("19.99"),
                    new BigDecimal("19.99")
                )
            )
        );

        when(idempotentCheckoutService.checkout(
            eq(key),
            any(CreateOrderRequest.class)
        )).thenReturn(response);

        String body = """
            {
                "customerId": 1,
                "items": [
                    {
                        "productId": 3,
                        "quantity": 1
                    }
                ]
            }
            """;

        for (int i = 0; i < 2; i++) {

            mockMvc.perform(
                post("/api/orders")
                    .header("Idempotency-Key", key)
                    .contentType("application/json")
                    .content(body)
            )
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(101))
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.totalPrice").value(19.99));
        }

        verify(idempotentCheckoutService, times(2))
            .checkout(
                eq(key),
                any(CreateOrderRequest.class)
            );

        verify(orderService, never())
            .placeOrder(any(CreateOrderRequest.class));
    }


    @Test
    void createOrder_idempotencyConflict_returns409()
            throws Exception {

        String key = "checkout-conflict-001";

        when(idempotentCheckoutService.checkout(
            eq(key),
            any(CreateOrderRequest.class)
        )).thenThrow(
            new IdempotencyConflictException()
        );

        mockMvc.perform(
            post("/api/orders")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content("""
                    {
                        "customerId": 1,
                        "items": [
                            {
                                "productId": 3,
                                "quantity": 5
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.code")
                .value("IDEMPOTENCY_CONFLICT")
        );

        verify(orderService, never())
            .placeOrder(any(CreateOrderRequest.class));
    }


    @Test
    void createOrder_invalidIdempotencyKey_returns400()
            throws Exception {

        String invalidKey = "invalid key!";

        when(idempotentCheckoutService.checkout(
            eq(invalidKey),
            any(CreateOrderRequest.class)
        )).thenThrow(
            new IllegalArgumentException(
                "Invalid idempotency key."
            )
        );

        mockMvc.perform(
            post("/api/orders")
                .header("Idempotency-Key", invalidKey)
                .contentType("application/json")
                .content("""
                    {
                        "customerId": 1,
                        "items": [
                            {
                                "productId": 3,
                                "quantity": 1
                            }
                        ]
                    }
                    """)
        )
        .andExpect(status().isBadRequest());

        verify(idempotentCheckoutService)
            .checkout(
                eq(invalidKey),
                any(CreateOrderRequest.class)
            );

        verify(orderService, never())
            .placeOrder(any(CreateOrderRequest.class));
    }

}
