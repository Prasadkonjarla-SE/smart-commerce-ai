package com.smartcommerce.orderservice.messaging;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Event payloads published by order-service. Every event has a unique {@code eventId} for
 * consumer deduplication (processed_kafka_events), an {@code eventType} and an ISO-8601
 * {@code occurredAt}. The X-Request-Id travels as a Kafka header, not in the body.
 */
public final class Events {

    public static final String ORDER_TOPIC = "commerce.order.events";
    public static final String INCIDENT_TOPIC = "commerce.incident.events";

    private Events() {
    }

    static String newId() {
        return UUID.randomUUID().toString();
    }

    static String now() {
        return Instant.now().toString();
    }

    /** commerce.order.events, key = orderId. Items carry the stock that was reserved. */
    public record OrderCreated(
            String eventId, String eventType, String occurredAt,
            UUID orderId, String orderNumber, UUID userId, String status,
            BigDecimal totalAmount, String currency, String paymentMethod, String paymentStatus,
            List<Line> items) {

        public static final String TYPE = "ORDER_CREATED";

        public record Line(UUID productId, int quantity, BigDecimal unitPrice) {
        }

        public static OrderCreated of(UUID orderId, String orderNumber, UUID userId, String status,
                                      BigDecimal totalAmount, String currency, String paymentMethod,
                                      String paymentStatus, List<Line> items) {
            return new OrderCreated(newId(), TYPE, now(), orderId, orderNumber, userId, status,
                    totalAmount, currency, paymentMethod, paymentStatus, items);
        }
    }

    /** commerce.incident.events, key = incidentId. Consumed by ai-service for triage. */
    public record IncidentSubmitted(
            String eventId, String eventType, String occurredAt,
            UUID incidentId, UUID orderId, String category, String requestedAction,
            boolean requiresHumanApproval, String description) {

        public static final String TYPE = "INCIDENT_SUBMITTED";

        public static IncidentSubmitted of(UUID incidentId, UUID orderId, String category,
                                           String requestedAction, boolean requiresHumanApproval,
                                           String description) {
            return new IncidentSubmitted(newId(), TYPE, now(), incidentId, orderId, category,
                    requestedAction, requiresHumanApproval, description);
        }
    }

    /** commerce.incident.events, key = incidentId. A human approved or rejected the action. */
    public record IncidentDecision(
            String eventId, String eventType, String occurredAt,
            UUID incidentId, UUID orderId, UUID auditId, String action, String decision,
            UUID actorUserId, String actorRole) {

        public static final String TYPE = "INCIDENT_DECISION";

        public static IncidentDecision of(UUID incidentId, UUID orderId, UUID auditId, String action,
                                          String decision, UUID actorUserId, String actorRole) {
            return new IncidentDecision(newId(), TYPE, now(), incidentId, orderId, auditId, action,
                    decision, actorUserId, actorRole);
        }
    }
}
