package core_backend.messaging;

import org.springframework.amqp.AmqpException;

/** The broker is up, but no queue is bound for this routing key yet. */
public class UnroutableMessageException extends AmqpException {

    public UnroutableMessageException(String routingKey) {
        super("No queue is bound for " + routingKey);
    }
}
