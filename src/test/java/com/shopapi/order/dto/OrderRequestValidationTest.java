
package com.shopapi.order.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class OrderRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private CreateOrderItemRequest validItem() {
        return new CreateOrderItemRequest(1, 1);
    }

    @Test
    void validItem_hasNoViolations() {
        var item = validItem();

        assertTrue(validator.validate(item).isEmpty());
    }

    @Test
    void nullProductId_isRejected() {
        var item = new CreateOrderItemRequest(null, 1);

        assertFalse(validator.validate(item).isEmpty());
    }

    @Test
    void zeroProductId_isRejected() {
        var item = new CreateOrderItemRequest(0, 1);

        assertFalse(validator.validate(item).isEmpty());
    }

    @Test
    void negativeProductId_isRejected() {
        var item = new CreateOrderItemRequest(-1, 1);

        assertFalse(validator.validate(item).isEmpty());
    }

    @Test
    void nullQuantity_isRejected() {
        var item = new CreateOrderItemRequest(1, null);

        assertFalse(validator.validate(item).isEmpty());
    }

    @Test
    void zeroQuantity_isRejected() {
        var item = new CreateOrderItemRequest(1, 0);

        assertFalse(validator.validate(item).isEmpty());
    }

    @Test
    void negativeQuantity_isRejected() {
        var item = new CreateOrderItemRequest(1, -5);

        assertFalse(validator.validate(item).isEmpty());
    }

    @Test
    void validOrder_hasNoViolations() {
        var request = new CreateOrderRequest(
            1, List.of(validItem())
        );

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void nullCustomerId_isRejected() {
        var request = new CreateOrderRequest(
            null, List.of(validItem())
        );

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void zeroCustomerId_isRejected() {
        var request = new CreateOrderRequest(
            0, List.of(validItem())
        );

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void negativeCustomerId_isRejected() {
        var request = new CreateOrderRequest(
            -1, List.of(validItem())
        );

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void emptyItems_isRejected() {
        var request = new CreateOrderRequest(
            1, List.of()
        );

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void nullItems_isRejected() {
        var request = new CreateOrderRequest(1, null);

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void nullItem_isRejected() {
        var request = new CreateOrderRequest(
            1, Collections.singletonList(null)
        );

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void invalidNestedItem_isRejected() {
        var request = new CreateOrderRequest(
            1,
            List.of(new CreateOrderItemRequest(1, -1))
        );

        assertTrue(
            validator.validate(request)
                .stream()
                .anyMatch(violation ->
                    violation.getPropertyPath()
                        .toString()
                        .contains("quantity"))
        );
    }

    @Test
    void fiftyItems_isAccepted() {
        var request = new CreateOrderRequest(
            1, Collections.nCopies(50, validItem())
        );

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void moreThanFiftyItems_isRejected() {
        var request = new CreateOrderRequest(
            1, Collections.nCopies(51, validItem())
        );

        assertFalse(validator.validate(request).isEmpty());
    }
}


