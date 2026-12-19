package com.smartcommerce.orderservice.messaging;

import com.smartcommerce.orderservice.observability.CorrelationIdFilter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Sends a JSON event with the X-Request-Id Kafka header. Asynchronous: failures are logged and
 * counted ({@code kafka.publish{topic, outcome}} / kafka_publish_total) but never fail the caller,
 * whose transaction has already committed.
 */
@Component
public class CorrelatedKafkaPublisher {

    private static final Logger log = LoggerFactory.getLogger(CorrelatedKafkaPublisher.class);
    public static final String PUBLISH_METRIC = "kafka.publish";

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final MeterRegistry registry;

    public CorrelatedKafkaPublisher(KafkaTemplate<String, Object> kafkaTemplate, MeterRegistry registry) {
        this.kafkaTemplate = kafkaTemplate;
        this.registry = registry;
    }

    public void publish(OutboundEvent event) {
        ProducerRecord<String, Object> record = new ProducerRecord<>(event.topic(), event.key(), event.payload());
        record.headers().add(CorrelationIdFilter.HEADER, event.correlationId().getBytes(StandardCharsets.UTF_8));
        try {
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    failed(event, ex);
                } else {
                    registry.counter(PUBLISH_METRIC, "topic", event.topic(), "outcome", "success").increment();
                }
            });
        } catch (RuntimeException e) {
            // e.g. broker metadata unavailable within max.block.ms
            failed(event, e);
        }
    }

    private void failed(OutboundEvent event, Throwable ex) {
        registry.counter(PUBLISH_METRIC, "topic", event.topic(), "outcome", "failure").increment();
        log.error("Failed to publish event to {} (key {})", event.topic(), event.key(), ex);
    }
}
