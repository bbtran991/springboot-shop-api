
package com.shopapi.order;

import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.CreateOrderItemRequest;
import com.shopapi.order.dto.OrderResponse;

import com.shopapi.order.exception.ProductNotFoundException;
import com.shopapi.order.exception.InsufficientStockException;

import com.shopapi.order.mapper.OrderMapper;

import com.shopapi.product.Product;
import com.shopapi.product.ProductRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    private OrderService orderService;

    @BeforeEach
    void setUp() {

        orderService = new OrderService(
            orderRepository,
            productRepository,
            new OrderMapper()
        );
    }


    private Product createProduct(
            Integer id,
            String name,
            String price,
            int stock
    ) {

        return new Product(
            id,
            name,
            new BigDecimal(price),
            stock
        );
    }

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

    private void mockSuccessfulSave() {

        when(orderRepository.saveAndFlush(any(Order.class)))
            .thenAnswer(invocation -> {

                Order order = invocation.getArgument(0);

                order.setId(1);

                return order;
            });
    }


    @Test
    void placeOrder_validRequest_createsOrder() {

        Product product = createProduct(
            1, "iPhone", "799.99", 3
        );

        when(productRepository.findByIdForUpdate(1))
            .thenReturn(Optional.of(product));

        mockSuccessfulSave();

        OrderResponse response =
            orderService.placeOrder(createRequest(1, 1));

        assertNotNull(response);
        assertEquals(1, response.id());
        assertEquals(1, response.customerId());
        assertEquals("PENDING", response.status());

        assertEquals(
            new BigDecimal("799.99"),
            response.totalPrice()
        );

        assertEquals(1, response.items().size());
        assertEquals(2, product.getStockQuantity());

        verify(orderRepository)
            .saveAndFlush(any(Order.class));
    }


    @Test
    void placeOrder_multipleProducts_calculatesCorrectTotal() {

        Product keyboard = createProduct(
            1, "Keyboard", "19.99", 10
        );

        Product mouse = createProduct(
            2, "Mouse", "29.99", 10
        );

        when(productRepository.findByIdForUpdate(1))
            .thenReturn(Optional.of(keyboard));

        when(productRepository.findByIdForUpdate(2))
            .thenReturn(Optional.of(mouse));

        mockSuccessfulSave();

        CreateOrderRequest request =
            new CreateOrderRequest(
                1,
                List.of(
                    new CreateOrderItemRequest(1, 2),
                    new CreateOrderItemRequest(2, 3)
                )
            );

        OrderResponse response =
            orderService.placeOrder(request);

        assertEquals(
            new BigDecimal("129.95"),
            response.totalPrice()
        );

        assertEquals(2, response.items().size());
        assertEquals(8, keyboard.getStockQuantity());
        assertEquals(7, mouse.getStockQuantity());
    }


    @Test
    void placeOrder_duplicateProductIds_aggregatesQuantity() {

        Product product = createProduct(
            1, "Keyboard", "19.99", 10
        );

        when(productRepository.findByIdForUpdate(1))
            .thenReturn(Optional.of(product));

        mockSuccessfulSave();

        CreateOrderRequest request =
            new CreateOrderRequest(
                1,
                List.of(
                    new CreateOrderItemRequest(1, 2),
                    new CreateOrderItemRequest(1, 3)
                )
            );

        OrderResponse response =
            orderService.placeOrder(request);

        assertEquals(1, response.items().size());

        assertEquals(
            5,
            response.items().get(0).quantity()
        );

        assertEquals(
            new BigDecimal("99.95"),
            response.totalPrice()
        );

        assertEquals(5, product.getStockQuantity());

        verify(productRepository, times(1))
            .findByIdForUpdate(1);
    }


    @Test
    void placeOrder_exactAvailableStock_reducesStockToZero() {

        Product product = createProduct(
            1, "iPhone", "799.99", 3
        );

        when(productRepository.findByIdForUpdate(1))
            .thenReturn(Optional.of(product));

        mockSuccessfulSave();

        OrderResponse response =
            orderService.placeOrder(createRequest(1, 3));

        assertEquals(0, product.getStockQuantity());

        assertEquals(
            new BigDecimal("2399.97"),
            response.totalPrice()
        );
    }


    @Test
    void placeOrder_insufficientStock_throwsException() {

        Product product = createProduct(
            1, "iPhone", "799.99", 3
        );

        when(productRepository.findByIdForUpdate(1))
            .thenReturn(Optional.of(product));

        InsufficientStockException exception =
            assertThrows(
                InsufficientStockException.class,
                () -> orderService.placeOrder(
                    createRequest(1, 4)
                )
            );

        assertEquals(1, exception.getProductId());
        assertEquals(4, exception.getRequestedQuantity());
        assertEquals(3, exception.getAvailableQuantity());

        assertEquals(3, product.getStockQuantity());

        verifyNoInteractions(orderRepository);
    }


    @Test
    void placeOrder_missingProduct_throwsException() {

        when(productRepository.findByIdForUpdate(999))
            .thenReturn(Optional.empty());

        assertThrows(
            ProductNotFoundException.class,
            () -> orderService.placeOrder(
                createRequest(999, 1)
            )
        );

        verifyNoInteractions(orderRepository);
    }


    @Test
    void placeOrder_invalidCustomerId_rejectsRequest() {

        CreateOrderRequest request =
            new CreateOrderRequest(
                -1,
                List.of(
                    new CreateOrderItemRequest(1, 1)
                )
            );

        assertThrows(
            IllegalArgumentException.class,
            () -> orderService.placeOrder(request)
        );

        verifyNoInteractions(
            productRepository,
            orderRepository
        );
    }


    @Test
    void placeOrder_emptyItems_rejectsRequest() {

        CreateOrderRequest request =
            new CreateOrderRequest(
                1,
                List.of()
            );

        assertThrows(
            IllegalArgumentException.class,
            () -> orderService.placeOrder(request)
        );

        verifyNoInteractions(
            productRepository,
            orderRepository
        );
    }


    @Test
    void placeOrder_zeroQuantity_rejectsRequest() {

        assertThrows(
            IllegalArgumentException.class,
            () -> orderService.placeOrder(
                createRequest(1, 0)
            )
        );

        verifyNoInteractions(
            productRepository,
            orderRepository
        );
    }


    @Test
    void placeOrder_negativeQuantity_rejectsRequest() {

        assertThrows(
            IllegalArgumentException.class,
            () -> orderService.placeOrder(
                createRequest(1, -1)
            )
        );

        verifyNoInteractions(
            productRepository,
            orderRepository
        );
    }


    @Test
    void placeOrder_quantityOverflow_throwsException() {

        CreateOrderRequest request =
            new CreateOrderRequest(
                1,
                List.of(
                    new CreateOrderItemRequest(
                        1, Integer.MAX_VALUE
                    ),
                    new CreateOrderItemRequest(1, 1)
                )
            );

        assertThrows(
            ArithmeticException.class,
            () -> orderService.placeOrder(request)
        );

        verifyNoInteractions(
            productRepository,
            orderRepository
        );
    }


    @Test
    void placeOrder_locksProductsInAscendingIdOrder() {

        Product product1 = createProduct(
            1, "Keyboard", "19.99", 10
        );

        Product product2 = createProduct(
            2, "Mouse", "29.99", 10
        );

        Product product3 = createProduct(
            3, "Monitor", "149.99", 10
        );

        when(productRepository.findByIdForUpdate(1))
            .thenReturn(Optional.of(product1));

        when(productRepository.findByIdForUpdate(2))
            .thenReturn(Optional.of(product2));

        when(productRepository.findByIdForUpdate(3))
            .thenReturn(Optional.of(product3));

        mockSuccessfulSave();

        CreateOrderRequest request =
            new CreateOrderRequest(
                1,
                List.of(
                    new CreateOrderItemRequest(3, 1),
                    new CreateOrderItemRequest(1, 1),
                    new CreateOrderItemRequest(2, 1)
                )
            );

        orderService.placeOrder(request);

        InOrder lockOrder = inOrder(productRepository);

        lockOrder.verify(productRepository)
            .findByIdForUpdate(1);

        lockOrder.verify(productRepository)
            .findByIdForUpdate(2);

        lockOrder.verify(productRepository)
            .findByIdForUpdate(3);

        lockOrder.verifyNoMoreInteractions();
    }


    @Test
    void placeOrder_preservesHistoricalPurchasePrice() {

        Product product = createProduct(
            1, "Keyboard", "19.99", 10
        );

        when(productRepository.findByIdForUpdate(1))
            .thenReturn(Optional.of(product));

        when(orderRepository.saveAndFlush(any(Order.class)))
            .thenAnswer(invocation -> {

                Order order = invocation.getArgument(0);

                order.setId(1);

                product.setPrice(new BigDecimal("29.99"));

                return order;
            });

        OrderResponse response =
            orderService.placeOrder(createRequest(1, 3));

        assertEquals(
            new BigDecimal("19.99"),
            response.items().get(0).unitPrice()
        );

        assertEquals(
            new BigDecimal("59.97"),
            response.totalPrice()
        );
    }


    @Test
    void placeOrder_nullRequest_rejectsRequest() {

        assertThrows(
            IllegalArgumentException.class,
            () -> orderService.placeOrder(null)
        );

        verifyNoInteractions(
            productRepository,
            orderRepository
        );
    }


    @Test
    void placeOrder_persistenceFailure_propagatesException() {

        Product product = createProduct(
            1, "iPhone", "799.99", 3
        );

        when(productRepository.findByIdForUpdate(1))
            .thenReturn(Optional.of(product));

        RuntimeException databaseError =
            new RuntimeException("Database write failed");

        when(orderRepository.saveAndFlush(any(Order.class)))
            .thenThrow(databaseError);

        RuntimeException actual = assertThrows(
            RuntimeException.class,
            () -> orderService.placeOrder(
                createRequest(1, 1)
            )
        );

        assertSame(databaseError, actual);

        verify(orderRepository)
            .saveAndFlush(any(Order.class));
    }
}
