package pt.ua.tqs.omnicampus.domain;

public class TerminalNameInUseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TerminalNameInUseException() {
        super("terminal name already in use");
    }
}
