package com.smartcommerce.orderservice.observability;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Low-cardinality business counters (Prometheus names in brackets). Tags are enum values only:
 * never order, incident or user ids.
 * <ul>
 *   <li>orders.created {payment_method} [orders_created_total]</li>
 *   <li>orders.rejected {reason=insufficient_stock|product_unavailable} [orders_rejected_total]</li>
 *   <li>incidents.submitted {category} [incidents_submitted_total]</li>
 *   <li>incident.decisions {decision, role} [incident_decisions_total]</li>
 * </ul>
 */
@Component
public class OrderMetrics {

    public static final String ORDERS_CREATED = "orders.created";
    public static final String ORDERS_REJECTED = "orders.rejected";
    public static final String INCIDENTS_SUBMITTED = "incidents.submitted";
    public static final String INCIDENT_DECISIONS = "incident.decisions";

    private final MeterRegistry registry;

    public OrderMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void orderCreated(String paymentMethod) {
        registry.counter(ORDERS_CREATED, "payment_method", paymentMethod).increment();
    }

    public void orderRejected(String reason) {
        registry.counter(ORDERS_REJECTED, "reason", reason).increment();
    }

    public void incidentSubmitted(String category) {
        registry.counter(INCIDENTS_SUBMITTED, "category", category).increment();
    }

    public void incidentDecision(String decision, String role) {
        registry.counter(INCIDENT_DECISIONS, "decision", decision, "role", role).increment();
    }
}
