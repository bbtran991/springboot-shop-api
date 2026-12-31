
package com.shopapi.exception;

import com.shopapi.order.exception.ProductNotFoundException;
import com.shopapi.order.exception.InsufficientStockException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import com.shopapi.idempotency.IdempotencyConflictException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ProductNotFoundException.class)
    public ResponseEntity<ApiError> handleProductNotFound(
            ProductNotFoundException ex
    ) {
        return buildError(
            HttpStatus.NOT_FOUND,
            "PRODUCT_NOT_FOUND",
            ex.getMessage(),
            Map.of()
        );
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<ApiError> handleInsufficientStock(
            InsufficientStockException ex
    ) {
        return buildError(
            HttpStatus.CONFLICT,
            "INSUFFICIENT_STOCK",
            ex.getMessage(),
            Map.of(
                "productId",
                String.valueOf(ex.getProductId()),

                "requestedQuantity",
                String.valueOf(ex.getRequestedQuantity()),

                "availableQuantity",
                String.valueOf(ex.getAvailableQuantity())
            )
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(
            MethodArgumentNotValidException ex
    ) {
        Map<String, String> errors =
                new LinkedHashMap<>();

        ex.getBindingResult()
            .getFieldErrors()
            .forEach(error ->
                errors.putIfAbsent(
                    error.getField(),
                    error.getDefaultMessage()
                )
            );

        return buildError(
            HttpStatus.BAD_REQUEST,
            "VALIDATION_FAILED",
            "Request validation failed",
            errors
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(
            IllegalArgumentException ex
    ) {
        return buildError(
            HttpStatus.BAD_REQUEST,
            "INVALID_REQUEST",
            ex.getMessage(),
            Map.of()
        );
    }

    @ExceptionHandler(ArithmeticException.class)
    public ResponseEntity<ApiError> handleArithmetic(
            ArithmeticException ex
    ) {
        return buildError(
            HttpStatus.BAD_REQUEST,
            "NUMERIC_OVERFLOW",
            "A numeric value exceeds the supported range",
            Map.of()
        );
    }


    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiError> handleIdempotencyConflict(
            IdempotencyConflictException exception
    ) {

        return buildError(
            HttpStatus.CONFLICT,
            "IDEMPOTENCY_CONFLICT",
            exception.getMessage(),
            Map.of()
        );
    }

    private ResponseEntity<ApiError> buildError(
            HttpStatus status,
            String code,
            String message,
            Map<String, String> details
    ) {
        ApiError error = new ApiError(
            Instant.now(),
            status.value(),
            code,
            message,
            details
        );

        return ResponseEntity
                .status(status)
                .body(error);
    }
}

