package com.smartcommerce.orderservice.messaging;

import com.smartcommerce.orderservice.observability.CorrelationIdFilter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Services call {@link #publishAfterCommit}; the event is sent to Kafka only if the surrounding
 * transaction commits, so a rolled-back order never produces an ORDER_CREATED event.
 * <p>
 * Delivery is at-most-once if the process dies between commit and send; a transactional outbox
 * table would close that gap later. Consumers deduplicate on {@code eventId}.
 */
@Component
public class EventOutbox {

    private final ApplicationEventPublisher applicationEvents;
    private final CorrelatedKafkaPublisher kafka;

    public EventOutbox(ApplicationEventPublisher applicationEvents, CorrelatedKafkaPublisher kafka) {
        this.applicationEvents = applicationEvents;
        this.kafka = kafka;
    }

    public void publishAfterCommit(String topic, String key, Object payload) {
        applicationEvents.publishEvent(
                new OutboundEvent(topic, key, payload, CorrelationIdFilter.currentOrNew()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void onCommitted(OutboundEvent event) {
        kafka.publish(event);
    }
}
