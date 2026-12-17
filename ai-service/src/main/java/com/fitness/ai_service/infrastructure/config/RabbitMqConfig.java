package com.fitness.ai_service.infrastructure.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@Slf4j
public class RabbitMqConfig {

    @Bean
    public Queue activityQueue(
            @Value("${rabbitmq.queue.name}") String queueName,
            @Value("${rabbitmq.dlx.name:fitness-dlx}") String deadLetterExchange,
            @Value("${rabbitmq.dlq.routing.key:activity.tracking.dlq}") String deadLetterRoutingKey) {
        return QueueBuilder.durable(queueName)
                .withArgument("x-dead-letter-exchange", deadLetterExchange)
                .withArgument("x-dead-letter-routing-key", deadLetterRoutingKey)
                .build();
    }

    @Bean
    public Queue activityDeadLetterQueue(
            @Value("${rabbitmq.dlq.name:activity-dlq}") String deadLetterQueueName) {
        return QueueBuilder.durable(deadLetterQueueName).build();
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
    public DirectExchange activityDeadLetterExchange(
            @Value("${rabbitmq.dlx.name:fitness-dlx}") String deadLetterExchangeName) {
        return new DirectExchange(deadLetterExchangeName);
    }

    @Bean
    public Binding activityBinding(
            @Qualifier("activityQueue") Queue activityQueue,
            @Qualifier("fitnessExchange") DirectExchange fitnessExchange,
            @Value("${rabbitmq.routing.key:activity.tracking}") String routingKey) {
        return BindingBuilder.bind(activityQueue).to(fitnessExchange).with(routingKey);
    }

    @Bean
    public Binding activityDeadLetterBinding(
            @Qualifier("activityDeadLetterQueue") Queue activityDeadLetterQueue,
            @Qualifier("activityDeadLetterExchange") DirectExchange activityDeadLetterExchange,
            @Value("${rabbitmq.dlq.routing.key:activity.tracking.dlq}") String deadLetterRoutingKey) {
        return BindingBuilder.bind(activityDeadLetterQueue)
                .to(activityDeadLetterExchange)
                .with(deadLetterRoutingKey);
    }

    @Bean
    public Binding notificationBinding(
            @Qualifier("notificationQueue") Queue notificationQueue,
            @Qualifier("fitnessExchange") DirectExchange fitnessExchange,
            @Value("${rabbitmq.notification.routing.key:notification.events}") String routingKey) {
        return BindingBuilder.bind(notificationQueue).to(fitnessExchange).with(routingKey);
    }

    @Bean
    public MessageRecoverer activityMessageRecoverer(
            @Value("${rabbitmq.queue.name}") String activityQueueName,
            @Value("${rabbitmq.dlq.name:activity-dlq}") String deadLetterQueueName) {
        RejectAndDontRequeueRecoverer delegate = new RejectAndDontRequeueRecoverer(
                "Retries exhausted for RabbitMQ message; rejecting without requeue (activity DLQ="
                        + deadLetterQueueName + ")");
        return (Message message, Throwable cause) -> {
            String sourceQueue = message != null && message.getMessageProperties() != null
                    ? message.getMessageProperties().getConsumerQueue()
                    : "unknown";
            String messageId = message != null && message.getMessageProperties() != null
                    ? message.getMessageProperties().getMessageId()
                    : null;
            String causeType = cause == null ? "unknown" : cause.getClass().getSimpleName();
            if (activityQueueName.equals(sourceQueue)) {
                log.error("Dead-lettering message (messageId={}) from queue {} to {} after retries exhausted (cause={})",
                        messageId, sourceQueue, deadLetterQueueName, causeType);
            } else {
                log.error("Rejecting message (messageId={}) from queue {} without requeue after retries exhausted (cause={})",
                        messageId, sourceQueue, causeType);
            }
            delegate.recover(message, cause);
        };
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter("com.fitness.ai_service.application.dto", "com.fitness.common.events");
    }
}
