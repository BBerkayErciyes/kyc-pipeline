package core_backend.messaging;

/** The event can never be handled, so it goes straight to the dead-letter queue. */
public class PermanentEventException extends RuntimeException {

    public PermanentEventException(String message) {
        super(message);
    }

    public PermanentEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
