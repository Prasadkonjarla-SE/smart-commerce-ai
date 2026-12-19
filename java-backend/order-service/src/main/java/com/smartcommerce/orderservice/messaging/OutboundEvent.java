package com.smartcommerce.orderservice.messaging;

/**
 * An event to publish once the current database transaction commits. The correlation id is
 * captured when the event is created, so the Kafka header matches the originating request.
 */
public record OutboundEvent(String topic, String key, Object payload, String correlationId) {
}
