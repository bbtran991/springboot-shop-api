package com.shopapi.product;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;

public class ProductServiceTest {
    private ProductRepository productRepository;
    private ProductService productService;

    @BeforeEach
    void setUp() {
        productRepository = Mockito.mock(ProductRepository.class);
        productService = new ProductService(productRepository);
    }

    @Test
    void getAllProducts_returnsThreeProducts() {
        Product product1 = new Product(
            1, "iPad", new BigDecimal("299.99"), 5
        );

        Product product2 = new Product(
            2, "Keyboard", new BigDecimal("39.99"), 20
        );

        Product product3 = new Product(
            3, "Monitor", new BigDecimal("149.99"), 10
        );

        when(productRepository.findAll()).thenReturn(List.of(product1, product2, product3));

        List<Product> result = productService.getAllProducts();

        assertEquals(3, result.size());
        assertEquals("iPad", result.get(0).getName());
        assertEquals("Keyboard", result.get(1).getName());
        assertEquals("Monitor", result.get(2).getName());

        verify(productRepository).findAll();
    }

    @Test
    void getProductById_knownId_returnsProduct() {
        Product product = new Product(
            1, "iPad", new BigDecimal("299.99"), 5
        );

        when(productRepository.findById(1)).thenReturn(Optional.of(product));

        Product result = productService.getProductById(1);

        assertNotNull(result);
        assertEquals("iPad", result.getName());

        verify(productRepository).findById(1);
    }

    @Test
    void getProductById_unknownId_returnsNull() {
        when(productRepository.findById(999)).thenReturn(Optional.empty());

        Product result = productService.getProductById(999);

        assertNull(result);

        verify(productRepository).findById(999);
    }

    @Test
    void createProduct_negativePrice_throwsExceptionAndDoesNotSave() throws Exception {
        Product product = new Product();
        product.setName("Bad Product");
        product.setStockQuantity(5);

        setPrivatePrice(product, new BigDecimal("-10.00"));

        assertThrows(IllegalArgumentException.class, () -> {
            productService.createProduct(product);
        });

        verify(productRepository, never()).save(any(Product.class));
    }

    private void setPrivatePrice(
        Product product,
        BigDecimal price
    ) throws Exception {

        Field priceField =
            Product.class.getDeclaredField("price");

        priceField.setAccessible(true);

        priceField.set(product, price);
    }
}
