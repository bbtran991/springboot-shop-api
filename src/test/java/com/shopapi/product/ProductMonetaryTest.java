
package com.shopapi.product;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

public class ProductMonetaryTest {

    @Test
    void setPrice_validPrice_preservesExactValue() {
        Product product = new Product();

        product.setPrice(new BigDecimal("799.99"));

        assertEquals(
            new BigDecimal("799.99"),
            product.getPrice()
        );
    }

    @Test
    void setPrice_oneDecimalPlace_normalizesToTwo() {
        Product product = new Product();

        product.setPrice(new BigDecimal("19.9"));

        assertEquals(
            new BigDecimal("19.90"),
            product.getPrice()
        );
    }

    @Test
    void setPrice_negativePrice_throwsException() {
        Product product = new Product();

        assertThrows(
            IllegalArgumentException.class,
            () -> product.setPrice(
                new BigDecimal("-10.00")
            )
        );
    }

    @Test
    void setPrice_nullPrice_throwsException() {
        Product product = new Product();

        assertThrows(
            IllegalArgumentException.class,
            () -> product.setPrice(null)
        );
    }

    @Test
    void setPrice_excessDecimalPlaces_throwsException() {
        Product product = new Product();

        assertThrows(
            IllegalArgumentException.class,
            () -> product.setPrice(
                new BigDecimal("19.999")
            )
        );
    }

    @Test
    void setPrice_maximumValidPrice_isAccepted() {
        Product product = new Product();

        product.setPrice(
            new BigDecimal("9999999999.99")
        );

        assertEquals(
            new BigDecimal("9999999999.99"),
            product.getPrice()
        );
    }

    @Test
    void setPrice_priceExceedsPrecision_throwsException() {
        Product product = new Product();

        assertThrows(
            IllegalArgumentException.class,
            () -> product.setPrice(
                new BigDecimal("10000000000.00")
            )
        );
    }

    @Test
    void setPrice_zeroPrice_isAccepted() {
        Product product = new Product();

        product.setPrice(BigDecimal.ZERO);

        assertEquals(
            new BigDecimal("0.00"),
            product.getPrice()
        );
    }
}

