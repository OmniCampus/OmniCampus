package pt.ua.tqs.omnicampus.plans.domain;

/**
 * Where a waiting-list request stands (Product Specification, section 3): WAITING in the list, OFFERED a plan bike
 * held for it (SCRUM-55), then ACTIVE when the offer is accepted (SCRUM-56) or ended as EXPIRED (not answered in 48
 * hours) or WITHDRAWN (the applicant declined the offer or left the list, SCRUM-86).
 */
public enum WaitingStatus {
    WAITING,
    OFFERED,
    ACTIVE,
    EXPIRED,
    WITHDRAWN
}
