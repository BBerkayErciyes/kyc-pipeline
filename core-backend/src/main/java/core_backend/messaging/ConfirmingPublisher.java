package core_backend.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Sends one message and returns only after the broker has confirmed it. */
@Component
@RequiredArgsConstructor
public class ConfirmingPublisher {

    static final String ATTEMPT_HEADER = "x-attempt";
    private static final long CONFIRM_TIMEOUT_SECONDS = 5;

    private final RabbitTemplate rabbitTemplate;

    public void send(String exchange, String routingKey, byte[] body, int attempt) {
        Message message = MessageBuilder.withBody(body)
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setHeader(ATTEMPT_HEADER, attempt)
                .build();
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        rabbitTemplate.send(exchange, routingKey, message, correlation);

        if (!awaitConfirm(correlation, routingKey).ack()) {
            throw new AmqpException("Broker rejected a message for " + routingKey);
        }
        // For an unroutable message the broker sends the return first and then confirms it.
        if (correlation.getReturned() != null) {
            throw new UnroutableMessageException(routingKey);
        }
    }

    private CorrelationData.Confirm awaitConfirm(CorrelationData correlation, String routingKey) {
        try {
            return correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AmqpException("Interrupted while waiting for a broker confirm", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new AmqpException("No broker confirm for a message to " + routingKey, e);
        }
    }
}
