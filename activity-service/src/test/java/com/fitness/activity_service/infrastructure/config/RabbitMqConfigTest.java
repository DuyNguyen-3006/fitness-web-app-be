package com.fitness.activity_service.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RabbitMqConfigTest {

    @Autowired
    @Qualifier("activityQueue")
    private Queue activityQueue;

    @Autowired
    @Qualifier("activityDeadLetterQueue")
    private Queue activityDeadLetterQueue;

    @Autowired
    @Qualifier("activityExchange")
    private DirectExchange activityExchange;

    @Autowired
    @Qualifier("activityDeadLetterExchange")
    private DirectExchange activityDeadLetterExchange;

    @Autowired
    @Qualifier("activityBinding")
    private Binding activityBinding;

    @Autowired
    @Qualifier("activityDeadLetterBinding")
    private Binding activityDeadLetterBinding;

    @Autowired
    @Qualifier("activityDeletedBinding")
    private Binding activityDeletedBinding;

    @Autowired
    @Qualifier("notificationBinding")
    private Binding notificationBinding;

    @Test
    void declaresDurableActivityQueueWithMatchingDeadLetterArguments() {
        assertThat(activityQueue.getName()).isEqualTo("activity-test-queue");
        assertThat(activityQueue.isDurable()).isTrue();
        assertThat(activityQueue.getArguments())
                .containsEntry("x-dead-letter-exchange", "fitness-test-dlx")
                .containsEntry("x-dead-letter-routing-key", "activity.test.dlq");

        assertThat(activityDeadLetterExchange.getName()).isEqualTo("fitness-test-dlx");
        assertThat(activityDeadLetterQueue.getName()).isEqualTo("activity-test-dlq");
        assertThat(activityDeadLetterQueue.isDurable()).isTrue();

        assertThat(activityBinding.getDestination()).isEqualTo("activity-test-queue");
        assertThat(activityBinding.getExchange()).isEqualTo(activityExchange.getName());
        assertThat(activityBinding.getRoutingKey()).isEqualTo("activity.test");

        assertThat(activityDeadLetterBinding.getDestination()).isEqualTo("activity-test-dlq");
        assertThat(activityDeadLetterBinding.getExchange()).isEqualTo("fitness-test-dlx");
        assertThat(activityDeadLetterBinding.getRoutingKey()).isEqualTo("activity.test.dlq");

        assertThat(activityDeletedBinding.getDestination()).isEqualTo("activity-deleted-test-queue");
        assertThat(activityDeletedBinding.getExchange()).isEqualTo(activityExchange.getName());
        assertThat(activityDeletedBinding.getRoutingKey()).isEqualTo("activity.deleted.test");

        assertThat(notificationBinding.getDestination()).isEqualTo("notification-test-queue");
        assertThat(notificationBinding.getExchange()).isEqualTo(activityExchange.getName());
        assertThat(notificationBinding.getRoutingKey()).isEqualTo("notification.test");
    }
}
