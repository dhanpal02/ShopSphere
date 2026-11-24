package com.shopsphere.shopsphere.product.repository;

import com.shopsphere.shopsphere.product.entity.Product;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository
        extends JpaRepository<Product, Long> {

    boolean existsByName(String name);

    Page<Product>
    findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCaseOrCategoryContainingIgnoreCase(
            String name,
            String description,
            String category,
            Pageable pageable
    );

    @Modifying
    @Query("""
        UPDATE Product p
        SET p.stock = p.stock - :quantity
        WHERE p.id = :productId
          AND p.stock >= :quantity
    """)
    int decreaseStockIfAvailable(
            @Param("productId") Long productId,
            @Param("quantity") int quantity
    );

    @Modifying
        @Query("""
        UPDATE Product p
        SET p.stock = p.stock + :quantity,
                p.updatedAt = :updatedAt
        WHERE p.id = :productId
        """)
        int increaseStock(
                @Param("productId") Long productId,
                @Param("quantity") int quantity,
                @Param("updatedAt") LocalDateTime updatedAt);
}