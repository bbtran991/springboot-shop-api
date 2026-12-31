package com.shopapi.integration;

import com.shopapi.inventory.InventoryStrategy;

import com.shopapi.order.OrderService;
import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.CreateOrderItemRequest;
import com.shopapi.order.dto.OrderResponse;

import com.shopapi.order.exception.ProductNotFoundException;
import com.shopapi.order.exception.InsufficientStockException;

import com.shopapi.product.Product;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    properties = "shopapi.inventory.strategy=ATOMIC"
)
@ActiveProfiles("integration")
class AtomicCheckoutIntegrationTest {

    // ========================================
    // POSTGRESQL TESTCONTAINER
    // ========================================

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("shopapi_atomic_checkout_test")
            .withUsername("test_user")
            .withPassword("test_password");

    @Autowired
    private OrderService orderService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    // ========================================
    // DATABASE HELPERS
    // ========================================

    private Integer insertProduct(
            int stock,
            String price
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
            "Atomic-Checkout-" + UUID.randomUUID(),
            new BigDecimal(price),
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

    private long countOrders() {

        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM orders",
            Long.class
        );
    }

    private long countOrdersForProduct(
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

    private CreateOrderRequest request(
            CreateOrderItemRequest... items
    ) {

        return new CreateOrderRequest(
            1,
            List.of(items)
        );
    }

    // ========================================
    // TEST 1: VERIFY ACTIVE STRATEGY
    // ========================================

    @Test
    void activeInventoryStrategy_isAtomic() {

        Object target =
            AopTestUtils.getUltimateTargetObject(
                orderService
            );

        Object strategy =
            ReflectionTestUtils.getField(
                target,
                "inventoryStrategy"
            );

        assertEquals(
            InventoryStrategy.ATOMIC,
            strategy
        );

        System.out.println(
            "Active inventory strategy: " + strategy
        );
    }

    // ========================================
    // TEST 2: SINGLE ITEM AND PRICE SNAPSHOT
    // ========================================

    @Test
    void singleItemCheckout_deductsStockExactlyOnce() {

        Integer productId =
            insertProduct(10, "19.99");

        OrderResponse response =
            orderService.placeOrder(
                request(
                    new CreateOrderItemRequest(
                        productId, 3
                    )
                )
            );

        assertNotNull(response.id());

        assertEquals(
            new BigDecimal("59.97"),
            response.totalPrice()
        );

        assertEquals(1, response.items().size());
        assertEquals(3, response.items().get(0).quantity());

        assertEquals(7, getStock(productId));

        assertEquals(
            1L,
            countOrdersForProduct(productId)
        );

        // Change the current product price.

        jdbcTemplate.update(
            "UPDATE products SET price = ? WHERE id = ?",
            new BigDecimal("29.99"),
            productId
        );

        BigDecimal historicalPrice =
            jdbcTemplate.queryForObject(
                """
                SELECT unit_price
                FROM order_items
                WHERE order_id = ?
                  AND product_id = ?
                """,
                BigDecimal.class,
                response.id(),
                productId
            );

        assertEquals(
            new BigDecimal("19.99"),
            historicalPrice
        );
    }

    // ========================================
    // TEST 3: MULTI-ITEM CHECKOUT
    // ========================================

    @Test
    void multiItemCheckout_deductsAllProducts() {

        Integer productA =
            insertProduct(10, "19.99");

        Integer productB =
            insertProduct(5, "9.99");

        OrderResponse response =
            orderService.placeOrder(
                request(
                    new CreateOrderItemRequest(
                        productA, 2
                    ),
                    new CreateOrderItemRequest(
                        productB, 3
                    )
                )
            );

        assertNotNull(response.id());

        assertEquals(
            new BigDecimal("69.95"),
            response.totalPrice()
        );

        assertEquals(2, response.items().size());

        assertEquals(8, getStock(productA));
        assertEquals(2, getStock(productB));

        assertEquals(
            1L,
            countOrdersForProduct(productA)
        );

        assertEquals(
            1L,
            countOrdersForProduct(productB)
        );
    }

    // ========================================
    // TEST 4: DUPLICATE PRODUCT IDS
    // ========================================

    @Test
    void duplicateProductIds_aggregateQuantities() {

        Integer productId =
            insertProduct(10, "19.99");

        OrderResponse response =
            orderService.placeOrder(
                request(
                    new CreateOrderItemRequest(
                        productId, 2
                    ),
                    new CreateOrderItemRequest(
                        productId, 3
                    )
                )
            );

        assertEquals(1, response.items().size());

        assertEquals(
            5,
            response.items().get(0).quantity()
        );

        assertEquals(
            new BigDecimal("99.95"),
            response.totalPrice()
        );

        assertEquals(5, getStock(productId));
    }

    // ========================================
    // TEST 5: MISSING PRODUCT
    // ========================================

    @Test
    void missingProduct_doesNotCreateOrder() {

        Integer missingProductId =
            Integer.MAX_VALUE;

        assertFalse(
            Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1
                        FROM products
                        WHERE id = ?
                    )
                    """,
                    Boolean.class,
                    missingProductId
                )
            )
        );

        long ordersBefore = countOrders();

        assertThrows(
            ProductNotFoundException.class,
            () -> orderService.placeOrder(
                request(
                    new CreateOrderItemRequest(
                        missingProductId, 1
                    )
                )
            )
        );

        assertEquals(
            ordersBefore,
            countOrders()
        );
    }

    // ========================================
    // TEST 6: MULTI-ITEM TRANSACTION ROLLBACK
    // ========================================

    @Test
    void secondProductInsufficient_rollsBackFirstProduct() {

        Integer productA =
            insertProduct(10, "19.99");

        Integer productB =
            insertProduct(1, "9.99");

        // TreeMap processes product A first.

        assertTrue(productA < productB);

        long ordersBefore = countOrders();

        assertThrows(
            InsufficientStockException.class,
            () -> orderService.placeOrder(
                request(
                    new CreateOrderItemRequest(
                        productA, 3
                    ),
                    new CreateOrderItemRequest(
                        productB, 2
                    )
                )
            )
        );

        // Product A must be restored.

        assertEquals(10, getStock(productA));

        assertEquals(1, getStock(productB));

        assertEquals(
            ordersBefore,
            countOrders()
        );

        assertEquals(
            0L,
            countOrdersForProduct(productA)
        );

        assertEquals(
            0L,
            countOrdersForProduct(productB)
        );
    }

    // ========================================
    // TEST 7: JPA PERSISTENCE CONTEXT
    // ========================================

    @Test
    void preloadedProduct_isRefreshedAfterAtomicUpdate() {

        Integer productId =
            insertProduct(10, "19.99");

        TransactionTemplate transaction =
            new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {

            Product product = entityManager.find(
                Product.class,
                productId
            );

            assertEquals(
                10,
                product.getStockQuantity()
            );

            orderService.placeOrder(
                request(
                    new CreateOrderItemRequest(
                        productId, 3
                    )
                )
            );

            // The existing managed entity must
            // reflect the updated database stock.

            assertEquals(
                7,
                product.getStockQuantity()
            );

            assertEquals(
                7,
                getStock(productId)
            );
        });

        assertEquals(7, getStock(productId));

        assertEquals(
            1L,
            countOrdersForProduct(productId)
        );
    }

    // ========================================
    // TEST 8: ROLLBACK AFTER ORDER PERSISTENCE
    // ========================================

    @Test
    void rollbackAfterOrderPersistence_restoresInventory() {

        Integer productId =
            insertProduct(10, "19.99");

        long ordersBefore = countOrders();

        TransactionTemplate transaction =
            new TransactionTemplate(transactionManager);

        Integer rolledBackOrderId =
            transaction.execute(status -> {

                OrderResponse response =
                    orderService.placeOrder(
                        request(
                            new CreateOrderItemRequest(
                                productId, 3
                            )
                        )
                    );

                assertNotNull(response.id());

                assertEquals(
                    7,
                    getStock(productId)
                );

                assertEquals(
                    1L,
                    countOrdersForProduct(productId)
                );

                // Force the entire transaction
                // to roll back after persistence.

                status.setRollbackOnly();

                return response.id();
            });

        assertNotNull(rolledBackOrderId);

        assertEquals(10, getStock(productId));

        assertEquals(
            ordersBefore,
            countOrders()
        );

        assertEquals(
            0L,
            countOrdersForProduct(productId)
        );

        Long persistedOrderCount =
            jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM orders
                WHERE id = ?
                """,
                Long.class,
                rolledBackOrderId
            );

        assertEquals(
            0L,
            persistedOrderCount.longValue()
        );
    }
}
