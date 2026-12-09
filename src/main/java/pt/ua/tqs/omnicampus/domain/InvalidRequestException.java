package pt.ua.tqs.omnicampus.domain;

/** A request whose parameters do not fit together, so it cannot be answered (400); the message says what to change. */
public class InvalidRequestException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidRequestException(String message) {
        super(message);
    }
}
