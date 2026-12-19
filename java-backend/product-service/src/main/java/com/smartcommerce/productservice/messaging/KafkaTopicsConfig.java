package com.smartcommerce.productservice.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Declares the topic this service owns; KafkaAdmin creates it on startup if missing. */
@Configuration
public class KafkaTopicsConfig {

    @Bean
    NewTopic productEventsTopic() {
        return TopicBuilder.name(ProductEvent.TOPIC).partitions(3).replicas(1).build();
    }
}
