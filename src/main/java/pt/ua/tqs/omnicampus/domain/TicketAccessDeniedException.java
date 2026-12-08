package pt.ua.tqs.omnicampus.domain;

/** A technician acting on a ticket assigned to another technician (BR-31, SCRUM-78). */
public class TicketAccessDeniedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TicketAccessDeniedException(String message) {
        super(message);
    }
}
