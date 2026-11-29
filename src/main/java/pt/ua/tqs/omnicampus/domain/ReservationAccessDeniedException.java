package pt.ua.tqs.omnicampus.domain;

public class ReservationAccessDeniedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ReservationAccessDeniedException() {
        super("cannot access another user's reservations");
    }
}
