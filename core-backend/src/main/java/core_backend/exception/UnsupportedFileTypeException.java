package core_backend.exception;

public class UnsupportedFileTypeException extends RuntimeException {

    public UnsupportedFileTypeException() {
        super("Only JPEG and PNG images are accepted");
    }
}
