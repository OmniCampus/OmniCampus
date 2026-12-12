package pt.ua.tqs.omnicampus.maintenance.domain;

/** What an end user reports about a bike (SCRUM-75); which ones are safety problems is a rule value (BR-29). */
public enum ProblemCategory {
    BRAKES,
    TYRE,
    BATTERY,
    LOCK,
    LIGHTS,
    OTHER
}
