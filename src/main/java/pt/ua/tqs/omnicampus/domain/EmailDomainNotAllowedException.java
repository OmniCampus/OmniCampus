package pt.ua.tqs.omnicampus.domain;

public class EmailDomainNotAllowedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EmailDomainNotAllowedException() {
        super("email domain not allowed");
    }
}
