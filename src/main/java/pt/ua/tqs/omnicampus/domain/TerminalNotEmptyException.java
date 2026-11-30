package pt.ua.tqs.omnicampus.domain;

public class TerminalNotEmptyException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TerminalNotEmptyException() {
        super("terminal still holds bikes");
    }
}
