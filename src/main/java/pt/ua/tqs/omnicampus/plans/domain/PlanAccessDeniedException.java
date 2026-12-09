package pt.ua.tqs.omnicampus.plans.domain;

/** A user acted on another user's plan (BR-02). */
public class PlanAccessDeniedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public PlanAccessDeniedException() {
        super("cannot access another user's plan");
    }
}
