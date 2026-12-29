
package com.shopapi.order.exception;

public class InsufficientStockException extends RuntimeException {

    private final Integer productId;
    private final int requestedQuantity;
    private final int availableQuantity;

    public InsufficientStockException(
            Integer productId,
            int requestedQuantity,
            int availableQuantity
    ) {
        super(
            "Insufficient stock for product " + productId
            + ". Requested: " + requestedQuantity
            + ", Available: " + availableQuantity
        );

        this.productId = productId;
        this.requestedQuantity = requestedQuantity;
        this.availableQuantity = availableQuantity;
    }

    public Integer getProductId() {
        return productId;
    }

    public int getRequestedQuantity() {
        return requestedQuantity;
    }

    public int getAvailableQuantity() {
        return availableQuantity;
    }
}

