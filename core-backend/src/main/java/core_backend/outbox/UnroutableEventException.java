package core_backend.outbox;

import org.springframework.amqp.AmqpException;

/** The broker is up, but no queue is bound for this event yet. */
public class UnroutableEventException extends AmqpException {

    public UnroutableEventException(String routingKey) {
        super("No queue is bound for " + routingKey);
    }
}
