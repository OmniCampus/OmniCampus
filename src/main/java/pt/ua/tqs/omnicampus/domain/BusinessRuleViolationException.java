package pt.ua.tqs.omnicampus.domain;

/** A request that breaks a business rule; the message is the wording of the acceptance criteria. */
public class BusinessRuleViolationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public BusinessRuleViolationException(String message) {
        super(message);
    }
}
