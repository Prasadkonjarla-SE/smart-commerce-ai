package com.smartcommerce.productservice.messaging;

import com.smartcommerce.productservice.observability.CorrelationIdFilter;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Sends JSON events with the current request's correlation id as the {@code X-Request-Id}
 * Kafka header. Sending is asynchronous; a failure is logged and never fails the caller.
 */
@Component
public class CorrelatedKafkaPublisher {

    private static final Logger log = LoggerFactory.getLogger(CorrelatedKafkaPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public CorrelatedKafkaPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(String topic, String key, Object payload) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (correlationId == null) {
            // Not inside an HTTP request (e.g. a scheduled job): start a new correlation chain.
            correlationId = UUID.randomUUID().toString();
        }
        ProducerRecord<String, Object> record = new ProducerRecord<>(topic, key, payload);
        record.headers().add(CorrelationIdFilter.HEADER, correlationId.getBytes(StandardCharsets.UTF_8));

        try {
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish event to {} (key {})", topic, key, ex);
                } else {
                    log.debug("Published event to {} (key {})", topic, key);
                }
            });
        } catch (RuntimeException e) {
            // e.g. broker metadata unavailable within max.block.ms
            log.error("Failed to publish event to {} (key {})", topic, key, e);
        }
    }
}
