package pt.ua.tqs.omnicampus.payments.domain;

/** A user acted on another user's fine (BR-02). */
public class FineAccessDeniedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public FineAccessDeniedException() {
        super("cannot access another user's fines");
    }
}
