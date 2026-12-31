
package com.shopapi.integration;

import com.shopapi.idempotency.IdempotentCheckoutService;
import com.shopapi.idempotency.IdempotencyConflictException;

import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.CreateOrderItemRequest;
import com.shopapi.order.dto.OrderResponse;

import com.shopapi.order.exception.InsufficientStockException;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    properties = "shopapi.inventory.strategy=ATOMIC"
)
@ActiveProfiles("integration")
class IdempotencyIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("shopapi_idempotency_test")
            .withUsername("test_user")
            .withPassword("test_password");

    @Autowired
    private IdempotentCheckoutService checkoutService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ========================================
    // DATABASE HELPERS
    // ========================================

    private Integer insertProduct(int stock) {

        return jdbcTemplate.queryForObject(
            """
            INSERT INTO products (
                name,
                price,
                stock_quantity
            )
            VALUES (?, ?, ?)
            RETURNING id
            """,
            Integer.class,
            "Idempotency-Test-" + UUID.randomUUID(),
            new BigDecimal("19.99"),
            stock
        );
    }

    private int getStock(Integer productId) {

        return jdbcTemplate.queryForObject(
            """
            SELECT stock_quantity
            FROM products
            WHERE id = ?
            """,
            Integer.class,
            productId
        );
    }

    private long countOrders(Integer productId) {

        return jdbcTemplate.queryForObject(
            """
            SELECT COUNT(DISTINCT order_id)
            FROM order_items
            WHERE product_id = ?
            """,
            Long.class,
            productId
        );
    }

    private long countKeys(String key) {

        return jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM idempotency_records
            WHERE customer_id = 1
              AND idempotency_key = ?
            """,
            Long.class,
            key
        );
    }

    private CreateOrderRequest request(
            Integer productId,
            int quantity
    ) {

        return new CreateOrderRequest(
            1,
            List.of(
                new CreateOrderItemRequest(
                    productId,
                    quantity
                )
            )
        );
    }

    // ========================================
    // TEST 1: RETRY SAME REQUEST
    // ========================================

    @Test
    void sameKeyAndPayload_replaysOriginalOrder() {

        Integer productId = insertProduct(10);

        String key = UUID.randomUUID().toString();

        CreateOrderRequest request =
            request(productId, 2);

        OrderResponse first =
            checkoutService.checkout(key, request);

        OrderResponse second =
            checkoutService.checkout(key, request);

        assertNotNull(first.id());

        assertEquals(first, second);

        assertEquals(8, getStock(productId));

        assertEquals(1L, countOrders(productId));

        assertEquals(1L, countKeys(key));
    }

    // ========================================
    // TEST 2: DIFFERENT PAYLOAD
    // ========================================

    @Test
    void sameKeyDifferentPayload_rejectsConflict() {

        Integer productId = insertProduct(10);

        String key = UUID.randomUUID().toString();

        checkoutService.checkout(
            key,
            request(productId, 1)
        );

        assertThrows(
            IdempotencyConflictException.class,
            () -> checkoutService.checkout(
                key,
                request(productId, 3)
            )
        );

        assertEquals(9, getStock(productId));

        assertEquals(1L, countOrders(productId));

        assertEquals(1L, countKeys(key));
    }

    // ========================================
    // TEST 3: DIFFERENT KEYS
    // ========================================

    @Test
    void differentKeys_allowSeparatePurchases() {

        Integer productId = insertProduct(10);

        CreateOrderRequest request =
            request(productId, 1);

        OrderResponse first =
            checkoutService.checkout(
                UUID.randomUUID().toString(),
                request
            );

        OrderResponse second =
            checkoutService.checkout(
                UUID.randomUUID().toString(),
                request
            );

        assertNotEquals(first.id(), second.id());

        assertEquals(8, getStock(productId));

        assertEquals(2L, countOrders(productId));
    }

    // ========================================
    // TEST 4: FAILED CHECKOUT ROLLS BACK KEY
    // ========================================

    @Test
    void failedCheckout_rollsBackKeyReservation() {

        Integer productId = insertProduct(1);

        String key = UUID.randomUUID().toString();

        CreateOrderRequest request =
            request(productId, 2);

        assertThrows(
            InsufficientStockException.class,
            () -> checkoutService.checkout(
                key,
                request
            )
        );

        assertEquals(0L, countKeys(key));

        assertEquals(0L, countOrders(productId));

        assertEquals(1, getStock(productId));

        // Restock the test product.

        jdbcTemplate.update(
            """
            UPDATE products
            SET stock_quantity = 3
            WHERE id = ?
            """,
            productId
        );

        // Retry the original request.

        OrderResponse response =
            checkoutService.checkout(
                key,
                request
            );

        assertNotNull(response.id());

        assertEquals(1, getStock(productId));

        assertEquals(1L, countKeys(key));

        assertEquals(1L, countOrders(productId));
    }

    // ========================================
    // TEST 5: INVALID KEY
    // ========================================

    @Test
    void invalidKey_doesNotCreateOrder() {

        Integer productId = insertProduct(10);

        assertThrows(
            IllegalArgumentException.class,
            () -> checkoutService.checkout(
                "",
                request(productId, 1)
            )
        );

        assertEquals(10, getStock(productId));

        assertEquals(0L, countOrders(productId));
    }

    // ========================================
    // TEST 6: CONCURRENT RETRIES
    // ========================================

    @Test
    void concurrentRetries_createExactlyOneOrder()
            throws Exception {

        int attempts = 20;

        Integer productId = insertProduct(10);

        String key = UUID.randomUUID().toString();

        CreateOrderRequest request =
            request(productId, 1);

        ExecutorService executor =
            Executors.newFixedThreadPool(attempts);

        CountDownLatch ready =
            new CountDownLatch(attempts);

        CountDownLatch start =
            new CountDownLatch(1);

        List<Future<OrderResponse>> futures =
            new ArrayList<>();

        try {

            for (int i = 0; i < attempts; i++) {

                futures.add(
                    executor.submit(() -> {

                        ready.countDown();

                        if (!start.await(
                                30,
                                TimeUnit.SECONDS)) {

                            throw new IllegalStateException(
                                "Start gate timed out."
                            );
                        }

                        return checkoutService.checkout(
                            key,
                            request
                        );
                    })
                );
            }

            assertTrue(
                ready.await(30, TimeUnit.SECONDS)
            );

            start.countDown();

            long deadline = System.nanoTime()
                + TimeUnit.SECONDS.toNanos(60);

            List<OrderResponse> responses =
                new ArrayList<>();

            for (Future<OrderResponse> future : futures) {

                long remaining =
                    deadline - System.nanoTime();

                assertTrue(remaining > 0);

                responses.add(
                    future.get(
                        remaining,
                        TimeUnit.NANOSECONDS
                    )
                );
            }

            Integer originalOrderId =
                responses.get(0).id();

            assertNotNull(originalOrderId);

            for (OrderResponse response : responses) {

                assertEquals(
                    originalOrderId,
                    response.id()
                );

                assertEquals(
                    responses.get(0),
                    response
                );
            }

            assertEquals(20, responses.size());

            assertEquals(1L, countOrders(productId));

            assertEquals(1L, countKeys(key));

            assertEquals(9, getStock(productId));

            System.out.println(
                "\n===== IDEMPOTENCY RESULTS ====="
            );

            System.out.println(
                "Concurrent attempts: " + attempts
            );

            System.out.println(
                "Successful responses: "
                + responses.size()
            );

            System.out.println(
                "Original order ID: "
                + originalOrderId
            );

            System.out.println(
                "Persisted orders: "
                + countOrders(productId)
            );

            System.out.println(
                "Remaining stock: "
                + getStock(productId)
            );

            System.out.println(
                "Duplicate orders: "
                + (countOrders(productId) - 1)
            );

            System.out.println(
                "===============================\n"
            );

        } finally {

            start.countDown();

            executor.shutdownNow();

            assertTrue(
                executor.awaitTermination(
                    30,
                    TimeUnit.SECONDS
                )
            );
        }
    }
}

