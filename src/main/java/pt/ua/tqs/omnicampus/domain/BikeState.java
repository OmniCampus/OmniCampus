package pt.ua.tqs.omnicampus.domain;

/** States of the bike lifecycle (Product Specification, section 3). */
public enum BikeState {
    AVAILABLE,
    RESERVED,
    IN_USE,
    MAINTENANCE,
    RETIRED
}
