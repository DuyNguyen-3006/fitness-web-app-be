package com.fitness.ai_service.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.amqp.autoconfigure.RabbitProperties;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class RabbitMqConfigTest {

    @Autowired
    @Qualifier("activityQueue")
    private Queue activityQueue;

    @Autowired
    @Qualifier("activityDeadLetterQueue")
    private Queue activityDeadLetterQueue;

    @Autowired
    @Qualifier("fitnessExchange")
    private DirectExchange fitnessExchange;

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
    private MessageRecoverer activityMessageRecoverer;

    @Autowired
    private SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory;

    @Autowired
    private RabbitProperties rabbitProperties;

    @Test
    void declaresDurableActivityQueueWithMatchingDeadLetterTopology() {
        assertThat(activityQueue.getName()).isEqualTo("activity-queue");
        assertThat(activityQueue.isDurable()).isTrue();
        assertThat(activityQueue.getArguments())
                .containsEntry("x-dead-letter-exchange", "fitness-test-dlx")
                .containsEntry("x-dead-letter-routing-key", "activity.tracking.dlq");

        assertThat(activityDeadLetterExchange.getName()).isEqualTo("fitness-test-dlx");
        assertThat(activityDeadLetterQueue.getName()).isEqualTo("activity-test-dlq");
        assertThat(activityDeadLetterQueue.isDurable()).isTrue();

        assertThat(activityBinding.getDestination()).isEqualTo("activity-queue");
        assertThat(activityBinding.getExchange()).isEqualTo(fitnessExchange.getName());
        assertThat(activityBinding.getRoutingKey()).isEqualTo("activity.tracking");

        assertThat(activityDeadLetterBinding.getDestination()).isEqualTo("activity-test-dlq");
        assertThat(activityDeadLetterBinding.getExchange()).isEqualTo("fitness-test-dlx");
        assertThat(activityDeadLetterBinding.getRoutingKey()).isEqualTo("activity.tracking.dlq");
    }

    @Test
    void configuresExponentialBackoffRetryAndRejectWithoutRequeue() {
        RabbitProperties.SimpleContainer simple = rabbitProperties.getListener().getSimple();
        assertThat(simple.getDefaultRequeueRejected()).isFalse();

        RabbitProperties.ListenerRetry retry = simple.getRetry();
        assertThat(retry.isEnabled()).isTrue();
        assertThat(retry.isStateless()).isTrue();
        assertThat(retry.getMaxRetries()).isEqualTo(3L);
        assertThat(retry.getInitialInterval()).isEqualTo(Duration.ofSeconds(2));
        assertThat(retry.getMultiplier()).isEqualTo(2.0);
        assertThat(retry.getMaxInterval()).isEqualTo(Duration.ofSeconds(10));
        assertThat(rabbitListenerContainerFactory.getAdviceChain()).isNotEmpty();
    }

    @Test
    void recovererRejectsWithoutRequeueAfterRetriesExhausted() {
        MessageProperties props = new MessageProperties();
        props.setConsumerQueue("activity-queue");
        props.setMessageId("msg-42");
        Message message = new Message("{\"id\":\"act-1\"}".getBytes(StandardCharsets.UTF_8), props);
        RuntimeException rootCause = new IllegalStateException("Gemini API 503");

        assertThatThrownBy(() -> activityMessageRecoverer.recover(message, rootCause))
                .isInstanceOf(ListenerExecutionFailedException.class)
                .hasMessageContaining("activity-test-dlq")
                .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasRootCause(rootCause);

        assertThatThrownBy(() -> activityMessageRecoverer.recover(null, rootCause))
                .isInstanceOf(ListenerExecutionFailedException.class)
                .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasRootCause(rootCause);
    }
}
