package com.fitness.ai_service.infrastructure.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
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
    public Queue notificationQueue(
            @Value("${rabbitmq.notification.queue.name:notification-queue}") String queueName) {
        return new Queue(queueName, true);
    }

    @Bean
    public DirectExchange fitnessExchange(
            @Value("${rabbitmq.exchange.name:fitness-exchange}") String exchangeName) {
        return new DirectExchange(exchangeName);
    }

    @Bean
    public Binding notificationBinding(
            @Qualifier("notificationQueue") Queue notificationQueue,
            DirectExchange fitnessExchange,
            @Value("${rabbitmq.notification.routing.key:notification.events}") String routingKey) {
        return BindingBuilder.bind(notificationQueue).to(fitnessExchange).with(routingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter("com.fitness.ai_service.application.dto", "com.fitness.common.events");
    }
}
