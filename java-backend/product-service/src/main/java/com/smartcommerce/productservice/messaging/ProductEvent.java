package com.smartcommerce.productservice.messaging;

import com.smartcommerce.productservice.entity.Product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Payload on {@code commerce.product.events} (key = productId). {@code eventId} lets consumers
 * deduplicate (processed_kafka_events); the ai-service uses the text fields to refresh embeddings.
 */
public record ProductEvent(
        String eventId,
        String eventType,
        String occurredAt,
        UUID productId,
        String name,
        String description,
        String category,
        BigDecimal price,
        Integer stockQuantity) {

    public static final String TOPIC = "commerce.product.events";
    public static final String PRODUCT_CREATED = "PRODUCT_CREATED";
    public static final String PRODUCT_UPDATED = "PRODUCT_UPDATED";
    public static final String STOCK_UPDATED = "STOCK_UPDATED";

    public static ProductEvent of(String eventType, Product product) {
        return new ProductEvent(UUID.randomUUID().toString(), eventType, Instant.now().toString(),
                product.getId(), product.getName(), product.getDescription(), product.getCategory(),
                product.getPrice(), product.getStockQuantity());
    }
}
