package pt.ua.tqs.omnicampus.domain;

public class EmailAlreadyInUseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EmailAlreadyInUseException() {
        super("email already in use");
    }
}
