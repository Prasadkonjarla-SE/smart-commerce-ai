package com.smartcommerce.orderservice.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface CatalogProductRepository extends JpaRepository<CatalogProduct, UUID> {

    /**
     * Atomically reserves stock: decrements only if the product is active and has enough units.
     * Returns 0 when it cannot (caller rolls the whole order back). The row lock taken here also
     * serialises concurrent orders for the same product, so stock can never go negative.
     */
    @Modifying
    @Query(value = """
            UPDATE products
               SET stock_quantity = stock_quantity - :qty
             WHERE id = :id AND active AND stock_quantity >= :qty
            """, nativeQuery = true)
    int reserveStock(@Param("id") UUID id, @Param("qty") int qty);
}
