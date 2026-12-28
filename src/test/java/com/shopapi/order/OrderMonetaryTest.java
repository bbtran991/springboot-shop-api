
package com.shopapi.order;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

public class OrderMonetaryTest {

    @Test
    void setTotalPrice_validPrice_preservesExactValue() {
        Order order = new Order();

        order.setTotalPrice(new BigDecimal("599.98"));

        assertEquals(
            new BigDecimal("599.98"),
            order.getTotalPrice()
        );
    }

    @Test
    void setTotalPrice_normalizesToTwoDecimalPlaces() {
        Order order = new Order();

        order.setTotalPrice(new BigDecimal("19.9"));

        assertEquals(
            new BigDecimal("19.90"),
            order.getTotalPrice()
        );
    }

    @Test
    void setTotalPrice_negativePrice_throwsException() {
        Order order = new Order();

        assertThrows(
            IllegalArgumentException.class,
            () -> order.setTotalPrice(
                new BigDecimal("-10.00")
            )
        );
    }

    @Test
    void setTotalPrice_nullPrice_throwsException() {
        Order order = new Order();

        assertThrows(
            IllegalArgumentException.class,
            () -> order.setTotalPrice(null)
        );
    }

    @Test
    void setTotalPrice_excessDecimalPlaces_throwsException() {
        Order order = new Order();

        assertThrows(
            IllegalArgumentException.class,
            () -> order.setTotalPrice(
                new BigDecimal("19.999")
            )
        );
    }

    @Test
    void setTotalPrice_maximumValidPrice_isAccepted() {
        Order order = new Order();

        order.setTotalPrice(
            new BigDecimal("9999999999.99")
        );

        assertEquals(
            new BigDecimal("9999999999.99"),
            order.getTotalPrice()
        );
    }

    @Test
    void setTotalPrice_exceedsPrecision_throwsException() {
        Order order = new Order();

        assertThrows(
            IllegalArgumentException.class,
            () -> order.setTotalPrice(
                new BigDecimal("10000000000.00")
            )
        );
    }

    @Test
    void setTotalPrice_zeroPrice_isAccepted() {
        Order order = new Order();

        order.setTotalPrice(BigDecimal.ZERO);

        assertEquals(
            new BigDecimal("0.00"),
            order.getTotalPrice()
        );
    }

    @Test
    void decimalAddition_preservesMonetaryPrecision() {
        BigDecimal firstPrice = new BigDecimal("0.10");
        BigDecimal secondPrice = new BigDecimal("0.20");

        BigDecimal total = firstPrice.add(secondPrice);

        Order order = new Order();
        order.setTotalPrice(total);

        assertEquals(
            new BigDecimal("0.30"),
            order.getTotalPrice()
        );
    }

    @Test
    void decimalMultiplication_preservesMonetaryPrecision() {
        BigDecimal unitPrice = new BigDecimal("19.99");
        int quantity = 3;

        BigDecimal total = unitPrice.multiply(
            BigDecimal.valueOf(quantity)
        );

        Order order = new Order();
        order.setTotalPrice(total);

        assertEquals(
            new BigDecimal("59.97"),
            order.getTotalPrice()
        );
    }
}
