
package com.shopapi.order;

import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.OrderResponse;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import com.shopapi.idempotency.IdempotentCheckoutService;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;
    private final IdempotentCheckoutService idempotentCheckoutService;

    public OrderController(
            OrderService orderService,
            IdempotentCheckoutService idempotentCheckoutService
    ) {
        this.orderService = orderService;
        this.idempotentCheckoutService = idempotentCheckoutService;
    }

    // GET ALL ORDERS
    @GetMapping
    public List<Order> getAllOrders() {
        return orderService.getAllOrders();
    }

    // GET ORDER BY ID
    @GetMapping("/{id}")
    public ResponseEntity<Order> getOrderById(
            @PathVariable Integer id
    ) {
        Order order = orderService.getOrderById(id);

        if (order == null) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok(order);
    }

    // GET ORDERS BY CUSTOMER ID
    @GetMapping("/user/{customerId}")
    public List<Order> getOrdersByCustomerId(
            @PathVariable Integer customerId
    ) {
        return orderService.getOrdersByCustomerId(customerId);
    }

    // CREATE ORDER USING TRANSACTIONAL CHECKOUT

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @RequestHeader(
                value = "Idempotency-Key",
                required = false
            ) String idempotencyKey,

            @Valid @RequestBody CreateOrderRequest request
    ) {

        OrderResponse response;

        if (idempotencyKey == null) {

            response = orderService.placeOrder(request);

        } else {

            response = idempotentCheckoutService.checkout(
                idempotencyKey,
                request
            );
        }

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }


    // UPDATE ORDER STATUS
    @PatchMapping("/{id}/status")
    public ResponseEntity<?> updateOrderStatus(
            @PathVariable Integer id,
            @RequestBody String newStatus
    ) {
        try {
            newStatus = newStatus
                    .replace("\"", "")
                    .trim()
                    .toUpperCase();

            Order updatedOrder =
                    orderService.updateOrderStatus(
                        id,
                        newStatus
                    );

            if (updatedOrder == null) {
                return ResponseEntity.notFound().build();
            }

            return ResponseEntity.ok(updatedOrder);

        } catch (IllegalArgumentException e) {

            return ResponseEntity
                    .badRequest()
                    .body(e.getMessage());
        }
    }

    // DELETE ORDER
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteOrder(
            @PathVariable Integer id
    ) {
        boolean deleted = orderService.deleteOrder(id);

        if (!deleted) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.noContent().build();
    }
}
