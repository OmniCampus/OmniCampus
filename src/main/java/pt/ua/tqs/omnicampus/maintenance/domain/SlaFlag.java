package pt.ua.tqs.omnicampus.maintenance.domain;

/**
 * Where a ticket stands against its SLA deadline (SCRUM-79, BR-30), the most urgent first: the operator's queue lists
 * the tickets in this order.
 */
public enum SlaFlag {
    /** Past its deadline, or closed after it; it stays so. */
    BREACHED,
    /** Less than the at-risk share of its SLA time left, or closed with less than it. */
    AT_RISK,
    /** With time to spare, or closed with it. */
    ON_TRACK
}
