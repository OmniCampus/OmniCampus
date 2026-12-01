package pt.ua.tqs.omnicampus.domain;

/** Where a priority claim stands (BR-03): only VERIFIED claims raise the waiting-list tier. */
public enum PriorityClaimStatus {
    PENDING,
    VERIFIED,
    REJECTED
}
