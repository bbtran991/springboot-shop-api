
package com.shopapi.order.dto;

import java.math.BigDecimal;
import java.util.List;

public record OrderResponse(

    Integer id,

    Integer customerId,

    String status,

    BigDecimal totalPrice,

    List<OrderItemResponse> items

) {
    public OrderResponse {
        items = List.copyOf(items);
    }
}

