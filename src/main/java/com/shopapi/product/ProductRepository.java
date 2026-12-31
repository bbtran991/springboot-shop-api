

package com.shopapi.product;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ProductRepository
        extends JpaRepository<Product, Integer> {

    List<Product> findByNameContaining(String name);

    // ========================================
    // STRATEGY A: PESSIMISTIC LOCKING
    // ========================================

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(
        @Param("id") Integer id
    );

    // ========================================
    // STRATEGY B: ATOMIC INVENTORY UPDATE
    // ========================================

    @Modifying(flushAutomatically = true)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(
        value = """
            UPDATE products
            SET stock_quantity = stock_quantity - :quantity
            WHERE id = :productId
              AND stock_quantity >= :quantity
              AND :quantity > 0
            """,
        nativeQuery = true
    )
    int deductStockAtomically(
        @Param("productId") Integer productId,
        @Param("quantity") int quantity
    );
}

