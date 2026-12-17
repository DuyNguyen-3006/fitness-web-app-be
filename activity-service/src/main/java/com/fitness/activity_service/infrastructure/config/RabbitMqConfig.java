package com.fitness.activity_service.infrastructure.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {

    @Value("${rabbitmq.queue.name}")
    private String queue;
    @Value("${rabbitmq.exchange.name}")
    private String exchange;
    @Value("${rabbitmq.routing.key}")
    private String routingKey;
    @Value("${rabbitmq.dlx.name:fitness-dlx}")
    private String deadLetterExchange;
    @Value("${rabbitmq.dlq.name:activity-dlq}")
    private String deadLetterQueue;
    @Value("${rabbitmq.dlq.routing.key:activity.tracking.dlq}")
    private String deadLetterRoutingKey;
    @Value("${rabbitmq.deleted.queue.name:activity-deleted-queue}")
    private String deletedQueue;
    @Value("${rabbitmq.deleted.routing.key:activity.deleted}")
    private String deletedRoutingKey;
    @Value("${rabbitmq.notification.queue.name:notification-queue}")
    private String notificationQueue;
    @Value("${rabbitmq.notification.routing.key:notification.events}")
    private String notificationRoutingKey;

    @Bean
    public Queue activityQueue() {
        return QueueBuilder.durable(queue)
                .withArgument("x-dead-letter-exchange", deadLetterExchange)
                .withArgument("x-dead-letter-routing-key", deadLetterRoutingKey)
                .build();
    }

    @Bean
    public Queue activityDeadLetterQueue() {
        return QueueBuilder.durable(deadLetterQueue).build();
    }

    @Bean
    public Queue activityDeletedQueue() {
        return new Queue(deletedQueue, true);
    }

    @Bean
    public Queue notificationQueue() {
        return new Queue(notificationQueue, true);
    }

    @Bean
    public DirectExchange activityExchange() {
        return new DirectExchange(exchange);
    }

    @Bean
    public DirectExchange activityDeadLetterExchange() {
        return new DirectExchange(deadLetterExchange);
    }

    @Bean
    public Binding activityBinding(
            @Qualifier("activityQueue") Queue activityQueue,
            @Qualifier("activityExchange") DirectExchange activityExchange) {
        return BindingBuilder.bind(activityQueue).to(activityExchange).with(routingKey);
    }

    @Bean
    public Binding activityDeadLetterBinding(
            @Qualifier("activityDeadLetterQueue") Queue activityDeadLetterQueue,
            @Qualifier("activityDeadLetterExchange") DirectExchange activityDeadLetterExchange) {
        return BindingBuilder.bind(activityDeadLetterQueue)
                .to(activityDeadLetterExchange)
                .with(deadLetterRoutingKey);
    }

    @Bean
    public Binding activityDeletedBinding(
            @Qualifier("activityDeletedQueue") Queue activityDeletedQueue,
            @Qualifier("activityExchange") DirectExchange activityExchange) {
        return BindingBuilder.bind(activityDeletedQueue).to(activityExchange).with(deletedRoutingKey);
    }

    @Bean
    public Binding notificationBinding(
            @Qualifier("notificationQueue") Queue notificationQueue,
            @Qualifier("activityExchange") DirectExchange activityExchange) {
        return BindingBuilder.bind(notificationQueue).to(activityExchange).with(notificationRoutingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter(
                "com.fitness.common.events",
                "com.fitness.activity_service.application.dto.activity");
    }
}
