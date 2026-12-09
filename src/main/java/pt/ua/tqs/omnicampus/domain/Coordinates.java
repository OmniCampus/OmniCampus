package pt.ua.tqs.omnicampus.domain;

/**
 * The bounds of a location on the globe, for the Bean Validation of every request that carries one. They are geometry,
 * not a rule of use, so they are constants and not configuration (QA Manual 3.1).
 */
public final class Coordinates {

    public static final String MIN_LATITUDE = "-90";
    public static final String MAX_LATITUDE = "90";
    public static final String MIN_LONGITUDE = "-180";
    public static final String MAX_LONGITUDE = "180";

    private Coordinates() {
    }
}
