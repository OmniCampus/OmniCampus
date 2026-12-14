package pt.ua.tqs.omnicampus.plans.domain;

/** A user acted on another user's waiting-list request (BR-02). */
public class WaitingRequestAccessDeniedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public WaitingRequestAccessDeniedException() {
        super("cannot access another user's waiting-list requests");
    }
}
