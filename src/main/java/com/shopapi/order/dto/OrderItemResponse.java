
package com.shopapi.order.dto;

import java.math.BigDecimal;

public record OrderItemResponse(

    Integer id,

    Integer productId,

    String productName,

    Integer quantity,

    BigDecimal unitPrice,

    BigDecimal subtotal

) {
}

