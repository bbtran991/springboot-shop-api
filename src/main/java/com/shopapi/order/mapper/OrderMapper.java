
package com.shopapi.order.mapper;

import com.shopapi.order.Order;
import com.shopapi.order.OrderItem;
import com.shopapi.order.dto.OrderResponse;
import com.shopapi.order.dto.OrderItemResponse;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrderMapper {

    public OrderItemResponse toItemResponse(OrderItem item) {

        return new OrderItemResponse(
            item.getId(),
            item.getProduct().getId(),
            item.getProductName(),
            item.getQuantity(),
            item.getUnitPrice(),
            item.getSubtotal()
        );
    }

    public OrderResponse toResponse(Order order) {

        List<OrderItemResponse> items = order.getItems()
            .stream()
            .map(this::toItemResponse)
            .toList();

        return new OrderResponse(
            order.getId(),
            order.getCustomerId(),
            order.getStatus(),
            order.getTotalPrice(),
            items
        );
    }
}
