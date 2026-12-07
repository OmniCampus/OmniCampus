package pt.ua.tqs.omnicampus.policy.domain;

/** A new value of a rule of use that the rule does not accept (BR-33); the API renders it as a 400. */
public class InvalidRuleValueException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidRuleValueException(String message) {
        super(message);
    }
}
