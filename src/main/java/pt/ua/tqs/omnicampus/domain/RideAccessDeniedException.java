package pt.ua.tqs.omnicampus.domain;

/** A user acting on another user's ride (BR-02). */
public class RideAccessDeniedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public RideAccessDeniedException() {
        super("cannot access another user's ride");
    }
}
