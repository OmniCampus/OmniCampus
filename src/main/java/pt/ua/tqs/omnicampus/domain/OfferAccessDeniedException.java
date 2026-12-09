package pt.ua.tqs.omnicampus.domain;

public class OfferAccessDeniedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public OfferAccessDeniedException() {
        super("cannot access another user's offers");
    }
}
