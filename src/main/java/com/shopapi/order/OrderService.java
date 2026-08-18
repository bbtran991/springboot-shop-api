package com.shopapi.order;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class OrderService {
    private OrderRepository orderRepository;

    public OrderService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public List<Order> getAllOrders() {
        return orderRepository.findAll();
    }

    public Order getOrderById(Integer id) {
        return orderRepository.findById(id).orElse(null);
    }

    public Order createOrder(Order order) {
        order.setId(null);

        if (order.getStatus() == null || order.getStatus().isBlank()) {
            order.setStatus("PENDING");
        }

        return orderRepository.save(order);
    }

    public Order updateOrderStatus(Integer id, String newStatus) {
        Order order = orderRepository.findById(id).orElse(null);

        if (order == null) {
            return null;
        }

        newStatus = newStatus.toUpperCase();

        if (!newStatus.equals("SHIPPED") && !newStatus.equals("DELIVERED")) {
            throw new IllegalArgumentException("Status must be SHIPPED or DELIVERED.");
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

    public List<Order> getOrdersByCustomerId(Integer customerId) {
        return orderRepository.findByCustomerId(customerId);
    }
}
