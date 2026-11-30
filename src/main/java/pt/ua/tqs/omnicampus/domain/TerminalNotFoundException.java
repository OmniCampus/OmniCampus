package pt.ua.tqs.omnicampus.domain;

public class TerminalNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TerminalNotFoundException() {
        super("terminal not found");
    }
}
