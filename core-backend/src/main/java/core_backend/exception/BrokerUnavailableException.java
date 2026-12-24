package core_backend.exception;

public class BrokerUnavailableException extends RuntimeException {

    public BrokerUnavailableException(Throwable cause) {
        super("Document processing is temporarily unavailable. Please try again later.", cause);
    }
}
