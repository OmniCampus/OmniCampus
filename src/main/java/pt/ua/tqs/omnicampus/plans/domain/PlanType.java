package pt.ua.tqs.omnicampus.plans.domain;

/** BR-11: a plan lasts a month (30 days), until the end of the current semester, or of the academic year. */
public enum PlanType {
    MONTH,
    SEMESTER,
    YEAR
}
