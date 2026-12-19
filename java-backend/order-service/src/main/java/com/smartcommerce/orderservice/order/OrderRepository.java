package com.smartcommerce.orderservice.order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface OrderRepository extends JpaRepository<OrderEntity, UUID> {

    /** Uses ix_orders_user_placed (user_id, placed_at DESC). */
    Page<OrderEntity> findByUserId(UUID userId, Pageable pageable);
}
