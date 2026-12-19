package com.smartcommerce.orderservice.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Topics this service owns; KafkaAdmin creates them on startup if missing. */
@Configuration
public class KafkaTopicsConfig {

    @Bean
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(Events.ORDER_TOPIC).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic incidentEventsTopic() {
        return TopicBuilder.name(Events.INCIDENT_TOPIC).partitions(3).replicas(1).build();
    }
}
