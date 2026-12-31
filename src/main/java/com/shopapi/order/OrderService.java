
package com.shopapi.order;

import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.CreateOrderItemRequest;
import com.shopapi.order.dto.OrderResponse;

import com.shopapi.order.exception.ProductNotFoundException;
import com.shopapi.order.exception.InsufficientStockException;

import com.shopapi.order.mapper.OrderMapper;

import com.shopapi.product.Product;
import com.shopapi.product.ProductRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.shopapi.inventory.InventoryStrategy;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Value;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.hibernate.Hibernate;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final OrderMapper orderMapper;

    private static final Logger log =
        LoggerFactory.getLogger(OrderService.class);
    

    @Value("${shopapi.inventory.strategy:PESSIMISTIC}")
    private InventoryStrategy inventoryStrategy =
            InventoryStrategy.PESSIMISTIC;

    @PersistenceContext
    private EntityManager entityManager;


    public OrderService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            OrderMapper orderMapper
    ) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.orderMapper = orderMapper;
    }

    // ========================================
    // EXISTING ORDER OPERATIONS
    // ========================================

    public List<Order> getAllOrders() {
        return orderRepository.findAll();
    }

    public Order getOrderById(Integer id) {
        return orderRepository.findById(id).orElse(null);
    }

    // public Order createOrder(Order order) {
    //     order.setId(null);

    //     if (order.getStatus() == null
    //             || order.getStatus().isBlank()) {
    //         order.setStatus("PENDING");
    //     }

    //     return orderRepository.save(order);
    // }

    public Order updateOrderStatus(
            Integer id,
            String newStatus
    ) {
        Order order = orderRepository
                .findById(id)
                .orElse(null);

        if (order == null) {
            return null;
        }

        newStatus = newStatus.toUpperCase();

        if (!newStatus.equals("SHIPPED")
                && !newStatus.equals("DELIVERED")) {

            throw new IllegalArgumentException(
                "Status must be SHIPPED or DELIVERED."
            );
        }

        order.setStatus(newStatus);

        return orderRepository.save(order);
    }

    public boolean deleteOrder(Integer id) {

        if (!orderRepository.existsById(id)) {
            return false;
        }

        orderRepository.deleteById(id);

        return true;
    }

    public List<Order> getOrdersByCustomerId(
            Integer customerId
    ) {
        return orderRepository.findByCustomerId(customerId);
    }

    // ========================================
    // TRANSACTIONAL ORDER PROCESSING
    // ========================================

    @Transactional
    public OrderResponse placeOrder(
            CreateOrderRequest request
    ) {

        // Step 1: Validate the order request
        if (request == null
                || request.customerId() == null
                || request.customerId() <= 0
                || request.items() == null
                || request.items().isEmpty()
                || request.items().size() > 50) {

            throw new IllegalArgumentException(
                "Invalid order request"
            );
        }

        // Step 2: Aggregate duplicate product IDs
        // and maintain consistent lock ordering
        Map<Integer, Integer> requestedItems =
                new TreeMap<>();

        for (CreateOrderItemRequest item : request.items()) {

            if (item == null
                    || item.productId() == null
                    || item.productId() <= 0
                    || item.quantity() == null
                    || item.quantity() <= 0) {

                throw new IllegalArgumentException(
                    "Invalid order item"
                );
            }

            requestedItems.merge(
                item.productId(),
                item.quantity(),
                Math::addExact
            );
        }

        // Step 3: Initialize the order
        Order order = new Order();

        order.setCustomerId(request.customerId());
        order.setStatus("PENDING");

        BigDecimal totalPrice = BigDecimal.ZERO;
        int totalQuantity = 0;

        // Step 4: Process each requested product
        for (Map.Entry<Integer, Integer> entry
                : requestedItems.entrySet()) {

            Integer productId = entry.getKey();
            int quantity = entry.getValue();

            // Acquire a database row-level lock
            Product product;

            if (inventoryStrategy == InventoryStrategy.ATOMIC) {

                product = deductInventoryAtomically(
                    productId,
                    quantity
                );

            } else {

                product = productRepository
                    .findByIdForUpdate(productId)
                    .orElseThrow(
                        () -> new ProductNotFoundException(
                            productId
                        )
                    );

                if (product.getStockQuantity() < quantity) {

                    throw new InsufficientStockException(
                        productId,
                        quantity,
                        product.getStockQuantity()
                    );
                }
            }


            // Step 6: Create order item with price snapshot
            OrderItem orderItem = new OrderItem(
                order,
                product,
                quantity
            );

            order.addItem(orderItem);

            // Step 7: Calculate order totals
            totalPrice = totalPrice.add(
                orderItem.getSubtotal()
            );

            totalQuantity = Math.addExact(
                totalQuantity,
                quantity
            );

            // Step 8: Deduct inventory
            if (inventoryStrategy == InventoryStrategy.PESSIMISTIC) {

                product.setStockQuantity(
                    product.getStockQuantity() - quantity
                );
            }

        }

        // Step 9: Set the final order price
        order.setTotalPrice(totalPrice);

        // Temporary compatibility with legacy columns
        order.setQuantity(totalQuantity);

        order.setProductName(
            order.getItems().size() == 1
                ? order.getItems().get(0).getProductName()
                : "Multiple products"
        );

        // Step 10: Persist order and order items
        Order savedOrder =
                orderRepository.saveAndFlush(order);

        // Step 11: Convert Entity to Response DTO
        return orderMapper.toResponse(savedOrder);
    }

    // ========================================
    // ATOMIC INVENTORY PROCESSING
    // ========================================

    // ========================================
    // OPTIMIZED ATOMIC INVENTORY PROCESSING
    // ========================================

    private Product deductInventoryAtomically(
            Integer productId,
            int quantity
    ) {

        int affectedRows =
            productRepository.deductStockAtomically(
                productId,
                quantity
            );

        // Preserve existing error handling.
        if (affectedRows == 0) {

            Product product = productRepository
                .findById(productId)
                .orElseThrow(
                    () -> new ProductNotFoundException(
                        productId
                    )
                );

            entityManager.refresh(product);

            throw new InsufficientStockException(
                productId,
                quantity,
                product.getStockQuantity()
            );
        }

        if (affectedRows != 1) {

            throw new IllegalStateException(
                "Unexpected inventory update result: "
                + affectedRows
            );
        }

        // Obtain a managed reference after the SQL update.
        Product product = entityManager.getReference(
            Product.class,
            productId
        );

        if (Hibernate.isInitialized(product)) {

            // The entity may contain stale inventory data.
            entityManager.refresh(product);

        } else {

            // Load the updated data only once.
            Hibernate.initialize(product);
        }

        return product;
    }

    @PostConstruct
    private void logInventoryStrategy() {

        log.info(
            "Active inventory strategy: {}",
            inventoryStrategy
        );
    }

}
