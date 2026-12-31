
package com.shopapi.idempotency;

import com.shopapi.order.dto.CreateOrderRequest;
import com.shopapi.order.dto.CreateOrderItemRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class RequestFingerprint {

    private RequestFingerprint() {
    }

    public static String generate(
            CreateOrderRequest request
    ) {

        StringBuilder canonical = new StringBuilder();

        canonical.append("v1|");

        canonical.append(request.customerId())
                 .append("|");

        for (CreateOrderItemRequest item : request.items()) {

            canonical.append(item.productId())
                     .append(":")
                     .append(item.quantity())
                     .append(";");
        }

        try {

            MessageDigest digest =
                MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                canonical.toString()
                    .getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                "SHA-256 algorithm unavailable",
                exception
            );
        }
    }
}
