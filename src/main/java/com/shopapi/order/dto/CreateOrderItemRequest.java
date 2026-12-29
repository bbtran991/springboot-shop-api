
package com.shopapi.order.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateOrderItemRequest(

    @NotNull(message = "Product ID is required")
    @Positive(message = "Product ID must be positive")
    Integer productId,

    @NotNull(message = "Quantity is required")
    @Positive(message = "Quantity must be positive")
    Integer quantity

) {
}


