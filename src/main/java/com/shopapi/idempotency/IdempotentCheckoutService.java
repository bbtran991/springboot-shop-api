
package com.shopapi.idempotency;

import com.shopapi.order.OrderService;

import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.OrderResponse;

import jakarta.validation.Validator;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import java.util.regex.Pattern;

@Service
public class IdempotentCheckoutService {

    private static final Pattern KEY_PATTERN =
        Pattern.compile("[A-Za-z0-9._:-]{1,128}");

    private final OrderService orderService;
    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    public IdempotentCheckoutService(
            OrderService orderService,
            JdbcTemplate jdbcTemplate,
            JsonMapper jsonMapper,
            Validator validator
    ) {

        this.orderService = orderService;
        this.jdbcTemplate = jdbcTemplate;
        this.jsonMapper = jsonMapper;
        this.validator = validator;
    }

    // ========================================
    // IDEMPOTENT CHECKOUT
    // ========================================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse checkout(
            String key,
            CreateOrderRequest request
    ) {

        validateKey(key);

        if (request == null
                || !validator.validate(request).isEmpty()) {

            throw new IllegalArgumentException(
                "Invalid checkout request."
            );
        }

        Integer customerId = request.customerId();

        String requestHash =
            RequestFingerprint.generate(request);

        // Atomically attempt to claim the key.

        int inserted = jdbcTemplate.update(
            """
            INSERT INTO idempotency_records (
                customer_id,
                idempotency_key,
                request_hash
            )
            VALUES (?, ?, ?)
            ON CONFLICT (
                customer_id,
                idempotency_key
            )
            DO NOTHING
            """,
            customerId,
            key,
            requestHash
        );

        // Another transaction already used this key.

        if (inserted == 0) {

            return replayExistingResponse(
                customerId,
                key,
                requestHash
            );
        }

        if (inserted != 1) {

            throw new IllegalStateException(
                "Unexpected idempotency claim result."
            );
        }

        // Reuse existing transactional order processing.

        OrderResponse response =
            orderService.placeOrder(request);

        String responseBody =
            jsonMapper.writeValueAsString(response);

        // Store the completed response snapshot.

        int updated = jdbcTemplate.update(
            """
            UPDATE idempotency_records
            SET response_body = ?,
                completed_at = CURRENT_TIMESTAMP
            WHERE customer_id = ?
              AND idempotency_key = ?
              AND completed_at IS NULL
            """,
            responseBody,
            customerId,
            key
        );

        if (updated != 1) {

            throw new IllegalStateException(
                "Failed to complete idempotency record."
            );
        }

        return response;
    }

    // ========================================
    // REPLAY EXISTING RESPONSE
    // ========================================

    private OrderResponse replayExistingResponse(
            Integer customerId,
            String key,
            String requestHash
    ) {

        StoredResponse stored =
            jdbcTemplate.queryForObject(
                """
                SELECT request_hash,
                       response_body
                FROM idempotency_records
                WHERE customer_id = ?
                  AND idempotency_key = ?
                """,
                (resultSet, rowNumber) ->
                    new StoredResponse(
                        resultSet.getString(
                            "request_hash"
                        ),
                        resultSet.getString(
                            "response_body"
                        )
                    ),
                customerId,
                key
            );

        if (stored == null) {

            throw new IllegalStateException(
                "Idempotency record not found."
            );
        }

        if (!stored.requestHash().equals(requestHash)) {

            throw new IdempotencyConflictException();
        }

        if (stored.responseBody() == null) {

            throw new IllegalStateException(
                "Incomplete idempotency record."
            );
        }

        return jsonMapper.readValue(
            stored.responseBody(),
            OrderResponse.class
        );
    }

    // ========================================
    // VALIDATION
    // ========================================

    private void validateKey(String key) {

        if (key == null
                || !KEY_PATTERN.matcher(key).matches()) {

            throw new IllegalArgumentException(
                "Idempotency key must contain "
                + "1 to 128 valid characters."
            );
        }
    }

    private record StoredResponse(
        String requestHash,
        String responseBody
    ) {
    }
}
