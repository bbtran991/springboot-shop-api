
package com.shopapi.integration;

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

import java.math.BigDecimal;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.time.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

import com.shopapi.order.OrderService;
import com.shopapi.inventory.InventoryStrategy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

@Testcontainers
@SpringBootTest(
    webEnvironment =
        SpringBootTest.WebEnvironment.RANDOM_PORT
)
@ActiveProfiles("integration")
class FlashSaleHttpIntegrationTest {

    // ========================================
    // POSTGRESQL TESTCONTAINER
    // ========================================

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("shopapi_http_test")
            .withUsername("test_user")
            .withPassword("test_password");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OrderService orderService;

    @Value("${shopapi.inventory.strategy:PESSIMISTIC}")
    private InventoryStrategy expectedStrategy;

    // ========================================
    // HTTP RESULT MODEL
    // ========================================

    private record PurchaseResult(
        int statusCode,
        String body,
        double latencyMs
    ) {
    }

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
            "Flash Sale HTTP-" + UUID.randomUUID(),
            new BigDecimal("799.99"),
            stock
        );
    }

    private Integer getStock(Integer productId) {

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

    private Long countOrdersForProduct(
            Integer productId
    ) {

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

    private Long countSoldQuantity(
            Integer productId
    ) {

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

    // ========================================
    // LATENCY CALCULATION
    // ========================================

    private double percentile(
            List<Double> latencies,
            double percentile
    ) {

        if (latencies.isEmpty()) {
            throw new IllegalArgumentException(
                "Latency list cannot be empty"
            );
        }

        List<Double> sorted =
            latencies.stream()
                .sorted()
                .toList();

        int index = (int) Math.ceil(
            percentile / 100.0 * sorted.size()
        ) - 1;

        return sorted.get(index);
    }

    // ========================================
    // 100 CONCURRENT HTTP PURCHASE REQUESTS
    // ========================================
    
    @Test
    void flashSale_oneHundredHttpRequests_preventsOverselling()
            throws Exception {
        
        Object target =
            AopTestUtils.getUltimateTargetObject(orderService);

        Object activeStrategy =
            ReflectionTestUtils.getField(
                target,
                "inventoryStrategy"
            );

        assertEquals(
            expectedStrategy,
            activeStrategy
        );

        System.out.println(
            "Active inventory strategy: " + activeStrategy
        );

        int customers = 100;
        int initialStock = 3;

        Integer productId =
            insertProduct(initialStock);

        ExecutorService executor =
            Executors.newFixedThreadPool(customers);

        CountDownLatch readyLatch =
            new CountDownLatch(customers);

        CountDownLatch startLatch =
            new CountDownLatch(1);

        List<Future<PurchaseResult>> futures =
            new ArrayList<>();

        List<PurchaseResult> results =
            new ArrayList<>();

        
        double batchTimeMs = 0;

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .version(HttpClient.Version.HTTP_1_1)
                .build();

        try {


                for (int i = 0; i < customers; i++) {

                    final int customerId = i + 1;

                    futures.add(
                        executor.submit(() -> {

                            String requestBody =
                                """
                                {
                                    "customerId": %d,
                                    "items": [
                                        {
                                            "productId": %d,
                                            "quantity": 1
                                        }
                                    ]
                                }
                                """.formatted(
                                    customerId,
                                    productId
                                );

                            HttpRequest request =
                                HttpRequest.newBuilder()
                                    .uri(
                                        URI.create(
                                            "http://localhost:"
                                            + port
                                            + "/api/orders"
                                        )
                                    )
                                    .timeout(
                                        Duration.ofSeconds(30)
                                    )
                                    .header(
                                        "Content-Type",
                                        "application/json"
                                    )
                                    .POST(
                                        HttpRequest.BodyPublishers
                                            .ofString(requestBody)
                                    )
                                    .build();

                            readyLatch.countDown();

                            if (!startLatch.await(
                                    30,
                                    TimeUnit.SECONDS
                            )) {
                                throw new IllegalStateException(
                                    "Start gate timeout"
                                );
                            }

                            long requestStart =
                                System.nanoTime();

                            HttpResponse<String> response =
                                client.send(
                                    request,
                                    HttpResponse.BodyHandlers
                                        .ofString()
                                );

                            double latencyMs =
                                (System.nanoTime()
                                    - requestStart)
                                    / 1_000_000.0;

                            return new PurchaseResult(
                                response.statusCode(),
                                response.body(),
                                latencyMs
                            );
                        })
                    );
                }

                assertTrue(
                    readyLatch.await(
                        30,
                        TimeUnit.SECONDS
                    ),
                    "Not all HTTP workers were ready"
                );

                long batchStart =
                    System.nanoTime();

                startLatch.countDown();

                long deadline =
                    batchStart
                    + TimeUnit.SECONDS.toNanos(60);

                for (
                    Future<PurchaseResult> future
                    : futures
                ) {

                    long remainingTime =
                        deadline - System.nanoTime();

                    assertTrue(
                        remainingTime > 0,
                        "HTTP concurrency test timed out"
                    );

                    results.add(
                        future.get(
                            remainingTime,
                            TimeUnit.NANOSECONDS
                        )
                    );
                }

                batchTimeMs =
                    (System.nanoTime() - batchStart)
                    / 1_000_000.0;

            } finally {

            startLatch.countDown();

            executor.shutdownNow();

            assertTrue(
                executor.awaitTermination(
                    30,
                    TimeUnit.SECONDS
                ),
                "HTTP worker threads did not terminate"
            );
        }

        // ========================================
        // HTTP RESPONSE METRICS
        // ========================================

        long successful = results.stream()
            .filter(result ->
                result.statusCode() == 201
            )
            .count();

        long rejected = results.stream()
            .filter(result ->
                result.statusCode() == 409
                && result.body().contains(
                    "INSUFFICIENT_STOCK"
                )
            )
            .count();

        long serverErrors = results.stream()
            .filter(result ->
                result.statusCode() >= 500
                && result.statusCode() < 600
            )
            .count();

        long unexpectedResponses =
            customers - successful - rejected;

        List<Double> latencies =
            results.stream()
                .map(PurchaseResult::latencyMs)
                .toList();

        double meanLatency =
            latencies.stream()
                .mapToDouble(Double::doubleValue)
                .average()
                .orElseThrow();

        double p50 = percentile(latencies, 50);
        double p95 = percentile(latencies, 95);
        double p99 = percentile(latencies, 99);

        double throughput =
            results.size() / (batchTimeMs / 1000.0);

        // ========================================
        // DATABASE VERIFICATION
        // ========================================

        int remainingStock =
            getStock(productId);

        long persistedOrders =
            countOrdersForProduct(productId);

        long soldQuantity =
            countSoldQuantity(productId);

        long oversoldQuantity = Math.max(
            0L,
            soldQuantity - initialStock
        );

        long accountedInventory =
            remainingStock + soldQuantity;

        // ========================================
        // PRINT EXPERIMENT RESULTS
        // ========================================

        System.out.println(
            "\n========== HTTP FLASH SALE RESULTS =========="
        );

        System.out.println(
            "Concurrent HTTP requests: " + customers
        );

        System.out.println(
            "Initial stock: " + initialStock
        );

        System.out.println(
            "HTTP 201 Created: " + successful
        );

        System.out.println(
            "HTTP 409 Insufficient Stock: " + rejected
        );

        System.out.println(
            "HTTP 5xx errors: " + serverErrors
        );

        System.out.println(
            "Unexpected responses: " + unexpectedResponses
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
            "Oversold quantity: " + oversoldQuantity
        );

        System.out.println(
            "Accounted inventory: " + accountedInventory
        );

        System.out.printf(
            Locale.US,
            "Batch execution time: %.2f ms%n",
            batchTimeMs
        );

        System.out.printf(
            Locale.US,
            "Mean HTTP latency: %.2f ms%n",
            meanLatency
        );

        System.out.printf(
            Locale.US,
            "p50 HTTP latency: %.2f ms%n",
            p50
        );

        System.out.printf(
            Locale.US,
            "p95 HTTP latency: %.2f ms%n",
            p95
        );

        System.out.printf(
            Locale.US,
            "p99 HTTP latency: %.2f ms%n",
            p99
        );

        System.out.printf(
            Locale.US,
            "Batch throughput: %.2f requests/sec%n",
            throughput
        );

        System.out.println(
            "=============================================\n"
        );

        // Print unexpected responses for debugging.

        results.stream()
            .filter(result ->
                result.statusCode() != 201
                && !(result.statusCode() == 409
                    && result.body().contains(
                        "INSUFFICIENT_STOCK"
                    ))
            )
            .forEach(result ->
                System.out.println(
                    "Unexpected response: "
                    + result.statusCode()
                    + " "
                    + result.body()
                )
            );

        // ========================================
        // ACCEPTANCE CRITERIA
        // ========================================

        assertEquals(customers, results.size());

        assertEquals(3L, successful);
        assertEquals(97L, rejected);

        assertEquals(0L, serverErrors);
        assertEquals(0L, unexpectedResponses);

        assertEquals(3L, persistedOrders);
        assertEquals(3L, soldQuantity);

        assertEquals(0, remainingStock);
        assertEquals(0L, oversoldQuantity);

        assertEquals(
            initialStock,
            accountedInventory
        );
    }
}

