package com.fitness.activity_service.application.services;

import com.fitness.common.events.NotificationEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class NotificationEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @Value("${rabbitmq.exchange.name:fitness-exchange}")
    private String exchange = "fitness-exchange";
    @Value("${rabbitmq.notification.routing.key:notification.events}")
    private String routingKey = "notification.events";

    @Autowired
    public NotificationEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(NotificationEvent event) {
        if (event == null || rabbitTemplate == null) {
            return;
        }
        try {
            rabbitTemplate.convertAndSend(exchange, routingKey, event);
        } catch (Exception ex) {
            log.warn("Failed to publish notification event type={} userId={}: {}",
                    event.type(), event.userId(), ex.getMessage());
        }
    }
}
