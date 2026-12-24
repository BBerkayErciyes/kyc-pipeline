package core_backend.outbox;

import core_backend.config.RabbitMQConfig;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Publishes one event and returns only after the broker has confirmed it. */
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final long CONFIRM_TIMEOUT_SECONDS = 5;

    private final RabbitTemplate rabbitTemplate;

    @CircuitBreaker(name = "rabbitmqBreaker")
    public void publish(OutboxEvent event) {
        Message message = MessageBuilder.withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(event.getId().toString())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
        CorrelationData correlation = new CorrelationData(event.getId().toString());
        rabbitTemplate.send("", RabbitMQConfig.REQUEST_QUEUE, message, correlation);

        if (!awaitConfirm(correlation).ack()) {
            throw new AmqpException("Broker rejected event " + event.getId());
        }
        // For an unroutable message the broker sends the return first and then confirms it.
        if (correlation.getReturned() != null) {
            throw new UnroutableEventException(RabbitMQConfig.REQUEST_QUEUE);
        }
    }

    private CorrelationData.Confirm awaitConfirm(CorrelationData correlation) {
        try {
            return correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AmqpException("Interrupted while waiting for a broker confirm", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new AmqpException("No broker confirm for event " + correlation.getId(), e);
        }
    }
}
