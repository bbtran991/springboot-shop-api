
package com.shopapi.idempotency;

public class IdempotencyConflictException
        extends RuntimeException {

    public IdempotencyConflictException() {

        super(
            "Idempotency key has already been used "
            + "with a different request payload."
        );
    }
}
