package com.fitness.ai_service.infrastructure.config;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {
    @Bean
    public Queue activityQueue(@Value("${rabbitmq.queue.name}") String queueName) {
        return new Queue(queueName, true);
    }

    @Bean
    public Queue activityDeletedQueue(
            @Value("${rabbitmq.deleted.queue.name:activity-deleted-queue}") String queueName) {
        return new Queue(queueName, true);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter("com.fitness.ai_service.application.dto");
    }
}
