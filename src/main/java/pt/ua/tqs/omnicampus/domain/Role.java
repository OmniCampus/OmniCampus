package pt.ua.tqs.omnicampus.domain;

public enum Role {
    END_USER,
    OPERATOR,
    TECHNICIAN,
    CLIENT_MANAGER,
    ADMIN;

    /** The prefix Spring Security gives role authorities. */
    private static final String AUTHORITY_PREFIX = "ROLE_";

    /** Staff run the service: they also see what end users are not offered, such as deactivated terminals. */
    public boolean isStaff() {
        return this != END_USER;
    }

    /** The role of a granted authority such as {@code ROLE_OPERATOR}. */
    public static Role ofAuthority(String authority) {
        if (authority == null || !authority.startsWith(AUTHORITY_PREFIX)) {
            throw new IllegalArgumentException("not a role authority: " + authority);
        }
        return valueOf(authority.substring(AUTHORITY_PREFIX.length()));
    }
}
