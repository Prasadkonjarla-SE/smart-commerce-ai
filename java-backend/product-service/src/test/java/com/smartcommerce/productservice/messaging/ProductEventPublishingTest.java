package com.smartcommerce.productservice.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcommerce.productservice.entity.Product;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Uses the real producer settings from application.yml against an embedded broker: events are
 * plain JSON (no Java type headers) and carry the MDC correlation id as X-Request-Id.
 */
@SpringBootTest(classes = CorrelatedKafkaPublisher.class,
        properties = "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}")
@ImportAutoConfiguration(KafkaAutoConfiguration.class)
@EmbeddedKafka(partitions = 1, topics = ProductEvent.TOPIC)
class ProductEventPublishingTest {

    @Autowired
    CorrelatedKafkaPublisher publisher;
    @Autowired
    EmbeddedKafkaBroker broker;

    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void publishesJsonWithCorrelationIdHeader() throws Exception {
        Product product = product();
        MDC.put("correlationId", "req-product-42");

        publisher.publish(ProductEvent.TOPIC, product.getId().toString(),
                ProductEvent.of(ProductEvent.PRODUCT_CREATED, product));

        ConsumerRecord<String, String> record = consumeByKey(product.getId().toString());
        assertThat(header(record, "X-Request-Id")).isEqualTo("req-product-42");
        assertThat(record.headers().lastHeader("__TypeId__")).isNull();

        JsonNode body = json.readTree(record.value());
        assertThat(body.get("eventType").asText()).isEqualTo("PRODUCT_CREATED");
        assertThat(body.get("eventId").asText()).isNotBlank();
        assertThat(body.get("productId").asText()).isEqualTo(product.getId().toString());
        assertThat(body.get("name").asText()).isEqualTo("Test Kettle");
        assertThat(body.get("price").decimalValue()).isEqualByComparingTo("1299.00");
        assertThat(body.get("stockQuantity").asInt()).isEqualTo(7);
    }

    @Test
    void generatesCorrelationIdWhenNoRequestIsActive() {
        Product product = product();

        publisher.publish(ProductEvent.TOPIC, product.getId().toString(),
                ProductEvent.of(ProductEvent.STOCK_UPDATED, product));

        ConsumerRecord<String, String> record = consumeByKey(product.getId().toString());
        assertThat(header(record, "X-Request-Id")).matches("[0-9a-f-]{36}");
    }

    private static Product product() {
        Product p = new Product();
        p.setId(UUID.randomUUID());
        p.setName("Test Kettle");
        p.setDescription("1.5L electric kettle");
        p.setCategory("home-kitchen");
        p.setPrice(new BigDecimal("1299.00"));
        p.setStockQuantity(7);
        return p;
    }

    private ConsumerRecord<String, String> consumeByKey(String key) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(ProductEvent.TOPIC));
            long deadline = System.currentTimeMillis() + 15_000;
            while (System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(500))) {
                    if (key.equals(r.key())) {
                        return r;
                    }
                }
            }
        }
        throw new AssertionError("No event with key " + key + " on " + ProductEvent.TOPIC);
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        var h = record.headers().lastHeader(name);
        return h == null ? null : new String(h.value(), StandardCharsets.UTF_8);
    }
}
