
package com.shopapi.integration;

import com.shopapi.product.ProductRepository;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
@SpringBootTest
@ActiveProfiles("integration")
class AtomicInventoryIntegrationTest {

    // ========================================
    // POSTGRESQL TESTCONTAINER
    // ========================================

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("shopapi_atomic_test")
            .withUsername("test_user")
            .withPassword("test_password");

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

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
            "Atomic-Test-" + UUID.randomUUID(),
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

    private int deductStock(
            Integer productId,
            int quantity
    ) {

        TransactionTemplate transaction =
            new TransactionTemplate(transactionManager);

        Integer affectedRows = transaction.execute(
            status -> productRepository.deductStockAtomically(
                productId,
                quantity
            )
        );

        return affectedRows;
    }

    // ========================================
    // TEST 1: SUCCESSFUL DEDUCTION
    // ========================================

    @Test
    void deductStock_withSufficientInventory_succeeds() {

        Integer productId = insertProduct(10);

        int affectedRows = deductStock(productId, 3);

        assertEquals(1, affectedRows);
        assertEquals(7, getStock(productId));
    }

    // ========================================
    // TEST 2: EXACT AVAILABLE INVENTORY
    // ========================================

    @Test
    void deductStock_withExactInventory_reachesZero() {

        Integer productId = insertProduct(3);

        int affectedRows = deductStock(productId, 3);

        assertEquals(1, affectedRows);
        assertEquals(0, getStock(productId));
    }

    // ========================================
    // TEST 3: INSUFFICIENT INVENTORY
    // ========================================

    @Test
    void deductStock_withInsufficientInventory_isRejected() {

        Integer productId = insertProduct(2);

        int affectedRows = deductStock(productId, 3);

        assertEquals(0, affectedRows);
        assertEquals(2, getStock(productId));
    }

    // ========================================
    // TEST 4: PRODUCT NOT FOUND
    // ========================================

    @Test
    void deductStock_withMissingProduct_updatesNothing() {

        int affectedRows = deductStock(-1, 1);

        assertEquals(0, affectedRows);
    }

    // ========================================
    // TEST 5: INVALID QUANTITY
    // ========================================

    @Test
    void deductStock_withNonPositiveQuantity_isRejected() {

        Integer productId = insertProduct(10);

        assertEquals(
            0,
            deductStock(productId, 0)
        );

        assertEquals(
            0,
            deductStock(productId, -3)
        );

        assertEquals(10, getStock(productId));
    }

    // ========================================
    // TEST 6: TRANSACTION ROLLBACK
    // ========================================

    @Test
    void deductStock_whenTransactionRollsBack_restoresInventory() {

        Integer productId = insertProduct(10);

        TransactionTemplate transaction =
            new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {

            int affectedRows =
                productRepository.deductStockAtomically(
                    productId,
                    3
                );

            assertEquals(1, affectedRows);
            assertEquals(7, getStock(productId));

            // Simulate a failed checkout.
            status.setRollbackOnly();
        });

        assertEquals(10, getStock(productId));
    }

    // ========================================
    // TEST 7: CONCURRENT INVENTORY CLAIMS
    // ========================================

    @Test
    void deductStock_under100ConcurrentAttempts_preventsOverselling()
            throws Exception {

        int customers = 100;
        int initialStock = 3;

        Integer productId = insertProduct(initialStock);

        ExecutorService executor =
            Executors.newFixedThreadPool(customers);

        CountDownLatch readyLatch =
            new CountDownLatch(customers);

        CountDownLatch startLatch =
            new CountDownLatch(1);

        List<Future<Integer>> futures =
            new ArrayList<>();

        int successful = 0;
        int rejected = 0;

        try {

            for (int i = 0; i < customers; i++) {

                futures.add(
                    executor.submit(() -> {

                        readyLatch.countDown();

                        if (!startLatch.await(
                                30, TimeUnit.SECONDS)) {

                            throw new IllegalStateException(
                                "Start gate timeout"
                            );
                        }

                        return deductStock(productId, 1);
                    })
                );
            }

            assertTrue(
                readyLatch.await(
                    30,
                    TimeUnit.SECONDS
                ),
                "Not all workers were ready"
            );

            long startTime = System.nanoTime();

            startLatch.countDown();

            long deadline = startTime
                + TimeUnit.SECONDS.toNanos(60);

            for (Future<Integer> future : futures) {

                long remaining =
                    deadline - System.nanoTime();

                assertTrue(
                    remaining > 0,
                    "Concurrency test timed out"
                );

                int affectedRows = future.get(
                    remaining,
                    TimeUnit.NANOSECONDS
                );

                if (affectedRows == 1) {

                    successful++;

                } else if (affectedRows == 0) {

                    rejected++;

                } else {

                    fail(
                        "Unexpected affected rows: "
                        + affectedRows
                    );
                }
            }

            double elapsedMs =
                (System.nanoTime() - startTime)
                / 1_000_000.0;

            int remainingStock = getStock(productId);

            int oversold = Math.max(
                0,
                successful - initialStock
            );

            System.out.println(
                "\n===== ATOMIC INVENTORY RESULTS ====="
            );

            System.out.println(
                "Concurrent attempts: " + customers
            );

            System.out.println(
                "Initial stock: " + initialStock
            );

            System.out.println(
                "Successful claims: " + successful
            );

            System.out.println(
                "Rejected claims: " + rejected
            );

            System.out.println(
                "Remaining stock: " + remainingStock
            );

            System.out.println(
                "Oversold quantity: " + oversold
            );

            System.out.println(
                "Accounted inventory: "
                + (remainingStock + successful)
            );

            System.out.printf(
                "Batch execution time: %.2f ms%n",
                elapsedMs
            );

            System.out.println(
                "====================================\n"
            );

            assertEquals(3, successful);
            assertEquals(97, rejected);
            assertEquals(0, remainingStock);
            assertEquals(0, oversold);

            assertEquals(
                initialStock,
                remainingStock + successful
            );

        } finally {

            startLatch.countDown();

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
