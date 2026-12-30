
package com.shopapi.integration;

import com.shopapi.order.OrderService;
import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.CreateOrderItemRequest;
import com.shopapi.order.dto.OrderResponse;
import com.shopapi.order.exception.InsufficientStockException;
import com.shopapi.order.exception.ProductNotFoundException;

import jakarta.persistence.EntityManager;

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

import javax.sql.DataSource;

import java.sql.Connection;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import java.util.ArrayList;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest
@ActiveProfiles("integration")
class PostgreSQLIntegrationTest {

    private enum PurchaseResult {
        SUCCESS,
        OUT_OF_STOCK
    }

    // ========================================
    // POSTGRESQL TESTCONTAINER CONFIGURATION
    // ========================================

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("shopapi_integration")
                    .withUsername("test_user")
                    .withPassword("test_password");

    // ========================================
    // DEPENDENCY INJECTION
    // ========================================

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OrderService orderService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    // ========================================
    // PART 1: INFRASTRUCTURE INTEGRATION TESTS
    // ========================================

    // Test 1: Verify the container is running

    @Test
    void postgresContainer_isRunning() {

        assertTrue(postgres.isRunning());
    }

    // Test 2: Verify the real PostgreSQL connection

    @Test
    void dataSource_connectsToPostgreSQL() throws Exception {

        try (Connection connection =
                     dataSource.getConnection()) {

            assertEquals(
                "PostgreSQL",
                connection.getMetaData()
                          .getDatabaseProductName()
            );

            assertEquals(
                "shopapi_integration",
                connection.getCatalog()
            );
        }
    }

    // Test 3: Verify database isolation

    @Test
    void database_usesIsolatedTestDatabase() {

        String databaseName = jdbcTemplate.queryForObject(
            "SELECT current_database()",
            String.class
        );

        assertEquals(
            "shopapi_integration",
            databaseName
        );
    }

    // Test 4: Verify Flyway-created tables

    @Test
    void flyway_createsRequiredTables() {

        Integer tableCount = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM information_schema.tables
            WHERE table_schema = 'public'
            AND table_name IN (
                'products',
                'orders',
                'order_items',
                'flyway_schema_history'
            )
            """,
            Integer.class
        );

        assertEquals(4, tableCount);
    }

    // Test 5: Verify all three schema migrations

    @Test
    void flyway_appliesVersionedMigrations() {

        Integer migrationCount = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM flyway_schema_history
            WHERE success = true
            AND type = 'SQL'
            AND version IN ('1', '2', '3')
            """,
            Integer.class
        );

        assertEquals(3, migrationCount);
    }

    // Test 6: Verify exact monetary types

    @Test
    void database_preservesExactMonetaryTypes() {

        Integer columnCount = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM information_schema.columns
            WHERE table_schema = 'public'
            AND data_type = 'numeric'
            AND numeric_precision = 12
            AND numeric_scale = 2
            AND (
                (table_name = 'products'
                    AND column_name = 'price')
                OR
                (table_name = 'orders'
                    AND column_name = 'total_price')
            )
            """,
            Integer.class
        );

        assertEquals(2, columnCount);
    }

    // ========================================
    // PART 2: TRANSACTION INTEGRATION TESTS
    // ========================================

    // Test 7: Successful purchase transaction

    @Test
    void placeOrder_success_commitsOrderAndInventory() {

        Integer productId = insertProduct(
            "iPhone",
            "799.99",
            3
        );

        long ordersBefore = countOrders();
        long itemsBefore = countOrderItems();

        OrderResponse response =
            orderService.placeOrder(
                createRequest(productId, 2)
            );

        assertNotNull(response.id());

        assertEquals(
            new BigDecimal("1599.98"),
            response.totalPrice()
        );

        assertEquals(
            1,
            getStock(productId)
        );

        assertEquals(
            ordersBefore + 1,
            countOrders()
        );

        assertEquals(
            itemsBefore + 1,
            countOrderItems()
        );

        BigDecimal storedTotal =
            jdbcTemplate.queryForObject(
                """
                SELECT total_price
                FROM orders
                WHERE id = ?
                """,
                BigDecimal.class,
                response.id()
            );

        assertEquals(
            new BigDecimal("1599.98"),
            storedTotal
        );
    }

    // Test 8: Multiple products transaction

    @Test
    void placeOrder_multipleProducts_commitsAllItems() {

        Integer keyboardId = insertProduct(
            "Keyboard",
            "19.99",
            10
        );

        Integer mouseId = insertProduct(
            "Mouse",
            "29.99",
            10
        );

        long ordersBefore = countOrders();
        long itemsBefore = countOrderItems();

        CreateOrderRequest request =
            new CreateOrderRequest(
                1,
                List.of(
                    new CreateOrderItemRequest(
                        keyboardId, 2
                    ),
                    new CreateOrderItemRequest(
                        mouseId, 3
                    )
                )
            );

        OrderResponse response =
            orderService.placeOrder(request);

        assertEquals(
            new BigDecimal("129.95"),
            response.totalPrice()
        );

        assertEquals(
            2,
            response.items().size()
        );

        assertEquals(
            8,
            getStock(keyboardId)
        );

        assertEquals(
            7,
            getStock(mouseId)
        );

        assertEquals(
            ordersBefore + 1,
            countOrders()
        );

        assertEquals(
            itemsBefore + 2,
            countOrderItems()
        );

        Long savedItems =
            jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM order_items
                WHERE order_id = ?
                """,
                Long.class,
                response.id()
            );

        assertEquals(2L, savedItems);
    }

    // Test 9: Insufficient inventory rejection

    @Test
    void placeOrder_insufficientStock_doesNotChangeDatabase() {

        Integer productId = insertProduct(
            "iPhone",
            "799.99",
            3
        );

        long ordersBefore = countOrders();
        long itemsBefore = countOrderItems();

        assertThrows(
            InsufficientStockException.class,
            () -> orderService.placeOrder(
                createRequest(productId, 4)
            )
        );

        assertEquals(
            3,
            getStock(productId)
        );

        assertEquals(
            ordersBefore,
            countOrders()
        );

        assertEquals(
            itemsBefore,
            countOrderItems()
        );
    }

    // Test 10: Partial order failure rollback

    @Test
    void placeOrder_secondProductInsufficient_rollsBackFirstProduct() {

        Integer firstProductId = insertProduct(
            "iPhone",
            "799.99",
            3
        );

        Integer secondProductId = insertProduct(
            "MacBook",
            "1299.99",
            1
        );

        assertTrue(
            firstProductId < secondProductId
        );

        long ordersBefore = countOrders();
        long itemsBefore = countOrderItems();

        CreateOrderRequest request =
            new CreateOrderRequest(
                1,
                List.of(
                    new CreateOrderItemRequest(
                        firstProductId, 2
                    ),
                    new CreateOrderItemRequest(
                        secondProductId, 2
                    )
                )
            );

        assertThrows(
            InsufficientStockException.class,
            () -> orderService.placeOrder(request)
        );

        // The first product must not lose inventory.

        assertEquals(
            3,
            getStock(firstProductId)
        );

        assertEquals(
            1,
            getStock(secondProductId)
        );

        assertEquals(
            ordersBefore,
            countOrders()
        );

        assertEquals(
            itemsBefore,
            countOrderItems()
        );
    }

    // Test 11: Missing product rollback

    @Test
    void placeOrder_secondProductMissing_rollsBackTransaction() {

        Integer productId = insertProduct(
            "iPhone",
            "799.99",
            3
        );

        Integer missingProductId =
            Integer.MAX_VALUE;

        Integer matchingProducts =
            jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM products
                WHERE id = ?
                """,
                Integer.class,
                missingProductId
            );

        assertEquals(0, matchingProducts);

        long ordersBefore = countOrders();
        long itemsBefore = countOrderItems();

        CreateOrderRequest request =
            new CreateOrderRequest(
                1,
                List.of(
                    new CreateOrderItemRequest(
                        productId, 1
                    ),
                    new CreateOrderItemRequest(
                        missingProductId, 1
                    )
                )
            );

        assertThrows(
            ProductNotFoundException.class,
            () -> orderService.placeOrder(request)
        );

        assertEquals(
            3,
            getStock(productId)
        );

        assertEquals(
            ordersBefore,
            countOrders()
        );

        assertEquals(
            itemsBefore,
            countOrderItems()
        );
    }

    // Test 12: Rollback after database flush

    @Test
    void placeOrder_failureAfterFlush_rollsBackAllChanges() {

        Integer productId = insertProduct(
            "iPhone",
            "799.99",
            3
        );

        long ordersBefore = countOrders();
        long itemsBefore = countOrderItems();

        TransactionTemplate transactionTemplate =
            new TransactionTemplate(
                transactionManager
            );

        IllegalStateException exception =
            assertThrows(
                IllegalStateException.class,
                () -> transactionTemplate.executeWithoutResult(
                    transactionStatus -> {

                        OrderResponse response =
                            orderService.placeOrder(
                                createRequest(productId, 2)
                            );

                        assertNotNull(response.id());

                        // Force pending SQL changes
                        // to PostgreSQL.

                        entityManager.flush();

                        // Verify SQL changes inside
                        // the active transaction.

                        assertEquals(
                            1,
                            getStock(productId)
                        );

                        assertEquals(
                            ordersBefore + 1,
                            countOrders()
                        );

                        assertEquals(
                            itemsBefore + 1,
                            countOrderItems()
                        );

                        // Simulate a downstream failure.

                        throw new IllegalStateException(
                            "Simulated failure after database flush"
                        );
                    }
                )
            );

        assertEquals(
            "Simulated failure after database flush",
            exception.getMessage()
        );

        // Verify database state after rollback.

        assertEquals(
            3,
            getStock(productId)
        );

        assertEquals(
            ordersBefore,
            countOrders()
        );

        assertEquals(
            itemsBefore,
            countOrderItems()
        );
    }


    @Test
    void concurrentPurchase_twoCustomersOneProduct_preventsOverselling()
            throws Exception {

        Integer productId = insertProduct(
            "Concurrent Test Product",
            "19.99",
            1
        );

        List<PurchaseResult> results =
            executeConcurrentPurchases(
                productId,
                2
            );

        long successful = results.stream()
            .filter(
                result -> result == PurchaseResult.SUCCESS
            )
            .count();

        long rejected = results.stream()
            .filter(
                result -> result == PurchaseResult.OUT_OF_STOCK
            )
            .count();

        assertEquals(2, results.size());

        assertEquals(1L, successful);
        assertEquals(1L, rejected);

        assertEquals(0, getStock(productId));

        assertEquals(
            1L,
            countOrdersForProduct(productId)
        );

        assertEquals(
            1L,
            countSoldQuantity(productId)
        );

        System.out.println(
            "=== TWO CUSTOMER CONCURRENCY TEST ==="
        );

        System.out.println(
            "Successful orders: " + successful
        );

        System.out.println(
            "Rejected orders: " + rejected
        );

        System.out.println(
            "Remaining stock: " + getStock(productId)
        );
    }


    @Test
    void concurrentPurchase_oneHundredCustomersThreeProducts_preventsOverselling()
            throws Exception {

        int initialStock = 3;
        int customers = 100;

        Integer productId = insertProduct(
            "iPhone Flash Sale Concurrency Test",
            "799.99",
            initialStock
        );

        List<PurchaseResult> results =
            executeConcurrentPurchases(
                productId,
                customers
            );

        long successful = results.stream()
            .filter(
                result -> result == PurchaseResult.SUCCESS
            )
            .count();

        long rejected = results.stream()
            .filter(
                result -> result == PurchaseResult.OUT_OF_STOCK
            )
            .count();

        int remainingStock = getStock(productId);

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
        // CONCURRENCY TEST METRICS
        // ========================================

        System.out.println(
            "\n========== FLASH SALE RESULTS =========="
        );

        System.out.println(
            "Concurrent customers: " + customers
        );

        System.out.println(
            "Initial stock: " + initialStock
        );

        System.out.println(
            "Successful purchases: " + successful
        );

        System.out.println(
            "Out-of-stock rejections: " + rejected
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

        System.out.println(
            "========================================\n"
        );

        // ========================================
        // ACCEPTANCE CRITERIA
        // ========================================

        assertEquals(
            customers,
            results.size()
        );

        assertEquals(
            3L,
            successful
        );

        assertEquals(
            97L,
            rejected
        );

        assertEquals(
            customers,
            successful + rejected
        );

        assertEquals(
            successful,
            persistedOrders
        );

        assertEquals(
            3L,
            soldQuantity
        );

        assertEquals(
            0,
            remainingStock
        );

        assertEquals(
            0L,
            oversoldQuantity
        );

        assertEquals(
            initialStock,
            accountedInventory
        );
    }


    @Test
    void baseline_withoutLocking_demonstratesLostUpdate()
            throws Exception {

        Integer productId = insertProduct(
            "Unprotected Baseline Product",
            "19.99",
            1
        );

        ExecutorService executor =
            Executors.newFixedThreadPool(2);

        CountDownLatch bothHaveRead =
            new CountDownLatch(2);

        CountDownLatch allowWrite =
            new CountDownLatch(1);

        try {
            List<Future<Boolean>> futures =
                new ArrayList<>();

            for (int i = 0; i < 2; i++) {

                futures.add(executor.submit(() -> {

                    TransactionTemplate transaction =
                        new TransactionTemplate(
                            transactionManager
                        );

                    return transaction.execute(status -> {

                        // Read inventory without a row lock.
                        int stock = getStock(productId);

                        // Both transactions must read
                        // before either transaction writes.
                        bothHaveRead.countDown();

                        try {
                            if (!allowWrite.await(
                                    10, TimeUnit.SECONDS)) {

                                throw new IllegalStateException(
                                    "Write gate timeout"
                                );
                            }
                        } catch (InterruptedException ex) {

                            Thread.currentThread().interrupt();

                            throw new IllegalStateException(ex);
                        }

                        if (stock < 1) {
                            return false;
                        }

                        // Unsafe read-check-write operation.
                        jdbcTemplate.update(
                            """
                            UPDATE products
                            SET stock_quantity = ?
                            WHERE id = ?
                            """,
                            stock - 1,
                            productId
                        );

                        return true;
                    });
                }));
            }

            assertTrue(
                bothHaveRead.await(10, TimeUnit.SECONDS),
                "Both transactions must read inventory"
            );

            allowWrite.countDown();

            long accepted = 0;

            for (Future<Boolean> future : futures) {

                if (Boolean.TRUE.equals(
                        future.get(20, TimeUnit.SECONDS))) {

                    accepted++;
                }
            }

            int remainingStock = getStock(productId);

            long logicalOversold =
                Math.max(0L, accepted - 1);

            System.out.println(
                "\n===== UNPROTECTED BASELINE ====="
            );

            System.out.println("Initial stock: 1");
            System.out.println("Purchase attempts: 2");

            System.out.println(
                "Accepted inventory claims: " + accepted
            );

            System.out.println(
                "Remaining stock: " + remainingStock
            );

            System.out.println(
                "Logical oversold quantity: " + logicalOversold
            );

            System.out.println(
                "================================\n"
            );

            // Demonstrate that the unsafe algorithm
            // accepts two claims for one available unit.
            assertEquals(2L, accepted);
            assertEquals(0, remainingStock);
            assertEquals(1L, logicalOversold);

        } finally {

            allowWrite.countDown();

            executor.shutdownNow();

            assertTrue(
                executor.awaitTermination(
                    20, TimeUnit.SECONDS
                )
            );
        }
    }




    // ========================================
    // PART 3: TRANSACTION TEST HELPER METHODS
    // ========================================

    // Helper 1: Insert a test product

    private Integer insertProduct(
            String name,
            String price,
            int stock
    ) {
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
            name + "-" + UUID.randomUUID(),
            new BigDecimal(price),
            stock
        );
    }

    // Helper 2: Read current product inventory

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

    // Helper 3: Count saved orders

    private Long countOrders() {

        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM orders",
            Long.class
        );
    }

    // Helper 4: Count saved order items

    private Long countOrderItems() {

        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM order_items",
            Long.class
        );
    }

    // Helper 5: Build a single-product order request

    private CreateOrderRequest createRequest(
            Integer productId,
            Integer quantity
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


    private List<PurchaseResult> executeConcurrentPurchases(
            Integer productId,
            int customers
    ) throws Exception {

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

        try {

            for (int i = 0; i < customers; i++) {

                final int customerId = i + 1;

                Future<PurchaseResult> future =
                    executor.submit(() -> {

                        readyLatch.countDown();

                        if (!startLatch.await(
                                30, TimeUnit.SECONDS)) {

                            throw new IllegalStateException(
                                "Start gate timeout"
                            );
                        }

                        CreateOrderRequest request =
                            new CreateOrderRequest(
                                customerId,
                                List.of(
                                    new CreateOrderItemRequest(
                                        productId,
                                        1
                                    )
                                )
                            );

                        try {

                            orderService.placeOrder(request);

                            return PurchaseResult.SUCCESS;

                        } catch (
                            InsufficientStockException exception
                        ) {

                            return PurchaseResult.OUT_OF_STOCK;
                        }
                    });

                futures.add(future);
            }

            assertTrue(
                readyLatch.await(30, TimeUnit.SECONDS),
                "Not all workers were ready"
            );

            long startTime = System.nanoTime();

            // Release all waiting workers.
            startLatch.countDown();

            long deadline =
                System.nanoTime()
                + TimeUnit.SECONDS.toNanos(60);

            for (Future<PurchaseResult> future : futures) {

                long remainingTime =
                    deadline - System.nanoTime();

                assertTrue(
                    remainingTime > 0,
                    "Concurrent purchase test timed out"
                );

                results.add(
                    future.get(
                        remainingTime,
                        TimeUnit.NANOSECONDS
                    )
                );
            }

            long elapsedTime =
                System.nanoTime() - startTime;

            double elapsedMs =
                elapsedTime / 1_000_000.0;

            System.out.printf(
                "Concurrent purchases: %d%n",
                customers
            );

            System.out.printf(
                "Total execution time: %.2f ms%n",
                elapsedMs
            );

            return results;

        } finally {

            startLatch.countDown();

            executor.shutdownNow();

            assertTrue(
                executor.awaitTermination(
                    30,
                    TimeUnit.SECONDS
                ),
                "Worker threads did not terminate"
            );
        }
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


}
