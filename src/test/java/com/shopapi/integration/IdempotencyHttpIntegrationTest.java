
package com.shopapi.integration;

import com.shopapi.order.dto.OrderResponse;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.time.Duration;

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
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "shopapi.inventory.strategy=ATOMIC"
)
@ActiveProfiles("integration")
class IdempotencyHttpIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("shopapi_idempotency_http_test")
            .withUsername("test_user")
            .withPassword("test_password");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    // =========================================
    // DATABASE HELPERS
    // =========================================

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
            "HTTP-Idempotency-" + UUID.randomUUID(),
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

    private long getSoldQuantity(Integer productId) {

        return jdbcTemplate.queryForObject(
            """
            SELECT COALESCE(SUM(quantity), 0)
            FROM order_items
            WHERE product_id = ?
            """,
            Long.class,
            productId
        );
    }

    private long countCompletedKeys(String key) {

        return jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM idempotency_records
            WHERE customer_id = 1
              AND idempotency_key = ?
              AND response_body IS NOT NULL
              AND completed_at IS NOT NULL
            """,
            Long.class,
            key
        );
    }

    // =========================================
    // 100 CONCURRENT HTTP RETRIES
    // =========================================

    @Test
    void oneHundredConcurrentHttpRetries_createExactlyOneOrder()
            throws Exception {

        int attempts = 100;
        int initialStock = 150;

        Integer productId = insertProduct(initialStock);

        String key = UUID.randomUUID().toString();

        String requestBody = """
            {
                "customerId": 1,
                "items": [
                    {
                        "productId": %d,
                        "quantity": 1
                    }
                ]
            }
            """.formatted(productId);

        HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .version(HttpClient.Version.HTTP_1_1)
            .build();

        HttpRequest request = HttpRequest.newBuilder()
            .uri(
                URI.create(
                    "http://localhost:"
                    + port
                    + "/api/orders"
                )
            )
            .timeout(Duration.ofSeconds(60))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", key)
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    requestBody
                )
            )
            .build();

        ExecutorService executor =
            Executors.newFixedThreadPool(attempts);

        CountDownLatch ready =
            new CountDownLatch(attempts);

        CountDownLatch start =
            new CountDownLatch(1);

        List<Future<HttpResponse<String>>> futures =
            new ArrayList<>();

        List<HttpResponse<String>> responses =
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

                        return client.send(
                            request,
                            HttpResponse.BodyHandlers.ofString()
                        );
                    })
                );
            }

            assertTrue(
                ready.await(30, TimeUnit.SECONDS),
                "Not all HTTP workers became ready."
            );

            long startTime = System.nanoTime();

            start.countDown();

            long deadline = startTime
                + TimeUnit.SECONDS.toNanos(90);

            for (
                Future<HttpResponse<String>> future
                    : futures
            ) {

                long remaining =
                    deadline - System.nanoTime();

                assertTrue(
                    remaining > 0,
                    "HTTP test deadline exceeded."
                );

                responses.add(
                    future.get(
                        remaining,
                        TimeUnit.NANOSECONDS
                    )
                );
            }

            double batchTimeMs =
                (System.nanoTime() - startTime)
                    / 1_000_000.0;

            // Verify all HTTP responses.

            assertEquals(attempts, responses.size());

            for (HttpResponse<String> response : responses) {

                assertEquals(
                    201,
                    response.statusCode(),
                    response.body()
                );
            }

            // Deserialize the original response.

            OrderResponse original = jsonMapper.readValue(
                responses.get(0).body(),
                OrderResponse.class
            );

            assertNotNull(original.id());

            assertEquals(1, original.customerId());

            assertEquals(
                new BigDecimal("19.99"),
                original.totalPrice()
            );

            assertEquals(1, original.items().size());

            assertEquals(
                productId,
                original.items().get(0).productId()
            );

            assertEquals(
                1,
                original.items().get(0).quantity()
            );

            // Verify every response contains
            // the exact same order data.

            for (HttpResponse<String> response : responses) {

                OrderResponse replayed =
                    jsonMapper.readValue(
                        response.body(),
                        OrderResponse.class
                    );

                assertEquals(original.id(), replayed.id());

                assertEquals(original, replayed);
            }

            // Verify PostgreSQL state.

            long persistedOrders = countOrders(productId);

            long soldQuantity = getSoldQuantity(productId);

            int remainingStock = getStock(productId);

            long completedKeys = countCompletedKeys(key);

            assertEquals(1L, persistedOrders);

            assertEquals(1L, soldQuantity);

            assertEquals(149, remainingStock);

            assertEquals(1L, completedKeys);

            assertEquals(
                initialStock,
                remainingStock + soldQuantity
            );

            long matchingOrderItems =
                jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM order_items
                    WHERE product_id = ?
                      AND order_id = ?
                    """,
                    Long.class,
                    productId,
                    original.id()
                );

            assertEquals(1L, matchingOrderItems);

            // Print measurable results.

            System.out.println(
                "\n===== HTTP IDEMPOTENCY RESULTS ====="
            );

            System.out.println(
                "Concurrent HTTP attempts: " + attempts
            );

            System.out.println(
                "HTTP 201 responses: " + responses.size()
            );

            System.out.println(
                "Original order ID: " + original.id()
            );

            System.out.println(
                "Response replays: " + (responses.size() - 1)
            );

            System.out.println(
                "Initial stock: " + initialStock
            );

            System.out.println(
                "Persisted orders: " + persistedOrders
            );

            System.out.println(
                "Sold quantity: " + soldQuantity
            );

            System.out.println(
                "Remaining stock: " + remainingStock
            );

            System.out.println(
                "Completed idempotency records: "
                + completedKeys
            );

            System.out.println(
                "Duplicate orders: " + (persistedOrders - 1)
            );

            System.out.printf(
                "Batch execution time: %.2f ms%n",
                batchTimeMs
            );

            System.out.println(
                "====================================\n"
            );

        } finally {

            executor.shutdownNow();

            assertTrue(
                executor.awaitTermination(
                    30,
                    TimeUnit.SECONDS
                ),
                "HTTP executor did not terminate."
            );
        }
    }
}

