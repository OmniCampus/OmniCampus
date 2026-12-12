package pt.ua.tqs.omnicampus.maintenance.domain;

/**
 * Where a ticket stands against its SLA deadline (SCRUM-79, BR-30), the most urgent first: the operator's queue lists
 * the tickets in this order.
 */
public enum SlaFlag {
    /** Past its deadline, or closed after it; it stays so. */
    BREACHED,
    /** Open with less than the at-risk share of its SLA time left. */
    AT_RISK,
    /** Open with time to spare, or closed in time. */
    ON_TRACK
}
