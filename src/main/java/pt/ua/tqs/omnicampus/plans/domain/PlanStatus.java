package pt.ua.tqs.omnicampus.plans.domain;

/** ACTIVE while the plan holds its bike; a plan bike not back 30 days after the end is NOT_RETURNED (BR-20, SCRUM-58). */
public enum PlanStatus {
    ACTIVE,
    NOT_RETURNED
}
