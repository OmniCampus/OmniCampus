package pt.ua.tqs.omnicampus.domain;

/** A request that refers to a resource that does not exist. */
public class ResourceNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
